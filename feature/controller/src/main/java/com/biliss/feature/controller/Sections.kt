package com.biliss.feature.controller

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.BangumiExploreCardStyle
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiExploreItem
import com.biliss.core.bili.BangumiExploreSectionKind
import com.biliss.core.bili.BiliFeedApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SavedAccount
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatDuration
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.plainTitle
import com.biliss.core.navigation.route
import com.biliss.core.settings.SettingsStore
import com.biliss.feature.bangumi.BangumiHomeViewModel
import com.biliss.feature.home.FeedViewModel
import com.biliss.feature.live.LiveHomeViewModel
import com.biliss.feature.live.picture
import com.biliss.feature.live.route
import kotlinx.coroutines.flow.drop

/** 主页左边的几项。 */
enum class PadSection(val label: String, val icon: ImageVector) {
  RECOMMEND("推荐", Icons.Rounded.Home),
  BANGUMI("番剧", Icons.Rounded.Movie),
  LIVE("直播", Icons.Rounded.LiveTv),
  MINE("我的", Icons.Rounded.Person),
  SEARCH("搜索", Icons.Rounded.Search),
}

/** 一页要摆的几排，和还没有内容时说什么。 */
@Immutable
internal class PadContent(val shelves: List<PadShelf>, val busy: Boolean, val error: String?, val refresh: () -> Unit)

/** 一排放几张；再多就换到下一排，往下翻比一直往右翻快。 */
private const val PER_ROW = 8

internal fun <T> List<T>.rows(id: String, title: String, more: (() -> Unit)?, item: (T) -> PadItem): List<PadShelf> {
  val chunks = chunked(PER_ROW)
  return chunks.mapIndexed { index, list -> PadShelf("$id$index", if (index == 0) title else "", list.map(item), more = more.takeIf { index == chunks.lastIndex }) }
}

internal typealias PadOpen = (route: Route, cover: String) -> Unit

internal fun FeedCard.pad(open: PadOpen) = PadItem("v:${bvid.ifBlank { aid.toString() }}", title, listOf(uploaderName, if (playCount > 0) "${formatCount(playCount)}播放" else "").filter(String::isNotBlank).joinToString("  ·  "),
  coverUrl, if (durationSeconds > 0) formatDuration(durationSeconds) else "") { open(Route.Video(this), coverUrl) }

internal fun PadRecent.pad(open: PadOpen) = PadItem(id, title, note, cover, progress = progress) { open(route, cover) }

internal fun LiveSearchRoom.pad(open: PadOpen) = PadItem("l:$roomId", title, listOfNotNull(uname, areaName).filter(String::isNotBlank).joinToString("  ·  "), picture, watchedText.orEmpty()) { open(route(), picture) }

internal fun SpaceContentCard.pad(open: PadOpen, note: String = subtitle, wide: Boolean = false): PadItem {
  val picture = if (wide) historyCoverUrl.ifBlank { coverUrl } else coverUrl
  return PadItem("b:$id", plainTitle(title), note, picture, watchProgress?.episodeIndex.orEmpty(), watchProgress?.percent?.let { it / 100f }) { open(route().copy(coverUrl = picture), picture) }
}

internal fun BangumiExploreItem.pad(open: PadOpen) = PadItem("b:$stableId", plainTitle(title), subtitle.ifBlank { tags.joinToString("  ·  ") }, coverUrl, update.removePrefix("更新至").ifBlank { rating?.takeIf { it > 0 }?.let { "%.1f".format(it) }.orEmpty() }) {
  open(Route.Bangumi(seasonId, episodeId, plainTitle(title), coverUrl), coverUrl)
}

/** 推荐：继续看、热门，往下一直是推荐。 */
@Composable
internal fun recommend(recent: RecentModel, open: PadOpen): PadContent {
  val store = SettingsStore.get(LocalContext.current)
  val feed = viewModel(key = "pad/feed") { FeedViewModel(hidden = { store.state.value.hiddenUploaders }) }
  val popular = viewModel(key = "pad/popular") { FeedViewModel({ BiliFeedApi.getPopularFeed(it).cards }) }
  val watched by recent.state.collectAsStateWithLifecycle()
  val cards by feed.state.collectAsStateWithLifecycle()
  val hot by popular.state.collectAsStateWithLifecycle()
  val shelves = remember(watched, cards.items, hot.items) {
    buildList {
      if (watched.items.isNotEmpty()) add(PadShelf(RecentRow, "继续看", watched.items.take(20).map { it.pad(open) }))
      val rows = cards.items.rows("feed", "为你推荐", feed::loadMore) { it.pad(open) }
      addAll(rows.take(1))
      if (hot.items.isNotEmpty()) add(PadShelf("hot", "热门", hot.items.map { it.pad(open) }, more = popular::loadMore))
      addAll(rows.drop(1).mapIndexed { index, row -> if (index == 0) row.copy(title = "接着推荐") else row })
    }
  }
  return PadContent(shelves, cards.items.isEmpty() && cards.error == null, cards.error) { feed.refresh(); popular.refresh(); recent.refresh() }
}

internal const val RecentRow = "recent"

/** 番剧：第一排选频道，下面是这个频道的几排。 */
@Composable
internal fun bangumi(model: BangumiHomeViewModel, channel: BangumiExploreCategory?, onChannel: (BangumiExploreCategory?) -> Unit, open: PadOpen): PadContent {
  val state by model.state.collectAsStateWithLifecycle()
  LaunchedEffect(model) { model.enter() }
  LaunchedEffect(channel) { model.open(channel ?: BangumiExploreCategory.ANIME) }
  val now = state.channels[channel ?: BangumiExploreCategory.ANIME]
  val shelves = remember(state, channel) {
    buildList {
      add(PadShelf("channels", "", listOf(PadItem("all", "推荐", chosen = channel == null) { onChannel(null) }) +
        BangumiExploreCategory.entries.map { PadItem(it.name, it.label, chosen = channel == it) { onChannel(it) } }, ShelfKind.PILL))
      val watching = if (channel == null) state.watching else state.watching(channel)
      if (watching.isNotEmpty()) add(PadShelf("watching", "正在追", watching.map { it.pad(open, state.latest[it.seasonId] ?: it.subtitle, wide = true) }.distinctBy(PadItem::id)))
      val featured = if (channel == null) state.featured.filter { it.route is Route.Bangumi }.map { item ->
        PadItem("f:${item.id}", item.title, "", item.banner) { open(item.route, item.banner) }
      } else now?.page?.banner.orEmpty().map { it.copy(coverUrl = it.heroCoverUrl).pad(open) }
      if (featured.isNotEmpty()) add(PadShelf("featured", "本期推荐", featured.distinctBy(PadItem::id)))
      val today = now?.timetable?.firstOrNull { it.today }?.episodes.orEmpty()
      if (today.isNotEmpty()) add(PadShelf("today", "今天更新", today.map { PadItem("t:${it.seasonId}/${it.episodeId}", it.title, if (it.published) it.index else "${it.time} 更新", it.coverUrl) { open(Route.Bangumi(it.seasonId, if (it.published) it.episodeId else 0L, it.title, it.coverUrl), it.coverUrl) } }.distinctBy(PadItem::id)))
      now?.page?.sections.orEmpty().filter { it.items.isNotEmpty() && it.kind != BangumiExploreSectionKind.TIMELINE && !it.title.contains("正在追") && !it.title.contains("继续看") }.forEach { section ->
        val poster = section.items.count { it.style == BangumiExploreCardStyle.POSTER } * 2 > section.items.size
        add(PadShelf("s:${section.stableId}", section.title, section.items.map { it.pad(open) }.distinctBy(PadItem::id), if (poster) ShelfKind.POSTER else ShelfKind.COVER))
      }
    }.distinctBy(PadShelf::id)
  }
  return PadContent(shelves, shelves.size == 1 && now?.error == null, now?.error?.takeIf { shelves.size == 1 }) { model.enter(); model.refreshWatching(); model.open(channel ?: BangumiExploreCategory.ANIME, true) }
}

/** 直播：分区、关注的、推荐的，往下是这个分区全部在播的。 */
@Composable
internal fun live(model: LiveHomeViewModel, open: PadOpen): PadContent {
  val state by model.state.collectAsStateWithLifecycle()
  val loader = model.rooms(state.place)
  val rooms by key(loader) { loader.state.collectAsStateWithLifecycle() }
  val area = state.area
  val shelves = remember(state, rooms.items) {
    buildList {
      if (state.areas.isNotEmpty()) add(PadShelf("areas", "", listOf(PadItem("all", "全部", chosen = area == null) { model.choose(null) }) +
        state.areas.map { group -> PadItem(group.parent.stableId, group.parent.name, chosen = area == group.parent) { model.choose(group.parent) } }, ShelfKind.PILL))
      if (area == null && state.following.isNotEmpty()) add(PadShelf("following", "我关注的", state.following.map { it.pad(open) }.distinctBy(PadItem::id)))
      if (area == null && state.featured.isNotEmpty()) add(PadShelf("featured", "推荐直播", state.featured.map { it.pad(open) }.distinctBy(PadItem::id)))
      addAll(rooms.items.rows("room", area?.name ?: "正在直播", loader::loadMore) { it.pad(open) })
    }
  }
  return PadContent(shelves, rooms.items.isEmpty() && rooms.error == null && !rooms.end, rooms.error?.takeIf { rooms.items.isEmpty() }, model::refresh)
}

/** 我的：历史、稍后再看、追番、收藏夹，最下面切换账号。 */
@Composable
internal fun mine(model: LibraryModel, accounts: List<SavedAccount>, mid: Long, open: PadOpen, onSwitch: (Long) -> Unit, onLogin: () -> Unit): PadContent {
  val history by model.history.state.collectAsStateWithLifecycle()
  val later by model.later.state.collectAsStateWithLifecycle()
  val anime by model.anime.state.collectAsStateWithLifecycle()
  val drama by model.drama.state.collectAsStateWithLifecycle()
  val folders by model.folders.collectAsStateWithLifecycle()
  val shelves = buildList {
    if (mid > 0L) {
      if (history.items.isNotEmpty()) add(PadShelf("history", "历史", history.items.map { it.pad(open) }, more = model.history::loadMore))
      if (later.items.isNotEmpty()) add(PadShelf("later", "稍后再看", later.items.map { it.pad(open) }))
      if (anime.items.isNotEmpty()) add(PadShelf("anime", "追番", anime.items.map { it.pad(open) }.distinctBy(PadItem::id), ShelfKind.POSTER, more = model.anime::loadMore))
      if (drama.items.isNotEmpty()) add(PadShelf("drama", "追剧", drama.items.map { it.pad(open) }.distinctBy(PadItem::id), ShelfKind.POSTER, more = model.drama::loadMore))
      folders.forEach { folder ->
        val cards by model.folder(folder.id).state.collectAsStateWithLifecycle()
        add(PadShelf("folder${folder.id}", folder.title, cards.items.map { it.pad(open) }, more = model.folder(folder.id)::loadMore,
          hint = cards.error ?: "正在取…") { model.openFolder(folder.id) })
      }
    }
    add(PadShelf("accounts", if (mid > 0L) "切换账号" else "登录后可以看历史、收藏和追番", accounts.map { account ->
      PadItem("a:${account.mid}", account.name, "", account.face, chosen = account.mid == mid) { onSwitch(account.mid) }
    } + PadItem("add", if (accounts.isEmpty()) "扫码登录" else "添加账号", icon = Icons.Rounded.Add, act = onLogin), ShelfKind.FACE))
  }
  return PadContent(shelves, mid > 0L && history.refreshing && history.items.isEmpty(), null, model::refresh)
}
