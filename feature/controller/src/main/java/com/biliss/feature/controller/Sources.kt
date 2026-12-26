package com.biliss.feature.controller

import com.biliss.core.bili.WatchLater
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountHistoryItem
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.BiliFavoriteApi
import com.biliss.core.bili.BiliHistoryApi
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.HistoryCursor
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.VideoPage
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.route
import com.biliss.core.navigation.videoStub
import com.biliss.core.player.RecentVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 看过或正要看的一样东西；[route] 重新打开时用。 */
data class PadRecent(val id: String, val title: String, val note: String, val cover: String, val route: Route, val progress: Float? = null)

fun recentId(route: Route): String = when (route) {
  is Route.Video -> "v:${route.card.bvid.ifBlank { route.card.aid.toString() }}"
  is Route.Bangumi -> if (route.seasonId > 0) "b:${route.seasonId}" else "e:${route.episodeId}"
  is Route.Live -> "l:${route.roomId}"
  else -> route.toString()
}

/** 专栏在这里打不开，不列。 */
internal fun AccountHistoryItem.recent(): PadRecent? = when (this) {
  is AccountHistoryItem.Video -> Route.Video(card).let { PadRecent(recentId(it), card.title, card.uploaderName, card.coverUrl, it) }
  is AccountHistoryItem.Bangumi -> {
    val cover = bangumi.historyCoverUrl.ifBlank { bangumi.coverUrl }
    val route = bangumi.route().copy(coverUrl = cover)
    PadRecent(recentId(route), card.title, bangumi.watchProgress?.episodeIndex?.ifBlank { null } ?: mediaLabel, cover, route, bangumi.watchProgress?.percent?.let { it / 100f })
  }
  is AccountHistoryItem.Live -> {
    val cover = coverUrl.orEmpty().ifBlank { keyframeUrl.orEmpty() }
    PadRecent("l:$roomId", title, anchorName, cover, Route.Live(roomId, title, cover, anchorName, anchorFace.orEmpty()))
  }
  is AccountHistoryItem.Article -> null
}

/** 本机记的最后一个视频，带着看到哪里。 */
fun RecentVideo.recent(): PadRecent {
  if (seasonId > 0L) Route.Bangumi(seasonId, episodeId, title, coverUrl).let { return PadRecent(recentId(it), title, uploader, coverUrl, it, if (durationMs > 0) (positionMs / durationMs.toFloat()).coerceIn(0f, 1f) else null) }
  val card = videoStub(bvid.ifBlank { "av$aid" }, title, coverUrl, cid).copy(aid = aid, uploaderName = uploader)
  val route = Route.Video(card, if (cid > 0L) VideoPage(page, cid, "", 0L) else null, positionMs)
  return PadRecent(recentId(route), title, uploader, coverUrl, route, if (durationMs > 0) (positionMs / durationMs.toFloat()).coerceIn(0f, 1f) else null)
}

/** 刚看的排最前，其余照服务端的顺序。 */
internal fun mergeRecent(seen: List<PadRecent>, server: List<PadRecent>): List<PadRecent> = (seen + server).distinctBy(PadRecent::id)

data class RecentState(val seen: List<PadRecent> = emptyList(), val server: List<PadRecent> = emptyList(), val loaded: Boolean = false) {
  val items: List<PadRecent>
    get() = mergeRecent(seen, server)
}

/** “继续看”。每个账号一份。 */
class RecentModel(private val mid: Long, local: PadRecent?) : ViewModel() {
  // 没登录就没有历史，至少有本机最后看的那个。
  private val _state = MutableStateFlow(RecentState(seen = listOfNotNull(local.takeIf { mid <= 0L }), loaded = mid <= 0L))
  val state = _state.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    if (mid <= 0L) return
    viewModelScope.launch {
      val page = quiet { BiliHistoryApi.getHistory() }
      _state.update { it.copy(server = page?.items?.mapNotNull(AccountHistoryItem::recent) ?: it.server, loaded = true) }
    }
  }

  fun watched(item: PadRecent) = _state.update { state -> state.copy(seen = listOf(item) + state.seen.filterNot { it.id == item.id }) }
}

/** “我的”：历史、稍后再看、追番追剧和每个收藏夹；收藏夹翻到才取。 */
class LibraryModel(private val mid: Long) : ViewModel() {
  val history = PagedLoader(viewModelScope, HistoryCursor(), PadRecent::id) { cursor ->
    val page = BiliHistoryApi.getHistory(cursor)
    PageSlice(page.items.mapNotNull(AccountHistoryItem::recent), page.cursor.takeIf { page.hasMore })
  }
  val later = PagedLoader(viewModelScope, 1, FeedCard::aid) { _: Int -> PageSlice(WatchLater.list(mid), null) }

  init {
    viewModelScope.launch {
      WatchLater.state.map { it?.revision ?: 0 }.distinctUntilChanged().drop(1).collect {
        if (WatchLater.state.value?.mid == mid) later.refresh()
      }
    }
  }
  val anime = follows(1)
  val drama = follows(2)
  private val _folders = MutableStateFlow<List<FavoriteFolder>>(emptyList())
  val folders = _folders.asStateFlow()
  private val loaders = HashMap<Long, PagedLoader<Int, FeedCard>>()

  init {
    refresh()
  }

  private fun follows(type: Int) = PagedLoader(viewModelScope, 1, SpaceContentCard::id) { page: Int ->
    val found = BiliBangumiApi.getSpaceBangumi(mid, type, page)
    PageSlice(found.cards, (page + 1).takeIf { found.hasMore })
  }

  fun refresh() {
    if (mid <= 0L) return
    listOf(history, later, anime, drama).forEach { it.refresh() }
    loaders.values.forEach { it.refresh() }
    viewModelScope.launch { quiet { BiliFavoriteApi.getFavoriteFolders(mid) }?.let { list -> _folders.value = list.filter { it.mediaCount > 0 } } }
  }

  /** 看完回来只有历史会变。 */
  fun refreshHistory() {
    if (mid > 0L) history.refresh()
  }

  fun folder(id: Long): PagedLoader<Int, FeedCard> = loaders.getOrPut(id) {
    PagedLoader(viewModelScope, 1, FeedCard::aid) { page: Int -> BiliFavoriteApi.getFavoriteVideos(id, page).let { PageSlice(it.cards, (page + 1).takeIf { _ -> it.hasMore }) } }
  }

  fun openFolder(id: Long) {
    val loader = folder(id)
    if (loader.state.value.let { it.items.isEmpty() && !it.refreshing && !it.end }) loader.refresh()
  }
}

internal suspend fun <T> quiet(block: () -> T): T? = try {
  withContext(Dispatchers.IO) { block() }
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
}
