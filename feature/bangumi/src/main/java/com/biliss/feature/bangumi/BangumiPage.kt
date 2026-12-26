package com.biliss.feature.bangumi

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.design.DrawerState
import com.biliss.core.design.PanesState
import com.biliss.core.design.rememberDrawer
import com.biliss.core.design.rememberPanes
import com.biliss.core.motion.collectSettled
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.RecentVideo
import com.biliss.core.playerui.EndLayer
import com.biliss.core.playerui.NextItem
import com.biliss.core.playerui.PanelVideo
import com.biliss.core.playerui.PlayerPage
import com.biliss.core.playerui.RememberRecent
import com.biliss.core.playerui.SubtitleLayer
import com.biliss.core.playerui.VodControls
import com.biliss.core.playerui.VodDanmakuLayer
import com.biliss.core.playerui.rememberPlayerController
import com.biliss.core.playerui.rememberPlayerMenus
import com.biliss.core.playerui.rememberVodDanmaku
import com.biliss.feature.comment.CommentSubject
import com.biliss.feature.comment.CommentViewModel
import kotlin.math.floor
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 由离线模块提供；为 null 时不显示缓存入口。 */
val LocalBangumiDownload = staticCompositionLocalOf<((BangumiSeason, BangumiEpisode?) -> Unit)?> { null }

@Composable
fun BangumiPage(route: Route.Bangumi, frame: PageFrame<Route>, stack: PageStack<Route>) {
  val context = LocalContext.current.applicationContext
  val model = viewModel { BangumiViewModel(route, context.getSharedPreferences("bangumi_episode", Context.MODE_PRIVATE)) }
  val state by model.state.collectSettled()
  val controller = rememberPlayerController(frame)
  val danmaku = rememberVodDanmaku(controller)
  val scope = rememberCoroutineScope()
  val season = state.season
  val episode = state.episode
  val comments = episode?.takeIf { it.aid > 0 }?.let { viewModel(key = "comments/${it.aid}") { CommentViewModel(CommentSubject(it.aid, 1)) } }
  LaunchedEffect(comments?.editing) { controller.pauseWhileEditing(comments?.editing == true) }
  val panes = rememberBangumiPanes(season)
  val menus = rememberPlayerMenus(controller, danmaku, if (season != null && season.group(episode?.id ?: 0L).size > 1)
    ({ controller.leaveFullscreen { scope.launch { panes.showEpisodes() } } }) else null,
    episode?.takeIf { season?.isMovie() != true }?.label(season?.seasonType ?: 0)?.takeIf { it.isNotBlank() && it.length <= 8 })
  val next = episode?.let { season?.next(it.id) }
  val playNext = next?.let { { model.play(it) } }
  val type = season?.seasonType ?: 0
  val name = season?.title ?: route.title
  // 大字永远是番剧名，小字永远是当前这集；底栏、通知栏、最近看过都用这两句。
  val part = episode?.let { season.part(it) }.orEmpty()
  val full = listOfNotNull(name, episode?.fullTitle(type)?.takeIf { it.isNotBlank() && season?.isMovie() != true }).joinToString("  ")
  PlayerPage(
    frame, stack, controller,
    coverUrl = route.coverUrl.ifBlank { season?.coverUrl.orEmpty() },
    media = remember(model) { model.state.map { now -> now.episode?.let { now.selection } } },
    onLoad = { play ->
      // 界面上可能还扣着旧的，直接问数据源要最新的。
      val now = model.state.value
      now.episode?.let { chosen -> controller.engine.load(PlaybackRequest(
        key = frame.key, videoUrl = "https://www.bilibili.com/bangumi/play/ep${chosen.id}", title = now.season?.title ?: route.title, artist = now.season.part(chosen),
        coverUrl = chosen.coverUrl.ifBlank { route.coverUrl }, startPositionMs = model.takeStartPosition(), playWhenReady = play,
        seasonId = now.season?.seasonId ?: route.seasonId, seasonType = now.season?.seasonType ?: 0)) }
    },
    mini = { if (season == null || episode == null) null else {
      val cover = route.coverUrl.ifBlank { season.coverUrl }
      PanelVideo(Route.Bangumi(season.seasonId, episode.id, name, cover), name, part, cover)
    } },
    onForeground = model::setActive,
    underlay = { settled ->
      VodDanmakuLayer(controller, danmaku, settled)
      SubtitleLayer(controller, settled)
    },
    controls = { VodControls(controller, menus, full, playNext, bangumiExtras(season, episode)) },
    above = { active ->
      EndLayer(controller, active,
        next = next?.let { NextItem(it.fullTitle(type), it.coverUrl.ifBlank { route.coverUrl }, playNext!!) },
        recommendations = state.related,
        onReplay = { controller.seekTo(0L); controller.engine.play(frame.key) },
        onOpen = { card, key -> controller.leaveFullscreen { stack.open(Route.Video(card), key) } })
    },
  ) { layout, activation ->
    BangumiBody(layout, BangumiBodyScope(route, state, model, comments, panes, activation,
      onTime = { controller.seekTo(it * 1000L) }, menus = menus.takeIf { it.canSend }))
  }
  if (season != null) EpisodeDrawer(route, state, model, panes)
  RememberRecent(controller, episode?.id) {
    if (season == null || episode == null) null
    else RecentVideo(episode.bvid, episode.aid, name, route.coverUrl.ifBlank { season.coverUrl }, part, 0L, 0L, seasonId = season.seasonId, episodeId = episode.id, seasonType = type)
  }
}

private fun BangumiSeason?.part(episode: BangumiEpisode): String = if (this == null) "" else if (isMovie()) typeName else episode.fullTitle(seasonType)

internal enum class BangumiTab(val label: String) { EPISODES("选集"), COMMENTS("评论") }

/** 正文的滚动位置和选集的排法。横屏右侧用标签切换，竖屏是一条到底，没有标签。 */
@Stable
internal class BangumiPanes(val pager: PanesState, val intro: LazyGridState, val episodes: LazyGridState, val comments: LazyListState,
  val drawer: DrawerState, style: MutableState<Boolean?>, part: MutableState<Int?>) {
  var tabs: List<BangumiTab> = BangumiTab.entries
  var wide = false
  /** 手动选过的排法和分段；没选过按集数和正在放的来。 */
  var compact by style
  var picked by part

  fun numbers(season: BangumiSeason): Boolean = compact ?: (season.episodes.size > RangeSize)

  fun range(season: BangumiSeason, playing: Long): Int =
    (picked ?: (season.episodes.indexOfFirst { it.id == playing }.coerceAtLeast(0) / RangeSize)).coerceIn(0, (season.episodes.pages() - 1).coerceAtLeast(0))

  suspend fun showEpisodes() {
    if (wide) tabs.indexOf(BangumiTab.EPISODES).takeIf { it >= 0 }?.let { pager.slideTo(it) }
    else drawer.open()
  }

  /** 当前可见列表是否停在顶部，决定下拉是返回还是滚动。 */
  fun atTop(model: CommentViewModel?): Boolean = if (wide) !intro.canScrollBackward else model?.floor?.value == null && !comments.canScrollBackward
}

@Composable
private fun rememberBangumiPanes(season: BangumiSeason?): BangumiPanes {
  val holder = remember { arrayOfNulls<BangumiPanes>(1) }
  val pager = rememberPanes { holder[0]?.tabs?.size ?: BangumiTab.entries.size }
  val intro = rememberLazyGridState()
  val episodes = rememberLazyGridState()
  val comments = rememberLazyListState()
  val drawer = rememberDrawer()
  val style = rememberSaveable { mutableStateOf<Boolean?>(null) }
  val part = rememberSaveable { mutableStateOf<Int?>(null) }
  val panes = remember { BangumiPanes(pager, intro, episodes, comments, drawer, style, part).also { holder[0] = it } }
  // 电影没有选集，右边直接是评论；资料没到之前先占位，免得标签跳动。
  panes.tabs = if (season?.isMovie() == true) listOf(BangumiTab.COMMENTS) else BangumiTab.entries
  var last by rememberSaveable { mutableLongStateOf(0L) }
  LaunchedEffect(season?.seasonId) {
    val now = season?.seasonId ?: return@LaunchedEffect
    if (last != 0L && last != now) panes.picked = null
    last = now
  }
  return panes
}
