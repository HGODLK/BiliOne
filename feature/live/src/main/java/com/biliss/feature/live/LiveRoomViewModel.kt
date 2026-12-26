package com.biliss.feature.live

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliFollowApi
import com.biliss.core.bili.live.BiliLiveApi
import com.biliss.core.bili.live.FanMedalBadge
import com.biliss.core.bili.live.LIVE_ORIGINAL_QN
import com.biliss.core.bili.live.LiveAnchorInfo
import com.biliss.core.bili.live.LiveChatContent
import com.biliss.core.bili.live.LiveChatMessage
import com.biliss.core.bili.live.LiveConnectionState
import com.biliss.core.bili.live.LiveDanmakuClient
import com.biliss.core.bili.live.LiveEmoji
import com.biliss.core.bili.live.LiveEmojiPack
import com.biliss.core.bili.live.LiveHistoryStore
import com.biliss.core.bili.live.LiveInteractiveLottery
import com.biliss.core.bili.live.LiveLotteryStatus
import com.biliss.core.bili.live.LivePlayInfo
import com.biliss.core.bili.live.LivePlaybackRecovery
import com.biliss.core.bili.live.LivePlaybackRecoveryAction
import com.biliss.core.bili.live.LiveRankUser
import com.biliss.core.bili.live.LiveRoomInfo
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.bili.live.LiveSocketEvent
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.userMessage
import com.biliss.core.navigation.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiveRoomState(
  val room: LiveRoomInfo? = null,
  val anchor: LiveAnchorInfo? = null,
  val error: String? = null,
  val play: LivePlayInfo? = null,
  val source: Int = 0,
  /** 每次要求重新起播都递增，播放页据此重载。 */
  val token: Int = 0,
  val playError: String? = null,
  val watched: String = "",
  val connection: LiveConnectionState = LiveConnectionState.DISCONNECTED,
  val lottery: LiveInteractiveLottery? = null,
  val following: Boolean? = null,
  val recommended: List<LiveSearchRoom> = emptyList(),
  val medal: FanMedalBadge? = null,
  val packs: List<LiveEmojiPack> = emptyList(),
) {
  val living: Boolean
    get() = room?.liveStatus == 1
}

enum class AudienceOption(val label: String, val type: String, val switch: String) {
  CONTRIBUTION("在线贡献", "online_rank", "contribution_rank"),
  ENTRY("进房顺序", "online_rank", "entry_time_rank"),
  TODAY("今日", "daily_rank", "today_rank"),
  YESTERDAY("昨日", "daily_rank", "yesterday_rank"),
  WEEK("本周", "weekly_rank", "current_week_rank"),
  LAST_WEEK("上周", "weekly_rank", "last_week_rank"),
}

/** 一份名单；[option] 为 null 是大航海。 */
data class LiveRank(val option: AudienceOption?)

class LiveRoomViewModel(application: Application, private val route: Route.Live) : AndroidViewModel(application) {
  private val _state = MutableStateFlow(LiveRoomState())
  val state = _state.asStateFlow()
  private val _messages = MutableStateFlow<List<LiveChatMessage>>(emptyList())
  val messages = _messages.asStateFlow()
  private val _incoming = MutableSharedFlow<LiveChatMessage>(extraBufferCapacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)
  /** 画面弹幕。 */
  val incoming = _incoming.asSharedFlow()
  private val _audience = MutableStateFlow(AudienceOption.CONTRIBUTION)
  val audience = _audience.asStateFlow()
  private val _blockWords = MutableStateFlow(LiveBlockWords.read(application, route.roomId))
  val blockWords = _blockWords.asStateFlow()
  private val ranks = LoaderShelf<LiveRank, LiveRankUser> { rank ->
    PagedLoader(viewModelScope, 1, LiveRankUser::uid) { page: Int ->
      val room = _state.value.room ?: throw IllegalStateException("直播间信息还没加载好")
      if (rank.option != null) return@PagedLoader PageSlice(BiliLiveApi.getAudienceRank(room.roomId, room.anchorUid, rank.option.type, rank.option.switch).items, null)
      val result = BiliLiveApi.getGuardRank(room.roomId, room.anchorUid, page)
      PageSlice(result.top3 + result.items, (page + 1).takeIf { result.items.isNotEmpty() && page < (result.totalPageHint ?: Int.MAX_VALUE) })
    }
  }
  fun rank(which: LiveRank): PagedLoader<*, LiveRankUser> = ranks[which]

  private val queue = Channel<LiveChatMessage>(256, BufferOverflow.DROP_OLDEST)
  private val recovery = LivePlaybackRecovery()
  private var client: LiveDanmakuClient? = null
  private var connectJob: Job? = null
  private var playJob: Job? = null
  private val avatars = LiveAvatars(viewModelScope) { found ->
    _messages.update { list -> list.map { message -> found[message.uid]?.let(message::named) ?: message } }
  }
  private var foreground = false
  private var lastReload = 0L

  init {
    load()
    viewModelScope.launch {
      while (true) {
        // 高峰期每秒上百条，攒一小批再更新列表。
        val batch = mutableListOf(queue.receive())
        delay(110)
        while (true) batch += queue.tryReceive().getOrNull() ?: break
        val known = batch.map(avatars::fill)
        _messages.update { (it + known).distinctBy(LiveChatMessage::stableId).takeLast(MAX_MESSAGES) }
        avatars.enqueue(known)
      }
    }
  }

  fun load() {
    _state.update { it.copy(error = null) }
    viewModelScope.launch {
      try {
        val room = io { BiliLiveApi.getRoomInfo(route.roomId) }
        _state.update { it.copy(room = room) }
        if (room.liveStatus == 1) loadPlay(LIVE_ORIGINAL_QN)
        if (foreground) connect()
        launch {
          val anchor = quiet { BiliLiveApi.getAnchorInfo(room.anchorUid) }
          _state.update { it.copy(anchor = anchor) }
          LiveHistoryStore.record(getApplication(), AccountCenter.mid, LiveSearchRoom(room.roomId, room.shortRoomId, room.anchorUid, room.title,
            anchor?.name ?: route.anchor, anchor?.faceUrl, room.coverUrl, room.keyframeUrl, room.areaName, room.parentAreaName, room.parentAreaId,
            room.areaId, liveStatus = room.liveStatus))
        }
        launch { quiet { recommendedRooms(room) }?.let { list -> _state.update { it.copy(recommended = list) } } }
        launch { quiet { BiliLiveApi.getEmojiPacks(room.roomId) }?.let { list -> _state.update { it.copy(packs = list) } } }
        launch { quiet { BiliLiveApi.getInteractiveLottery(room.roomId) }?.let { value -> _state.update { it.copy(lottery = value) } } }
        if (AccountCenter.signedIn) {
          launch { quiet { BiliFollowApi.isFollowing(room.anchorUid) }?.let { value -> _state.update { it.copy(following = value) } } }
          launch { quiet { BiliLiveApi.getActiveMedal(room.roomId, room.anchorUid) }?.let { value -> _state.update { it.copy(medal = value) } } }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _state.update { it.copy(error = e.userMessage("直播间加载失败")) }
      }
    }
  }

  // ── 播放 ─────────────────────────────────────────────

  fun loadPlay(qn: Int) {
    recovery.reset()
    requestPlay(qn, 0)
  }

  private fun requestPlay(qn: Int, delayMs: Long) {
    val room = _state.value.room ?: return
    playJob?.cancel()
    _state.update { it.copy(playError = null) }
    playJob = viewModelScope.launch {
      delay(delayMs)
      try {
        val play = io { BiliLiveApi.getPlayInfo(room.roomId, qn) }
        check(play.sources.isNotEmpty()) { "这场直播暂时没有可用的线路" }
        _state.update { it.copy(play = play, source = 0, token = it.token + 1) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _state.update { it.copy(playError = e.userMessage("直播流加载失败")) }
      }
    }
  }

  fun onReady() = recovery.onReady()

  /** 出错或长时间卡住：先换备用线路，都试过再重新取地址，仍不行才交给用户重试。 */
  fun onTrouble() {
    val current = _state.value
    when (val action = recovery.onFailure(SystemClock.elapsedRealtime(), current.source, current.play?.sources?.size ?: 0)) {
      is LivePlaybackRecoveryAction.SwitchSource -> _state.update { it.copy(source = action.index, token = it.token + 1) }
      is LivePlaybackRecoveryAction.RefreshUrls -> requestPlay(current.play?.currentQn ?: LIVE_ORIGINAL_QN, action.delayMs)
      LivePlaybackRecoveryAction.Stop -> _state.update { it.copy(playError = "直播流连续加载失败") }
      LivePlaybackRecoveryAction.Ignore -> Unit
    }
  }

  // ── 弹幕连接 ─────────────────────────────────────────

  fun setForeground(value: Boolean) {
    if (foreground == value) return
    foreground = value
    if (value) connect() else disconnect()
  }

  private fun connect() {
    val room = _state.value.room ?: return
    if (client != null || connectJob?.isActive == true) return
    connectJob = viewModelScope.launch {
      try {
        val config = io { BiliLiveApi.getDanmuConfig(room.roomId) }
        client = LiveDanmakuClient(room.roomId, AccountCenter.mid, config,
          onState = { value, _ -> _state.update { it.copy(connection = value) } },
          onEvent = { event -> viewModelScope.launch { onEvent(event) } }).also { it.start() }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _state.update { it.copy(connection = LiveConnectionState.DISCONNECTED) }
      }
    }
  }

  private fun disconnect() {
    connectJob?.cancel()
    client?.stop()
    client = null
    _state.update { it.copy(connection = LiveConnectionState.DISCONNECTED) }
  }

  private fun onEvent(event: LiveSocketEvent) {
    when (event) {
      is LiveSocketEvent.Message -> {
        if (event.value.content.blockedBy(_blockWords.value)) return
        queue.trySend(event.value)
        if (event.value.content !is LiveChatContent.System) _incoming.tryEmit(event.value)
      }
      is LiveSocketEvent.Watched -> _state.update { it.copy(watched = event.text) }
      is LiveSocketEvent.RoomChanged -> event.title?.takeIf(String::isNotBlank)?.let { title -> _state.update { it.copy(room = it.room?.copy(title = title)) } }
      is LiveSocketEvent.LiveStatus -> {
        val before = _state.value.living
        _state.update { it.copy(room = it.room?.copy(liveStatus = if (event.living) 1 else 0)) }
        if (event.living && !before) loadPlay(LIVE_ORIGINAL_QN)
      }
      LiveSocketEvent.PlayUrlReload -> {
        val now = SystemClock.elapsedRealtime()
        if (now - lastReload > 2_000) {
          lastReload = now
          requestPlay(_state.value.play?.currentQn ?: LIVE_ORIGINAL_QN, 0)
        }
      }
      is LiveSocketEvent.LotteryStarted -> _state.update { it.copy(lottery = event.lottery) }
      is LiveSocketEvent.LotteryEnded -> lottery(event.id) { it.copy(status = LiveLotteryStatus.ENDED) }
      is LiveSocketEvent.LotteryAwarded -> closeLottery(event.id, 12_000) { it.copy(status = LiveLotteryStatus.AWARDED, winners = event.winners) }
      is LiveSocketEvent.LotteryInvalidated -> closeLottery(event.id, 6_000) { it.copy(status = LiveLotteryStatus.INVALID, error = event.reason) }
      else -> Unit
    }
  }

  private fun lottery(id: Long, change: (LiveInteractiveLottery) -> LiveInteractiveLottery) =
    _state.update { current -> current.copy(lottery = current.lottery?.let { if (it.id == id) change(it) else it }) }

  private fun closeLottery(id: Long, afterMs: Long, change: (LiveInteractiveLottery) -> LiveInteractiveLottery) {
    lottery(id, change)
    viewModelScope.launch {
      delay(afterMs)
      _state.update { if (it.lottery?.id == id) it.copy(lottery = null) else it }
    }
  }

  // ── 互动 ─────────────────────────────────────────────

  suspend fun sendText(text: String) {
    val room = checkNotNull(_state.value.room) { "直播间信息还没加载好" }
    io { BiliLiveApi.sendTextDanmaku(room.roomId, text) }
    val emotes = _state.value.packs.flatMap { it.emojis }.filter { !it.isBulge && it.inputText.isNotBlank() && it.inputText in text }.associate { it.inputText to it.imageUrl }
    echo(LiveChatContent.Text(text, emotes))
  }

  suspend fun sendEmoji(emoji: LiveEmoji) {
    val room = checkNotNull(_state.value.room) { "直播间信息还没加载好" }
    io { BiliLiveApi.sendEmoji(room.roomId, emoji) }
    echo(LiveChatContent.Emoji(emoji.displayName, emoji.fileId, emoji.imageUrl, emoji.isBulge))
  }

  /** 服务端通常会把自己发的也推回来；几秒内没收到才在本地补一条。 */
  private fun echo(content: LiveChatContent) {
    val user = AccountCenter.user.value
    val sentAt = System.currentTimeMillis()
    viewModelScope.launch {
      delay(2_500)
      if (_messages.value.any { it.uid == user.mid && it.receivedAtMs >= sentAt - 1_000 && it.content.plain() == content.plain() }) return@launch
      val message = LiveChatMessage("local:$sentAt", user.mid, user.name, user.face, content, _state.value.medal, receivedAtMs = sentAt)
      queue.trySend(message)
      _incoming.tryEmit(message)
    }
  }

  /** 只参与不花钱的抽奖。 */
  suspend fun joinLottery() {
    val current = _state.value.lottery ?: return
    check(!current.requiresPayment) { "这个活动需要送礼，应用内不参与" }
    lottery(current.id) { it.copy(status = LiveLotteryStatus.JOINING) }
    try {
      io { BiliLiveApi.joinInteractiveLottery(current.id) }
      lottery(current.id) { it.copy(status = LiveLotteryStatus.JOINED) }
    } catch (e: Exception) {
      lottery(current.id) { it.copy(status = LiveLotteryStatus.ACTIVE) }
      throw e
    }
  }

  suspend fun toggleFollow() {
    val room = _state.value.room ?: return
    val next = _state.value.following != true
    _state.update { it.copy(following = next) }
    try {
      io { BiliFollowApi.setFollowing(room.anchorUid, next) }
    } catch (e: Exception) {
      _state.update { it.copy(following = !next) }
      throw e
    }
  }

  fun selectAudience(option: AudienceOption) {
    _audience.value = option
  }

  fun saveBlockWords(words: List<String>) {
    LiveBlockWords.write(getApplication(), route.roomId, words)
    _blockWords.value = words
    _messages.update { list -> list.filterNot { it.content.blockedBy(words) } }
  }

  override fun onCleared() {
    client?.stop()
  }

  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

  /** 附加信息拿不到时不影响看直播。 */
  private suspend fun <T> quiet(block: () -> T): T? = try {
    io(block)
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    null
  }

  private companion object {
    const val MAX_MESSAGES = 200
  }
}

/** 推荐同一子分区的房间，不够时从父分区补齐。 */
private fun recommendedRooms(room: LiveRoomInfo, limit: Int = 12): List<LiveSearchRoom> {
  if (room.parentAreaId <= 0) return emptyList()
  val near = BiliLiveApi.getLiveRooms(room.parentAreaId, room.areaId).rooms
  val picked = pickRooms(room.roomId, near, limit)
  if (picked.size >= limit || room.areaId <= 0) return picked
  return pickRooms(room.roomId, near + BiliLiveApi.getLiveRooms(room.parentAreaId).rooms, limit)
}

internal fun pickRooms(current: Long, rooms: List<LiveSearchRoom>, limit: Int): List<LiveSearchRoom> =
  rooms.filter { it.roomId > 0 && it.roomId != current && it.liveStatus == 1 }.distinctBy { it.roomId }.take(limit)
