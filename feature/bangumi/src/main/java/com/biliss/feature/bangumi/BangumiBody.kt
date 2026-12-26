package com.biliss.feature.bangumi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.design.CardGap
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.MessagePane
import com.biliss.core.design.Panes
import com.biliss.core.design.PlayerBackdrop
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.ToneTheme
import com.biliss.core.design.UnderTabs
import com.biliss.core.design.VideoRow
import com.biliss.core.design.formatCount
import com.biliss.core.design.rememberPlayerTone
import com.biliss.core.motion.PlaylistContentActivation
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.PageBackdrop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageBody
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.playerui.DanmakuTabRow
import com.biliss.core.playerui.LocalTabsKept
import com.biliss.core.playerui.PlayerMenus
import com.biliss.core.playerui.PlayerPageLayout
import com.biliss.core.playerui.WideDetails
import com.biliss.core.playerui.below
import com.biliss.core.playerui.place
import com.biliss.feature.comment.CommentPane
import com.biliss.feature.comment.CommentViewModel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

internal class BangumiBodyScope(
  val route: Route.Bangumi,
  val state: BangumiUiState,
  val model: BangumiViewModel,
  val comments: CommentViewModel?,
  val panes: BangumiPanes,
  val activation: PlaylistContentActivation,
  val onTime: (Long) -> Unit,
  /** 断网时为 null，不显示入口。 */
  val menus: PlayerMenus?,
) {
  val cover: String
    get() = route.coverUrl.ifBlank { state.season?.coverUrl.orEmpty() }
}

/** 横屏：播放器下面是海报和片名，右边选集和评论。竖屏：片名、选集、简介、评论依次往下，一条滚到底。 */
@Composable
internal fun BangumiBody(layout: PlayerPageLayout, scope: BangumiBodyScope) {
  val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
  val tone = rememberPlayerTone(scope.cover)
  ToneTheme(tone) {
    Box(Modifier.fillMaxSize()) {
      PageBackdrop { PlayerBackdrop(Modifier.fillMaxSize()) }
      val error = scope.state.error
      if (error != null && scope.state.episode == null) {
        MessagePane(error, Modifier.place(layout.details).pageBody(), scope.model::load)
        return@Box
      }
      val side = layout.side
      scope.panes.wide = side != null
      if (side != null) {
        layout.WideDetails(20.dp, bottom) { WideIntro(scope, it) }
        Column(Modifier.place(side)) { SidePanes(scope, bottom) }
      } else Column(Modifier.below(layout)) { TallPane(scope, bottom) }
    }
  }
}

@Composable
private fun reveal(scope: BangumiBodyScope): Modifier {
  val arrived = rememberEntityDataEntrance(scope.state.season != null)
  return Modifier.pageReveal { minOf(scope.activation.progress(), arrived()) }
}

@Composable
private fun WideIntro(scope: BangumiBodyScope, padding: PaddingValues) {
  val season = scope.state.season
  val reveal = reveal(scope)
  val stack = requireStack()
  LazyVerticalGrid(GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), scope.panes.intro, padding, horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardGap)) {
    item(key = "series", span = { GridItemSpan(maxLineSpan) }) { SeriesSpread(scope) }
    if (!scope.activation.mounted || season == null) return@LazyVerticalGrid
    // 电影右边没有选集，花絮和预告放在这里。
    if (season.isMovie()) season.sections.filter { it.episodes.isNotEmpty() }.forEach { group ->
      item(key = "extra${group.id}", span = { GridItemSpan(maxLineSpan) }) { EpisodeStrip(scope, group.title, group.episodes, reveal.padding(top = 14.dp)) }
    }
    if (scope.state.related.isNotEmpty()) {
      item(key = "related", span = { GridItemSpan(maxLineSpan) }) { Text("相关视频", reveal.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge) }
      items(scope.state.related, key = { "r${it.aid}" }, contentType = { "related" }) { card ->
        val key = rememberSourceKey("related", card.aid.toString())
        VideoRow(card, { stack.open(Route.Video(card), key) }, reveal, cardAnchors(key, RowCoverCorner))
      }
    }
  }
}

@Composable
private fun SidePanes(scope: BangumiBodyScope, bottom: Dp) {
  val coroutine = rememberCoroutineScope()
  val panes = scope.panes
  val tabs = panes.tabs
  UnderTabs({
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      Box(Modifier.weight(1f, fill = false)) { GlassTabs(tabs.map { if (it == BangumiTab.COMMENTS && scope.comments != null) commentLabel(scope) else it.label }, panes.pager.position,
        { index -> coroutine.launch { panes.pager.slideTo(index) } }) }
      scope.state.season?.let { Box(Modifier.appears()) { SeasonCapsule(it, scope.model) } }
    }
  }, body = Modifier.pageBody(), bar = Modifier.pageBody(LocalTabsKept.current)) {
    Panes(panes.pager, Modifier.fillMaxSize(), key = { tabs.getOrNull(it) ?: it }) { index ->
      val padding = PaddingValues(4.dp, ControlSize.Normal + Gap.M, 4.dp, bottom)
      if (scope.activation.mounted) when (tabs.getOrNull(index)) {
        BangumiTab.EPISODES -> if (scope.state.season == null) LoadingPane() else EpisodesPane(scope, padding)
        BangumiTab.COMMENTS -> Comments(scope, padding)
        null -> Unit
      }
    }
  }
}

@Composable
private fun commentLabel(scope: BangumiBodyScope): String {
  val total = scope.comments?.total?.collectAsStateWithLifecycle()?.value ?: 0L
  return if (total > 0) "评论 ${formatCount(total)}" else "评论"
}

@Composable
private fun Comments(scope: BangumiBodyScope, padding: PaddingValues) {
  if (scope.comments == null) LoadingPane()
  else CommentPane(scope.comments, Modifier.fillMaxSize().pageReveal(scope.activation.progress), scope.panes.comments, padding, null, scope.onTime)
}

@Composable
private fun TallPane(scope: BangumiBodyScope, bottom: Dp) {
  val season = scope.state.season
  // 断网时没有发弹幕那一行，也不留空。
  val padding = PaddingValues(20.dp, if (scope.menus == null) Gap.L else Gap.S + ControlSize.Normal + Gap.M, 20.dp, bottom)
  val reveal = reveal(scope)
  val header: LazyListScope.() -> Unit = { series(scope, reveal) }
  // 飞行途中不换列表，否则正在接标题的位置会丢。
  val comments = scope.comments.takeIf { scope.activation.mounted }
  UnderTabs({
    DanmakuTabRow(scope.menus, Modifier.padding(start = 14.dp, end = 14.dp, top = Gap.S))
  }, body = Modifier.pageBody(), bar = Modifier.pageBody(LocalTabsKept.current)) {
    if (comments == null) LazyColumn(Modifier.fillMaxSize(), scope.panes.comments, padding, content = header)
    else CommentPane(comments, Modifier.fillMaxSize(), scope.panes.comments, padding, null, scope.onTime, reveal, header)
  }
}

private fun LazyListScope.series(scope: BangumiBodyScope, reveal: Modifier) {
  item(key = "series") { SeriesHead(scope) }
  val season = scope.state.season
  if (!scope.activation.mounted || season == null) return
  if (!season.isMovie()) episodes(scope, season, reveal)
  season.sections.filter { it.episodes.isNotEmpty() }.forEach { group -> item(key = "extra${group.id}") { EpisodeStrip(scope, group.title, group.episodes, reveal.padding(top = 22.dp)) } }
  item(key = "about") { About(season, reveal.padding(top = 24.dp)) }
  if (scope.state.related.isNotEmpty()) item(key = "related") {
    val stack = requireStack()
    Column(reveal.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
      Text("相关视频", style = MaterialTheme.typography.titleLarge)
      ShelfRow { items(scope.state.related, key = { it.aid }) { card ->
        val key = rememberSourceKey("related", card.aid.toString())
        VideoRow(card, { stack.open(Route.Video(card), key) }, Modifier.fillParentMaxWidth(.82f), cardAnchors(key, RowCoverCorner))
      } }
    }
  }
  item(key = "comments") { Text(commentLabel(scope), reveal.padding(top = 26.dp), style = MaterialTheme.typography.titleLarge) }
}
