package com.biliss.feature.library

import kotlinx.coroutines.flow.collectLatest
import com.biliss.core.bili.WatchLater
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.AccountHistoryItem
import com.biliss.core.bili.AccountMessage
import com.biliss.core.bili.BiliCommentApi
import com.biliss.core.bili.BiliCommentWebRiskProvider
import com.biliss.core.bili.BiliEmotePackage
import com.biliss.core.bili.BiliFavoriteApi
import com.biliss.core.bili.BiliFollowApi
import com.biliss.core.bili.BiliHistoryApi
import com.biliss.core.bili.BiliInteractionApi
import com.biliss.core.bili.BiliPrivateMessageApi
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.FollowingGroup
import com.biliss.core.bili.FollowingUser
import com.biliss.core.bili.HistoryCursor
import com.biliss.core.bili.InteractionMessagePage
import com.biliss.core.bili.InteractionUnreadSummary
import com.biliss.core.bili.MessageCursor
import com.biliss.core.bili.live.LiveHistoryStore
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.movedToFront
import com.biliss.core.design.refreshed
import com.biliss.core.navigation.Route
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

/** 附加信息拿不到时忽略。 */
internal suspend fun <T> quiet(block: () -> T): T? = try {
  io(block)
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
}

data class MineState(val recent: List<AccountHistoryItem> = emptyList(), val folders: List<FavoriteFolder>? = null, val covers: Map<Long, String> = emptyMap(),
  val interactions: InteractionUnreadSummary = InteractionUnreadSummary(), val privateUnread: Int = 0, val refreshing: Boolean = false, val refreshSucceeded: Boolean = false) {
  val unread: Int
    get() = interactions.interactionCount + interactions.likeCount + privateUnread
}

/** “我的”首页，按账号各存一份。 */
class MineViewModel(private val mid: Long) : ViewModel() {
  private val _state = MutableStateFlow(MineState())
  val state = _state.asStateFlow()

  private val folderReload = MutableStateFlow(0)

  init {
    viewModelScope.launch {
      var seen = emptyMap<Long, Long>()
      var lastReload = -1
      kotlinx.coroutines.flow.combine(folderReload, BiliFavoriteApi.folderChanges) { reload, revisions ->
        reload to revisions.filterKeys { it.first == mid }.mapKeys { it.key.second }
      }.collectLatest { (reload, revisions) ->
        val folders = quiet { BiliFavoriteApi.getFavoriteFolders(mid) } ?: return@collectLatest
        val ids = folders.filter { it.mediaCount > 0 }.mapTo(hashSetOf()) { it.id }
        _state.update { it.copy(folders = folders, covers = it.covers.filterKeys(ids::contains)) }
        val refreshed = seen.toMutableMap()
        for (id in ids) {
          if (reload == lastReload && revisions[id] == seen[id] && id in _state.value.covers) continue
          val result = quiet { BiliFavoriteApi.getFavoriteVideos(id, 1) } ?: continue
          val cover = result.cards.firstOrNull()?.coverUrl.orEmpty()
          _state.update { it.copy(covers = it.covers + (id to cover)) }
          revisions[id]?.let { refreshed[id] = it }
        }
        seen = refreshed
        lastReload = reload
      }
    }
    refresh()
  }

  fun refresh() {
    _state.update { it.copy(refreshing = true) }
    viewModelScope.launch {
      val success = loadRecent()
      _state.update { it.copy(refreshing = false, refreshSucceeded = success) }
    }
    folderReload.update { it + 1 }
    refreshUnread()
  }

  /** 只更新“最近看过”；取不到就留着旧的。 */
  /** 刚在本地挪到最前面的，服务端的顺序跟上之前不许它们再动。 */
  private var pinned = emptyList<Any>()

  /** 从“最近看过”点开、又收回来的：先在本地排好，不等网络。 */
  fun watched(ids: List<String>) {
    pinned = ids
    _state.update { it.copy(recent = movedToFront(it.recent, ids, AccountHistoryItem::sourceId)) }
  }

  suspend fun refreshRecent() {
    if (!_state.value.refreshing) loadRecent()
  }

  private suspend fun loadRecent(): Boolean {
    val page = quiet { BiliHistoryApi.getHistory() } ?: return false
    val fresh = page.items.filterNot { item -> item is AccountHistoryItem.Article }.take(RECENT)
    _state.update { it.copy(recent = refreshed(it.recent, fresh, pinned, AccountHistoryItem::sourceId).take(RECENT)) }
    pinned = emptyList()
    return true
  }

  fun refreshUnread() {
    viewModelScope.launch { quiet { BiliInteractionApi.getInteractionUnreadSummary() }?.let { value -> _state.update { it.copy(interactions = value) } } }
    viewModelScope.launch { quiet { BiliPrivateMessageApi.getPrivateMessageUnreadCount() }?.let { value -> _state.update { it.copy(privateUnread = value) } } }
  }

  suspend fun createFolder(title: String, public: Boolean) = edit { BiliFavoriteApi.createFavoriteFolder(title, public) }

  suspend fun editFolder(folder: FavoriteFolder, title: String, public: Boolean) = edit { BiliFavoriteApi.editFavoriteFolder(folder.id, title, public) }

  suspend fun deleteFolder(folder: FavoriteFolder) = edit { BiliFavoriteApi.deleteFavoriteFolder(folder.id) }

  private suspend fun edit(change: () -> Unit) {
    io(change)
    val folders = io { BiliFavoriteApi.getFavoriteFolders(mid) }
    _state.update { it.copy(folders = folders) }
  }
}

private const val RECENT = 12

enum class HistoryFilter(val label: String, val type: String, val business: String) {
  ALL("全部", "", "all"), VIDEO("视频", "archive", "archive"), LIVE("直播", "live", "live"), ARTICLE("专栏", "article", "article")
}

/** 历史列表里的一行：日期标题或一条记录。 */
sealed interface HistoryEntry {
  data class Day(val label: String) : HistoryEntry
  data class Item(val value: AccountHistoryItem) : HistoryEntry
}

data class HistoryCondition(val filter: HistoryFilter = HistoryFilter.ALL, val keyword: String = "", /** 大于 0 时从这一刻往前翻。 */ val before: Long = 0L)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
  private val _condition = MutableStateFlow(HistoryCondition())
  val condition = _condition.asStateFlow()
  private val shelf = LoaderShelf(::build)

  fun loader(condition: HistoryCondition): PagedLoader<*, HistoryEntry> = shelf[condition]

  fun change(condition: HistoryCondition) {
    _condition.value = condition
  }

  /** 刚看过的挪到“今天”最前面。搜索结果和“从某天往前看”不是按最近排的，不动。 */
  fun watched(ids: List<String>) {
    val shown = _condition.value
    if (shown.keyword.isBlank() && shown.before == 0L) shelf[shown].edit { movedToToday(it, ids) }
  }

  private fun build(condition: HistoryCondition): PagedLoader<HistoryPageKey, HistoryEntry> {
    val days = DayMarks()
    return PagedLoader(viewModelScope, HistoryPageKey(HistoryCursor(viewAt = condition.before), 1), ::entryId) { key ->
      if (key.page == 1) days.reset()
      if (condition.keyword.isNotBlank()) {
        val page = BiliHistoryApi.searchHistory(condition.keyword, key.page, condition.filter.business)
        PageSlice(days.mark(page.items), key.copy(page = key.page + 1).takeIf { page.hasMore })
      } else {
        val page = BiliHistoryApi.getHistory(key.cursor, condition.filter.type)
        val local = if (condition.filter == HistoryFilter.LIVE && key.page == 1 && condition.before == 0L) localLive() else emptyList()
        val items = (page.items + local).distinctBy { it.stableId }.let { if (local.isEmpty()) it else it.sortedByDescending(AccountHistoryItem::viewAt) }
        PageSlice(days.mark(items), HistoryPageKey(page.cursor, key.page + 1).takeIf { page.hasMore })
      }
    }
  }

  /** 服务端不一定记录第三方客户端看过的直播，用本机记录补上。 */
  private fun localLive(): List<AccountHistoryItem> = LiveHistoryStore.read(getApplication(), AccountCenter.mid).map { stored ->
    val room = stored.room
    AccountHistoryItem.Live(room.roomId, room.title, room.uid, room.uname, room.faceUrl, room.coverUrl, room.keyframeUrl, room.areaName, room.parentAreaName, room.liveStatus,
      if (stored.viewedAt > 100_000_000_000L) stored.viewedAt / 1000 else stored.viewedAt)
  }
}

data class HistoryPageKey(val cursor: HistoryCursor, val page: Int)

internal fun entryId(entry: HistoryEntry): Any = when (entry) {
  is HistoryEntry.Day -> "day:${entry.label}"
  is HistoryEntry.Item -> entry.value.stableId
}

/** 挪到“今天”下面；原来那天空了就去掉它的标题。 */
internal fun movedToToday(entries: List<HistoryEntry>, ids: List<String>): List<HistoryEntry> {
  val moved = ids.asReversed().distinct().mapNotNull { id -> entries.firstOrNull { it is HistoryEntry.Item && it.value.sourceId() == id } }
  if (moved.isEmpty()) return entries
  val today = HistoryEntry.Day("今天")
  val rest = entries.filterNot { it in moved || it == today }
  return listOf(today) + moved + rest.filterIndexed { index, entry -> entry !is HistoryEntry.Day || rest.getOrNull(index + 1) is HistoryEntry.Item }
}

/** 日期变化时插入一行标题；跨页连续，不重复插。 */
internal class DayMarks(private val today: () -> LocalDate = { LocalDate.now() }, private val zone: ZoneId = ZoneId.systemDefault()) {
  private var last: String? = null

  fun reset() {
    last = null
  }

  fun mark(items: List<AccountHistoryItem>): List<HistoryEntry> = buildList {
    items.forEach { item ->
      val label = dayLabel(item.viewAt, today(), zone)
      if (label != last) add(HistoryEntry.Day(label))
      last = label
      add(HistoryEntry.Item(item))
    }
  }
}

internal fun dayLabel(epochSeconds: Long, today: LocalDate, zone: ZoneId): String {
  val date = Instant.ofEpochSecond(epochSeconds).atZone(zone).toLocalDate()
  return when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    today.minusDays(2) -> "前天"
    else -> if (date.year == today.year) "${date.monthValue}月${date.dayOfMonth}日" else "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
  }
}

class WatchLaterViewModel : ViewModel() {
  private val mid = com.biliss.core.bili.AccountCenter.mid
  val videos = PagedLoader(viewModelScope, 1, FeedCard::aid) { _: Int -> PageSlice(WatchLater.list(mid), null) }

  init {
    viewModelScope.launch {
      WatchLater.state.map { it?.revision ?: 0 }.distinctUntilChanged().drop(1).collect {
        if (WatchLater.state.value?.mid == mid) videos.refresh()
      }
    }
  }
}

class FolderViewModel(private val route: Route.Folder) : ViewModel() {
  private val account = AccountCenter.mid
  private val folderId = route.folder.id
  private val _header = MutableStateFlow(route)
  val header = _header.asStateFlow()
  private val _keyword = MutableStateFlow("")
  val keyword = _keyword.asStateFlow()
  val videos = PagedLoader(viewModelScope, 1, FeedCard::aid) { page: Int ->
    val query = _keyword.value
    val result = BiliFavoriteApi.getFavoriteVideos(folderId, page, query)
    if (page == 1 && query.isEmpty() && _keyword.value.isEmpty()) {
      _header.update { it.copy(coverUrl = result.cards.firstOrNull()?.coverUrl.orEmpty()) }
    }
    PageSlice(result.cards, (page + 1).takeIf { result.hasMore })
  }

  init {
    val key = account to folderId
    val revision = BiliFavoriteApi.folderChanges.value[key]
    viewModelScope.launch {
      BiliFavoriteApi.folderChanges.map { it[key] }.distinctUntilChanged().collectLatest { version ->
        if (version == revision || AccountCenter.mid != account) return@collectLatest
        val folder = quiet { BiliFavoriteApi.getFavoriteFolders(account) }?.firstOrNull { it.id == folderId }
        // 搜索期间不能拿过滤过的第一条当封面。普通列表的刷新本身就会带回封面。
        val first = if (_keyword.value.isEmpty()) null else quiet { BiliFavoriteApi.getFavoriteVideos(folderId, 1) }
        _header.update { old ->
          old.copy(folder = folder ?: old.folder, coverUrl = if (first == null) old.coverUrl else first.cards.firstOrNull()?.coverUrl.orEmpty())
        }
        videos.refresh()
      }
    }
  }

  fun search(text: String) {
    if (text.trim() == _keyword.value) return
    _keyword.value = text.trim()
    videos.refresh()
  }

  suspend fun remove(card: FeedCard) {
    io { BiliFavoriteApi.removeFavoriteResource(card.aid, card.resourceType, route.folder.id) }
    removed(card)
  }

  private fun removed(card: FeedCard) {
    videos.edit { list -> list.filterNot { it.aid == card.aid } }
    if (_keyword.value.isBlank()) {
      val first = videos.state.value.items.firstOrNull()
      _header.update { it.copy(coverUrl = first?.coverUrl.orEmpty()) }
    }
  }

  suspend fun transfer(card: FeedCard, target: FavoriteFolder, move: Boolean) {
    val owner = AccountCenter.mid
    io {
      if (move) BiliFavoriteApi.moveFavoriteResource(owner, card.aid, card.resourceType, route.folder.id, target.id)
      else BiliFavoriteApi.copyFavoriteResource(owner, card.aid, card.resourceType, route.folder.id, target.id)
    }
    if (move) removed(card)
  }

  suspend fun otherFolders() = io { BiliFavoriteApi.getFavoriteFolders(AccountCenter.mid) }.filterNot { it.id == route.folder.id }
}

data class FollowingCondition(val group: FollowingGroup? = null, val visitedFirst: Boolean = false, val keyword: String = "")

class FollowingViewModel : ViewModel() {
  private val _condition = MutableStateFlow(FollowingCondition())
  val condition = _condition.asStateFlow()
  private val _groups = MutableStateFlow<List<FollowingGroup>>(emptyList())
  val groups = _groups.asStateFlow()
  /** 刚取消关注的人留在列表里，可以马上反悔。 */
  private val _dropped = MutableStateFlow<Set<Long>>(emptySet())
  val dropped = _dropped.asStateFlow()

  private val shelf = LoaderShelf<FollowingCondition, FollowingUser> { now ->
    PagedLoader(viewModelScope, 1, FollowingUser::mid) { page: Int ->
      val order = if (now.visitedFirst) "attention" else ""
      val result = if (now.group != null && now.keyword.isBlank()) BiliFollowApi.getFollowingGroupMembers(now.group.id, page, order)
        else BiliFollowApi.getFollowings(AccountCenter.mid, page, now.keyword, order)
      PageSlice(result.items, (page + 1).takeIf { result.hasMore })
    }
  }
  fun users(condition: FollowingCondition): PagedLoader<*, FollowingUser> = shelf[condition]

  /** 换词只交叉渐变；换分组、换排法按它们在页面上的先后左右换。 */
  fun side(from: FollowingCondition, to: FollowingCondition): Int {
    if (from.keyword != to.keyword) return 0
    if (from.visitedFirst != to.visitedFirst) return if (to.visitedFirst) 1 else -1
    fun place(group: FollowingGroup?) = groups.value.indexOfFirst { it.id == group?.id }
    return place(to.group) - place(from.group)
  }

  init {
    viewModelScope.launch { quiet { BiliFollowApi.getFollowingGroups() }?.let { _groups.value = it } }
  }

  fun change(value: FollowingCondition) {
    _condition.value = value
  }

  suspend fun toggle(user: FollowingUser) {
    val follow = user.mid in _dropped.value
    io { BiliFollowApi.setFollowing(user.mid, follow) }
    _dropped.update { if (follow) it - user.mid else it + user.mid }
  }

  suspend fun move(user: FollowingUser, group: FollowingGroup) = io { BiliFollowApi.setFollowingGroup(user.mid, group.id) }
}

private data class InteractionKey(val reply: MessageCursor = MessageCursor(), val at: MessageCursor = MessageCursor(), val moreReply: Boolean = true, val moreAt: Boolean = true)

class MessagesViewModel : ViewModel() {
  val sessions = PagedLoader(viewModelScope, 0L, AccountMessage::userMid) { end: Long ->
    BiliPrivateMessageApi.getPrivateMessageSessions(end).let { PageSlice(it.items, it.endTimestamp.takeIf { next -> it.hasMore && next > 0 && next != end }) }
  }
  private val interactionLoader = PagedLoader(viewModelScope, InteractionKey(), AccountMessage::id) { key: InteractionKey ->
    val page: InteractionMessagePage = BiliInteractionApi.getInteractionMessages(key.reply, key.at, key.moreReply, key.moreAt)
    PageSlice(page.items, InteractionKey(page.replyCursor, page.atCursor, page.replyHasMore, page.atHasMore).takeIf { page.replyHasMore || page.atHasMore })
  }
  val interactions: PagedLoader<*, AccountMessage> = interactionLoader
  val likes = PagedLoader(viewModelScope, MessageCursor(), AccountMessage::id) { cursor: MessageCursor ->
    BiliInteractionApi.getLikeMessages(cursor).let { PageSlice(it.items, it.cursor.takeIf { _ -> it.hasMore }) }
  }
  /** 快捷回复里没发出去的字，按消息留着。 */
  val drafts = HashMap<Long, String>()
  private val _unread = MutableStateFlow(InteractionUnreadSummary())
  val unread = _unread.asStateFlow()

  init {
    viewModelScope.launch { quiet { BiliInteractionApi.getInteractionUnreadSummary() }?.let { _unread.value = it } }
  }

  suspend fun clearUnread() {
    io { BiliInteractionApi.clearInteractionUnread() }
    _unread.value = InteractionUnreadSummary()
  }

  suspend fun reply(context: Context, message: AccountMessage, text: String) {
    val risk = BiliCommentWebRiskProvider.collect(context)
    io { BiliPrivateMessageApi.replyToMessage(message, text, risk) }
  }

  /** 停在消息页时隔一会儿看看有没有新消息，有的挪到最上面。 */
  suspend fun follow() {
    while (true) {
      delay(15_000)
      if (sessions.state.value.items.isEmpty()) continue
      val fresh = quiet { BiliPrivateMessageApi.getPrivateMessageSessions(0L) }?.items ?: continue
      sessions.edit { list -> (fresh + list).distinctBy { it.userMid }.sortedByDescending { it.time } }
    }
  }

  /** 右边那栏来了新消息或刚发出一条，左边这个人跟着更新并挪到最上面。 */
  fun moved(chat: Route.Chat, newest: AccountMessage) = sessions.edit { list -> withNewest(list, chat.mid, newest) }

  /** 进入会话后本地立即清掉红点。 */
  fun opened(message: AccountMessage) = sessions.edit { list -> list.map { if (it.userMid == message.userMid) it.copy(unreadCount = 0) else it } }
}

internal fun withNewest(list: List<AccountMessage>, mid: Long, newest: AccountMessage): List<AccountMessage> {
  val at = list.indexOfFirst { it.userMid == mid }
  if (at < 0 || newest.time <= list[at].time) return list
  val words = newest.content.ifBlank { newest.subjectTitle }.ifBlank { if (newest.messageType == 2) "[图片]" else list[at].content }
  return listOf(list[at].copy(content = words, time = newest.time, unreadCount = 0)) + list.filterIndexed { index, _ -> index != at }
}

class ChatViewModel(private val route: Route.Chat) : ViewModel() {
  /** 没发出去的字，换个人聊再换回来还在。 */
  var draft by mutableStateOf("")
  private val _emotes = MutableStateFlow<List<BiliEmotePackage>>(emptyList())
  val emotes = _emotes.asStateFlow()

  fun loadEmotes() {
    if (_emotes.value.isEmpty()) viewModelScope.launch { quiet { BiliCommentApi.getReplyEmotes() }?.let { _emotes.value = it } }
  }

  /** 新消息在前。 */
  val messages = PagedLoader(viewModelScope, 0L, AccountMessage::messageKey) { end: Long ->
    val page = BiliPrivateMessageApi.getPrivateMessageHistory(route.mid, end)
    PageSlice(visibleMessages(page.items), page.endSequence.takeIf { page.hasMore })
  }

  init {
    messages.refresh()
  }

  /** 会话在前台时定时取最新一页，对方回复时不用手动刷新；由页面按生命周期启停。 */
  suspend fun follow() {
    while (true) {
      delay(6_000)
      latest()
    }
  }

  private var acknowledged = 0L

  private suspend fun latest() {
    val page = quiet { BiliPrivateMessageApi.getPrivateMessageHistory(route.mid) } ?: return
    val withdrawn = page.items.filter { it.messageType == 5 }.map { it.withdrawTargetMessageKey }.toSet()
    messages.edit { list -> (visibleMessages(page.items) + list).distinctBy { it.messageKey }.filterNot { it.messageKey in withdrawn }.sortedByDescending { it.sequence } }
  }

  /** 用户真正看到会话时才回执已读。 */
  suspend fun markRead() {
    val newest = messages.state.value.items.maxOfOrNull { it.sequence } ?: return
    if (newest <= acknowledged) return
    acknowledged = newest
    quiet { BiliPrivateMessageApi.markPrivateMessageRead(route.mid, newest) }
  }

  suspend fun send(text: String) {
    io { BiliPrivateMessageApi.sendPrivateMessage(AccountCenter.mid, route.mid, text) }
    latest()
  }

  suspend fun sendImage(context: Context, uri: Uri) {
    io {
      val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("图片读取失败")
      val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
      val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
      val image = BiliPrivateMessageApi.uploadPrivateImage(bytes, "image.${mime.substringAfter('/')}", mime, size.outWidth, size.outHeight)
      BiliPrivateMessageApi.sendPrivateImage(AccountCenter.mid, route.mid, image)
    }
    latest()
  }

  suspend fun withdraw(message: AccountMessage) {
    io { BiliPrivateMessageApi.withdrawPrivateMessage(AccountCenter.mid, route.mid, message.messageKey) }
    messages.edit { list -> list.filterNot { it.messageKey == message.messageKey } }
  }
}

/** 撤回指令本身和被它撤回的消息都不显示。 */
internal fun visibleMessages(items: List<AccountMessage>): List<AccountMessage> {
  val withdrawn = items.filter { it.messageType == 5 }.map { it.withdrawTargetMessageKey }.toSet()
  return items.filterNot { it.messageType == 5 || it.withdrawn || it.messageKey in withdrawn }.sortedByDescending { it.sequence }
}
