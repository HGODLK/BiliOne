package com.biliss.core.offline

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.DownloaderFactory
import androidx.media3.exoplayer.scheduler.Requirements
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.player.PlayerEngine
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 离线缓存的总管：清单、排队、下载、会员核对和迁移。状态只在主线程修改，耗时工作切到后台。
 * 下载器只建一次；迁移时换掉的只是它背后的缓存目录。
 */
@OptIn(UnstableApi::class)
class OfflineManager private constructor(private val context: Context) {
  companion object {
    private const val TAG = "OfflineManager"
    private const val STOP_WAITING = 1
    private const val STOP_BY_USER = 2
    private const val MAX_VIDEOS = 3
    private const val LEASE_MS = 72L * 3600 * 1000
    @Volatile private var instance: OfflineManager? = null

    /** 首次调用要在主线程。 */
    fun get(context: Context): OfflineManager = instance ?: synchronized(this) {
      instance ?: OfflineManager(context.applicationContext).also { instance = it }
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val store = OfflineStore(context)
  private val storage = OfflineStorage(context, store)
  private val fetcher = OfflineFetcher(context)
  private val database = StandaloneDatabaseProvider(context)
  private val executor = Executors.newFixedThreadPool(MAX_VIDEOS * 2)
  private var cacheRoot = usableRoot()
  private var cache = openCache(cacheRoot)
  private val known = HashMap<String, Download>()
  private val preparing = HashMap<String, Job>()
  private val queue = OfflineQueue(MAX_VIDEOS, { store.entries }, ::eligible, ::finished, ::begin)
  private val ready = CompletableDeferred<Unit>()
  private var ticker: Job? = null
  private val _items = MutableStateFlow<List<OfflineItem>>(emptyList())
  val items: StateFlow<List<OfflineItem>> = _items.asStateFlow()
  private val _wifiOnly = MutableStateFlow(store.wifiOnly)
  val wifiOnly: StateFlow<Boolean> = _wifiOnly.asStateFlow()
  /** 正在迁移时为 0–1。 */
  private val _migration = MutableStateFlow<Float?>(null)
  val migration: StateFlow<Float?> = _migration.asStateFlow()

  val root: File
    get() = storage.root
  val available: Boolean
    get() = storage.available

  private val upstream = DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory()
    .setUserAgent("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130.0.0.0 Safari/537.36")
    .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/")))

  internal val downloads: DownloadManager = DownloadManager(context, DefaultDownloadIndex(database, "offline_media"), DownloaderFactory { request ->
    // 每次都取当前缓存目录，迁移后自动写到新位置。
    DefaultDownloaderFactory(CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR), executor)
      .createDownloader(request)
  }).apply {
    maxParallelDownloads = MAX_VIDEOS * 2
    minRetryCount = 4
    requirements = requirements()
    addListener(object : DownloadManager.Listener {
      override fun onInitialized(downloadManager: DownloadManager) = restore()

      override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
        known[download.request.id] = download
        finalException?.let { Log.w(TAG, "下载失败 ${it.javaClass.simpleName}") }
        wake()
      }

      override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
        known -= download.request.id
        wake()
      }
    })
  }

  init {
    if (downloads.isInitialized) restore()
    scope.launch { AccountCenter.confirmed.collect { if (it != null) reconcile(it.mid, it.vipActive) } }
    scope.launch { AccountCenter.user.collect { wake() } }
  }

  /** 播放时使用：只读缓存，绝不联网。 */
  internal fun readOnlySource(): CacheDataSource.Factory = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(null).setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)

  /** 重启后先让所有任务等着，再按入队顺序放行。 */
  private fun restore() {
    if (ready.isCompleted) return
    downloads.downloadIndex.getDownloads().use { cursor -> while (cursor.moveToNext()) known[cursor.download.request.id] = cursor.download }
    store.entries.filter { it.prepared && !finished(it) && !it.paused }.forEach { entry -> entry.tracks.forEach { downloads.setStopReason(it, STOP_WAITING) } }
    downloads.resumeDownloads()
    ready.complete(Unit)
    wake()
  }

  suspend fun awaitReady() = withTimeoutOrNull(3_000) { ready.await() }

  private fun eligible(entry: OfflineEntry) = !entry.paused && entry.error.isBlank() && entry.access(AccountCenter.user.value) == OfflineAccess.OPEN

  private fun finished(entry: OfflineEntry): Boolean {
    if (!entry.prepared) return false
    val states = entry.tracks.map { known[it]?.state }
    return Download.STATE_FAILED in states || states.all { it == Download.STATE_COMPLETED }
  }

  /** 有任务在跑就每半秒刷新一次进度，全部停下后不再轮询。 */
  private fun wake() {
    if (!ready.isCompleted || _migration.value != null) return
    refresh()
    if (ticker?.isActive == true) return
    ticker = scope.launch {
      while (_items.value.any { it.state == OfflineState.PREPARING || it.state == OfflineState.DOWNLOADING || it.state == OfflineState.QUEUED }) {
        delay(if (_items.subscriptionCount.value > 0) 500 else 2_000)
        refresh()
      }
    }
  }

  private fun refresh() {
    if (_migration.value != null) return
    if (storage.available) {
      if (cacheRoot != storage.root) reopen()
      downloads.currentDownloads.forEach { known[it.request.id] = it }
      queue.pump()
    }
    _items.value = store.entries.sortedBy(OfflineEntry::order).map(::describe)
  }

  private fun describe(entry: OfflineEntry): OfflineItem {
    if (!storage.available) return OfflineItem(entry, OfflineState.UNAVAILABLE, note = "缓存所在的 SD 卡不可用")
    when (entry.access(AccountCenter.user.value)) {
      OfflineAccess.REVOKED -> return OfflineItem(entry, OfflineState.UNAVAILABLE, note = "会员已失效，缓存内容已移除")
      OfflineAccess.LOCKED -> return OfflineItem(entry, OfflineState.UNAVAILABLE,
        note = if (AccountCenter.mid == entry.accountMid) "联网确认会员后可以继续看" else "换回缓存它的账号后可以看")
      OfflineAccess.OPEN -> Unit
    }
    if (entry.error.isNotBlank()) return OfflineItem(entry, if (entry.paused) OfflineState.PAUSED else OfflineState.FAILED, note = entry.error)
    if (!entry.prepared) return OfflineItem(entry, when {
      entry.paused -> OfflineState.PAUSED
      queue.isActive(entry.id) -> OfflineState.PREPARING
      else -> OfflineState.QUEUED
    }, note = if (requirementsMet()) "" else waitingNote())
    val tracks = entry.tracks.map { known[it] }
    val progress = combineOfflineTrackProgress(tracks.map {
      if (it == null) OfflineTrackProgress(Download.STATE_QUEUED, -1L, 0L, -1f) else OfflineTrackProgress(it.state, it.contentLength, it.bytesDownloaded, it.percentDownloaded)
    })
    val state = when {
      tracks.all { it?.state == Download.STATE_COMPLETED } -> OfflineState.COMPLETED
      entry.paused -> OfflineState.PAUSED
      tracks.any { it?.state == Download.STATE_FAILED } -> OfflineState.FAILED
      tracks.any { it?.state == Download.STATE_DOWNLOADING } -> OfflineState.DOWNLOADING
      else -> OfflineState.QUEUED
    }
    return OfflineItem(entry, state, if (state == OfflineState.COMPLETED) 100f else progress.percent, progress.bytesDownloaded, progress.totalBytes, when {
      state == OfflineState.FAILED -> "下载中断，点一下重试"
      state == OfflineState.QUEUED && !requirementsMet() -> waitingNote()
      else -> ""
    })
  }

  private fun waitingNote() = if (store.wifiOnly) "等待 Wi-Fi" else "等待网络"

  /** 供选择画质；与真正下载时用的是同一套筛选。 */
  suspend fun playData(request: OfflineRequest): PlayUrlData = withContext(Dispatchers.IO) { fetcher.playData(request) }

  fun has(id: String): Boolean = store.entry(id) != null

  fun entries(): List<OfflineEntry> = store.entries

  fun playable(entry: OfflineEntry): Boolean = describe(entry).state == OfflineState.COMPLETED

  /** 返回真正加入的数量，已有的会跳过。 */
  fun add(requests: List<OfflineRequest>, choice: OfflineChoice): Int {
    check(storage.available) { "缓存所在的 SD 卡不可用" }
    check(_migration.value == null) { "正在迁移缓存，稍后再试" }
    val user = AccountCenter.user.value
    check(user.vipActive || requests.none { it.requiresVip } && choice.audio == null) { "需要大会员才能缓存" }
    val fresh = requests.filterNot { has(it.id) }
    fresh.forEach { request ->
      val entry = OfflineEntry(request, choice, user.mid, store.nextOrder(), qualityLabel = choice.qualityLabel)
      store.put(if (entry.requiresVip) entry.copy(validUntil = System.currentTimeMillis() + LEASE_MS) else entry)
    }
    wake()
    return fresh.size
  }

  fun pause(id: String) {
    val entry = store.entry(id) ?: return
    preparing.remove(id)?.cancel()
    if (entry.prepared) entry.tracks.forEach { downloads.setStopReason(it, STOP_BY_USER) }
    store.put(entry.copy(paused = true))
    queue.release(id)
    wake()
  }

  /** 失败的会重新取地址；文件没变就从断点接着下。 */
  fun resume(id: String) {
    val entry = store.entry(id) ?: return
    if (!storage.available || entry.revoked) return
    val broken = entry.tracks.any { known[it] == null || known[it]?.state == Download.STATE_FAILED }
    store.put(entry.copy(paused = false, error = "", prepared = entry.prepared && !broken))
    queue.release(id)
    wake()
  }

  fun pauseAll() = _items.value.filter { it.state == OfflineState.DOWNLOADING || it.state == OfflineState.QUEUED || it.state == OfflineState.PREPARING }.forEach { pause(it.entry.id) }

  fun resumeAll() = _items.value.filter { it.state == OfflineState.PAUSED || it.state == OfflineState.FAILED }.forEach { resume(it.entry.id) }

  fun remove(ids: Set<String>) {
    if (!storage.available || _migration.value != null) return
    ids.mapNotNull(store::entry).forEach { entry ->
      preparing.remove(entry.id)?.cancel()
      queue.release(entry.id)
      drop(entry)
    }
    store.remove(ids)
    wake()
    val base = root
    scope.launch(Dispatchers.IO) { ids.forEach { File(base, "metadata/$it").deleteRecursively() } }
  }

  private fun drop(entry: OfflineEntry) = listOf(entry.videoTrack, entry.audioTrack).forEach { track -> if (known.remove(track) != null) downloads.removeDownload(track) }

  fun setWifiOnly(value: Boolean) {
    store.wifiOnly = value
    _wifiOnly.value = value
    downloads.requirements = requirements()
    wake()
  }

  private fun requirements() = Requirements(if (store.wifiOnly) Requirements.NETWORK_UNMETERED else Requirements.NETWORK)

  private fun requirementsMet() = requirements().checkRequirements(context)

  private fun begin(entry: OfflineEntry) {
    if (!entry.prepared) prepare(entry)
    else {
      entry.tracks.forEach { track -> if (known[track] == null) enqueue(entry, track) else downloads.setStopReason(track, Download.STOP_REASON_NONE) }
      keepAlive()
    }
  }

  private fun prepare(seed: OfflineEntry) {
    preparing.remove(seed.id)?.cancel()
    preparing[seed.id] = scope.launch {
      try {
        while (!requirementsMet()) delay(1_000)
        val base = root
        val next = withContext(Dispatchers.IO) { fetcher.prepare(seed, base) }
        // 准备期间可能被删除、暂停或换了账号。
        val latest = store.entry(seed.id)?.takeIf(::eligible) ?: return@launch
        if (!sameFile(seed.videoUrl, next.videoUrl)) known.remove(seed.videoTrack)?.let { downloads.removeDownload(seed.videoTrack) }
        if (!sameFile(seed.audioUrl, next.audioUrl)) known.remove(seed.audioTrack)?.let { downloads.removeDownload(seed.audioTrack) }
        val entry = next.copy(paused = latest.paused, validUntil = latest.validUntil)
        entry.tracks.forEach { known -= it }
        store.put(entry)
        entry.tracks.forEach { enqueue(entry, it) }
        keepAlive()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "准备失败 ${e.javaClass.simpleName}")
        store.edit(seed.id) { it.copy(prepared = false, error = e.message?.takeIf { text -> text.any { c -> c.code > 0x2E80 } } ?: "准备失败，点一下重试") }
      } finally {
        wake()
      }
    }
  }

  private fun enqueue(entry: OfflineEntry, track: String) {
    val video = track == entry.videoTrack
    downloads.addDownload(DownloadRequest.Builder(track, (if (video) entry.videoUrl else entry.audioUrl).toUri())
      .setMimeType(if (video) entry.videoMime else entry.audioMime).setCustomCacheKey(cacheKey(track)).build())
  }

  internal fun cacheKey(track: String) = "offline:$track"

  /** 应用在后台时系统可能拒绝启动前台服务，此时先在进程内下载。 */
  private fun keepAlive() {
    runCatching { DownloadService.startForeground(context, OfflineDownloadService::class.java) }.onFailure { Log.w(TAG, "前台服务未启动 ${it.javaClass.simpleName}") }
  }

  /** 只依据服务端刚确认过的会员状态：有效则续期，确认失效才删除内容，卡片保留。 */
  private fun reconcile(mid: Long, vip: Boolean) {
    store.entries.filter { it.requiresVip && it.accountMid == mid && !it.revoked }.forEach { entry ->
      if (vip) store.put(entry.copy(validUntil = System.currentTimeMillis() + LEASE_MS))
      else {
        preparing.remove(entry.id)?.cancel()
        drop(entry)
        store.put(entry.copy(revoked = true, prepared = false, videoUrl = "", audioUrl = "", danmakuPath = "", subtitles = emptyList()))
        val folder = File(root, "metadata/${entry.id}")
        scope.launch(Dispatchers.IO) { folder.listFiles()?.filterNot { it.name == "cover.jpg" }?.forEach(File::delete) }
      }
    }
    wake()
  }

  suspend fun usedBytes(): Long = withContext(Dispatchers.IO) { runCatching { cache.cacheSpace }.getOrDefault(0L) + size(File(root, "metadata")) }

  suspend fun places(): List<StoragePlace> = withContext(Dispatchers.IO) { storage.places() }

  suspend fun migrate(target: StoragePlace) {
    check(_migration.value == null) { "缓存正在迁移" }
    check(!PlayerEngine.get(context).snapshot.value.offline) { "先关掉正在播放的缓存视频" }
    awaitReady() ?: error("缓存还没准备好，稍后再试")
    if (target.root == root) return
    _migration.value = 0f
    val source = root
    try {
      preparing.values.forEach(Job::cancel)
      preparing.clear()
      downloads.pauseDownloads()
      val quiet = withTimeoutOrNull(10_000) {
        while (downloads.currentDownloads.any { it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_REMOVING || it.state == Download.STATE_RESTARTING }) delay(60)
      }
      checkNotNull(quiet) { "下载还没停下来，稍后再试" }
      withContext(Dispatchers.IO) {
        cache.release()
        storage.copyTo(target) { _migration.value = it }
      }
      store.movedTo(target)
    } finally {
      cacheRoot = usableRoot()
      cache = openCache(cacheRoot)
      downloads.resumeDownloads()
      _migration.value = null
      store.entries.forEach { queue.release(it.id) }
      wake()
    }
    withContext(Dispatchers.IO) { source.deleteRecursively() }
  }

  /** SD 卡没插时用一个空的临时目录顶着，避免在原路径上建出新文件。 */
  private fun usableRoot(): File = if (storage.available) storage.root else File(context.cacheDir, "offline_unavailable")

  private fun openCache(root: File) = SimpleCache(File(root, "cache").apply { mkdirs() }, NoOpCacheEvictor(), database)

  private fun reopen() {
    cache.release()
    cacheRoot = usableRoot()
    cache = openCache(cacheRoot)
  }
}
