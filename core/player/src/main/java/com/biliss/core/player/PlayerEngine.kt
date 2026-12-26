package com.biliss.core.player

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.live.LiveStreamSource
import com.biliss.core.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 进程内唯一的详情播放器，点播、番剧、直播和离线共用。
 *
 * 谁在播由 [PlaybackSnapshot.key] 决定。页面只能操作自己那把 key 的媒体，
 * 旧页面迟到的停止或重播不会影响新页面。
 */
@OptIn(UnstableApi::class)
class PlayerEngine private constructor(val context: Context) {
  companion object {
    private const val TAG = "PlayerEngine"
    private const val CURTAIN_WIDTH = 1280
    private const val CURTAIN_LIMIT_MS = 2_000L
    @Volatile private var instance: PlayerEngine? = null

    fun get(context: Context): PlayerEngine =
      instance ?: synchronized(this) {
        instance ?: PlayerEngine(context.applicationContext).also { instance = it }
      }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val settings = SettingsStore.get(context)
  private val subtitleLoader = SubtitleLoader(context)
  private val loader = VodLoader(context, StreamCapabilityFilter(context), subtitleLoader)
  private val sources = MediaSources(context)
  private val watchdog = CdnWatchdog(scope, { exo }, ::switchCdn)
  private val progress = ProgressReporter(context, scope) { exo }
  private val _snapshot = MutableStateFlow(PlaybackSnapshot())
  val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

  private var exo: ExoPlayer? = null
  private var request: PlaybackRequest? = null
  private var media: LoadedMedia? = null
  private var tracks: WantedTrackSelector? = null
  private var loadJob: Job? = null
  private var generation = 0L
  private val failedRoutes = mutableSetOf<String>()
  /** 当前媒体登记时用的 key；换手以后归属变了，媒体还是同一份。 */
  private var mediaKey: String? = null
  private var failedPositionMs = 0L
  private var foregroundTracks: TrackSelectionParameters? = null
  private val _curtain = MutableStateFlow<Bitmap?>(null)
  /** 从后台回来、新画面还没出来之前盖着的那一帧，只在内存里。 */
  val curtain: StateFlow<Bitmap?> = _curtain.asStateFlow()
  private var curtainJob: Job? = null

  /**
   * 下一次加载拿到地址以后先等它：页面还在展开时不解码、不改界面，停稳了再开始。
   * 只管一次，用完就清掉。
   */
  var hold: (suspend () -> Unit)? = null

  /** 画面层和手势都用这一个实例，首次访问时创建。 */
  val player: ExoPlayer
    get() = exo ?: createPlayer().also { exo = it }

  /** 与播放器同生命周期的画布，页面的画面视图接在它上面。 */
  val canvas: VideoCanvas by lazy { VideoCanvas(player) }

  fun isActive(key: String): Boolean = _snapshot.value.key == key

  /** 把正在放的媒体原样交给另一处，不重新加载。停着的补画一帧，新视图才有画面。 */
  fun handOver(from: String, to: String, redraw: Boolean = true): Boolean {
    if (!isActive(from)) return false
    request = request?.copy(key = to)
    _snapshot.update { it.copy(key = to) }
    if (redraw) exo?.let { if (!it.isPlaying && it.playbackState == Player.STATE_READY) it.seekTo(it.currentPosition) }
    return true
  }

  fun load(next: PlaybackRequest) {
    beginNew(next.key)
    request = next
    val token = generation
    val wait = hold
    hold = null
    _snapshot.value = PlaybackSnapshot(key = next.key, status = PlaybackStatus.Loading)
    loadJob = scope.launch {
      try {
        val loaded = Offline.source?.resolve(next) ?: loader.load(next, settings.state.value, token)
        wait?.invoke()
        if (token != generation) return@launch subtitleLoader.discard(loaded.subtitles)
        media = loaded
        progress.attach(loaded.identity, loaded.playData.durationMs)
        val subtitleId =
          loaded.subtitles.firstOrNull()?.track?.id.takeIf { settings.state.value.defaultShowSubtitles }
        _snapshot.update {
          it.copy(
            status = PlaybackStatus.Ready,
            identity = loaded.identity,
            playData = loaded.playData,
            offline = loaded.offline != null,
            subtitles =
              SubtitleState(loaded.subtitles.map(PreparedSubtitle::track), subtitleId, loaded.subtitleMessage),
          )
        }
        start(loaded.positionMs, request?.playWhenReady ?: next.playWhenReady)
        PlaybackSession.publish(context, SessionSource(player, "视频播放"))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        wait?.invoke()
        if (token != generation) return@launch
        Log.w(TAG, "加载失败 key=${next.key}: ${e.javaClass.simpleName}")
        _snapshot.update { it.copy(status = PlaybackStatus.Failed(e.message ?: "加载失败")) }
      }
    }
  }

  fun playLive(key: String, roomId: Long, stream: LiveStreamSource, title: String, artist: String) {
    beginNew(key)
    _snapshot.value = PlaybackSnapshot(key = key, status = PlaybackStatus.Ready, live = true)
    mediaKey = key
    player.setMediaSource(sources.live(key, roomId, stream, title, artist))
    player.prepare()
    player.play()
  }

  fun seekToLiveEdge(key: String) = withOwner(key) {
    it.seekToDefaultPosition()
    it.play()
  }

  /** 加载途中也可调用：记住意图，媒体就绪后按它决定是否起播。 */
  fun play(key: String) = setPlayWhenReady(key, true)

  fun pause(key: String) = setPlayWhenReady(key, false)

  private fun setPlayWhenReady(key: String, play: Boolean) = withOwner(key) {
    request = request?.copy(playWhenReady = play)
    it.playWhenReady = play
  }

  fun togglePlay(key: String) = withOwner(key) {
    if (it.playbackState == Player.STATE_ENDED) it.seekTo(0L)
    if (it.isPlaying) it.pause() else it.play()
  }

  fun seekTo(key: String, positionMs: Long) = withOwner(key) {
    watchdog.onUserSeek()
    it.seekTo(positionMs.coerceAtLeast(0L))
  }

  fun setSpeed(key: String, speed: Float) = withOwner(key) { it.setPlaybackSpeed(speed) }

  fun selectQuality(key: String, index: Int) {
    val data = _snapshot.value.playData?.takeIf { isActive(key) } ?: return
    val stream = data.streams.getOrNull(index) ?: return
    request = request?.copy(qualityId = stream.id)
    watchdog.reset()
    updateData(data.copy(currentStreamIndex = index))
    applyTracks()
    if (media?.offline == null) watchdog.rearm()
  }

  /** 放着缓存时改看在线版本，可以选别的画质。 */
  fun goOnline(key: String) {
    val current = request?.takeIf { isActive(key) } ?: return
    load(current.copy(online = true, startPositionMs = player.currentPosition, playWhenReady = player.playWhenReady))
  }

  /** 离线条目只缓存了一种音轨，不能切换。 */
  fun togglePremiumAudio(key: String, mode: PremiumAudioMode) {
    val current = _snapshot.value
    val data = current.playData?.takeIf { isActive(key) && !current.offline } ?: return
    if (!data.supportsPremiumAudio(mode)) return
    updateData(data.copy(premiumAudioMode = mode.takeUnless { it == data.premiumAudioMode }))
    // 重建清单才能确保新音轨真正重新请求。
    start(player.currentPosition, player.playWhenReady)
  }

  fun selectSubtitle(key: String, id: String?) {
    if (!isActive(key)) return
    _snapshot.update { state ->
      val valid = id?.takeIf { wanted -> state.subtitles.tracks.any { it.id == wanted } }
      state.copy(subtitles = state.subtitles.copy(selectedId = valid))
    }
    applyTracks()
  }

  fun retry(key: String) {
    if (!isActive(key)) return
    failedRoutes.clear()
    val position = maxOf(failedPositionMs, exo?.currentPosition ?: 0L)
    if (media == null) request?.let { load(it.copy(startPositionMs = position)) }
    else {
      _snapshot.update { it.copy(status = PlaybackStatus.Ready) }
      start(position, playWhenReady = true)
    }
  }

  /** 释放媒体但保留播放器实例，下次打开视频不用重建解码链路。 */
  fun stop(key: String) {
    if (!isActive(key)) return
    beginNew(null)
    _snapshot.value = PlaybackSnapshot()
    PlaybackSession.withdraw(context, player)
  }

  /** 离开前台之前先把眼前的画面留下来，回来时盖着，等新画面出来再撤。 */
  fun prepareBackground() {
    if (_snapshot.value.key == null || !_snapshot.value.firstFrameRendered) return
    curtainJob?.cancel()
    curtainJob = scope.launch { canvas.capture(CURTAIN_WIDTH)?.let { _curtain.value = it } }
  }

  fun enterBackground() {
    val current = exo ?: return
    if (settings.state.value.pauseWhenLeavingApp || _snapshot.value.live) {
      current.pause()
    } else if (foregroundTracks == null && current.isPlaying) {
      foregroundTracks = current.trackSelectionParameters
      current.trackSelectionParameters = audioOnly(current.trackSelectionParameters)
    }
  }

  fun enterForeground() {
    foregroundTracks?.let { saved ->
      foregroundTracks = null
      exo?.trackSelectionParameters = saved
    }
    if (_curtain.value == null) return
    // 停着的不会自己再画一帧，补一下；万一一直不来，也不能老盖着。
    exo?.let { if (!it.isPlaying && it.playbackState == Player.STATE_READY) it.seekTo(it.currentPosition) }
    curtainJob?.cancel()
    curtainJob = scope.launch {
      delay(if (exo?.isPlaying == true) CURTAIN_LIMIT_MS else 400L)
      _curtain.value = null
    }
  }

  private fun dropCurtain() {
    curtainJob?.cancel()
    _curtain.value = null
  }

  private fun beginNew(key: String?) {
    progress.detach()
    if (exo != null) canvas.reset()
    generation++
    failedRoutes.clear()
    loadJob?.cancel()
    loadJob = null
    watchdog.reset()
    foregroundTracks?.let { exo?.trackSelectionParameters = it }
    foregroundTracks = null
    dropCurtain()
    failedPositionMs = 0L
    media?.let { subtitleLoader.discard(it.subtitles) }
    media = null
    request = null
    exo?.run {
      stop()
      clearMediaItems()
      // 倍速跟随单个视频，不带到下一个。
      if (key != null) setPlaybackSpeed(1f)
    }
    sources.clearManifest()
  }

  private fun start(positionMs: Long, playWhenReady: Boolean) {
    val current = request ?: return
    val loaded = media ?: return
    val source =
      loaded.offline?.let { sources.offline(current, it, loaded.subtitles) }
        ?: sources.vod(current, loaded.playData, loaded.subtitles)
    if (source == null) {
      _snapshot.update { it.copy(status = PlaybackStatus.Failed("没有可播放的视频流")) }
      return
    }
    val target = player
    mediaKey = current.key
    progress.playing(current.key)
    tracks?.want(loaded.playData)
    target.setMediaSource(source, positionMs.coerceAtLeast(0L))
    player.playWhenReady = playWhenReady
    // 先登记再 prepare：缓冲状态会在 prepare 内同步回调。
    if (loaded.offline == null) watchdog.onPrepared()
    player.prepare()
    if (loaded.offline == null) watchdog.rearm()
  }

  private fun switchCdn(reason: String) {
    val loaded = media?.takeIf { it.offline == null } ?: return
    val rotated = loaded.playData.rotateCdn() ?: return
    // 参考旧 BiliOne PlayerViewModel.kt 1048–1078 行。清掉上一条线路的卡顿计数后再准备新流。
    val position = player.currentPosition.coerceAtLeast(0L)
    val play = player.playWhenReady
    watchdog.reset()
    Log.w(TAG, "$reason，切换备用线路")
    updateData(rotated)
    start(position, play)
  }

  private fun updateData(data: PlayUrlData) {
    media = media?.copy(playData = data)
    tracks?.want(data)
    _snapshot.update { it.copy(playData = data) }
  }

  private fun applyTracks() {
    val loaded = media?.takeIf { it.offline == null || it.subtitles.isNotEmpty() } ?: return
    applyTrackOverrides(player, loaded.playData, loaded.subtitles, _snapshot.value.subtitles.selectedId)
  }

  private inline fun withOwner(key: String, action: (ExoPlayer) -> Unit) {
    if (isActive(key)) action(player)
  }

  private fun createPlayer(): ExoPlayer =
    ExoPlayer.Builder(context, HiResCompatibleRenderersFactory(context))
      .setLoadControl(steadyLoadControl())
      .setTrackSelector(WantedTrackSelector(context).also { tracks = it })
      .setAudioAttributes(
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
        true,
      )
      .setHandleAudioBecomingNoisy(true)
      .build()
      .apply {
        trackSelectionParameters =
          trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        addListener(EngineListener(this))
        addAnalyticsListener(DecoderTrace())
      }

  private inner class EngineListener(private val source: ExoPlayer) : Player.Listener {
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
      if (source === exo && !_snapshot.value.live && media?.offline == null && media != null) watchdog.rearm()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
      if (source !== exo || _snapshot.value.live || media == null || media?.offline != null) return
      watchdog.onStateChanged(playbackState, source.playWhenReady)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
      if (!_snapshot.value.live) progress.onPlayingChanged(isPlaying)
    }

    override fun onRenderedFirstFrame() {
      // 首帧必须属于当前媒体，切换瞬间旧解码器可能补报最后一帧。
      if (source.currentMediaItem?.mediaId == mediaKey) {
        _snapshot.update { it.copy(firstFrameRendered = true) }
        if (foregroundTracks == null) dropCurtain()
      }
    }

    override fun onTracksChanged(tracks: Tracks) {
      if (!tracks.isEmpty) applyTracks()
    }

    // 网络直接报错不会再等到缓冲超时。只试同一画质未失败过的备用地址。
    private fun retryNetworkError(error: PlaybackException): Boolean {
      if (error.errorCode !in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) return false
      val current = media?.takeIf { it.offline == null && !_snapshot.value.live } ?: return false
      val data = current.playData
      val stream = data.streams.getOrNull(data.currentStreamIndex) ?: return false
      failedRoutes.add(stream.url)
      val replacement = data.nextAvailableCdn(failedRoutes) ?: return false
      val token = generation
      val position = failedPositionMs
      // 让播放器先处理完错误回调，防止随后进入 IDLE 把新的准备过程打断。
      scope.launch {
        kotlinx.coroutines.yield()
        if (generation != token || media !== current || exo !== source) return@launch
        watchdog.reset()
        updateData(replacement)
        start(position, source.playWhenReady)
      }
      return true
    }

    override fun onPlayerError(error: PlaybackException) {
      if (source !== exo) return
      Log.w(TAG, "播放失败 ${error.errorCodeName}")
      watchdog.reset()
      failedPositionMs = source.currentPosition.coerceAtLeast(0L)
      if (retryNetworkError(error)) return
      val message = if (_snapshot.value.live) "直播流加载失败" else "视频流加载失败，请重试或切换画质"
      _snapshot.update { it.copy(status = PlaybackStatus.Failed(message)) }
    }
  }
}
