package com.biliss.feature.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.design.CardGap
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.MessagePane
import com.biliss.core.design.Panes
import com.biliss.core.design.PlayerBackdrop
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.ToneTheme
import com.biliss.core.design.UnderTabs
import com.biliss.core.design.VideoRow
import com.biliss.core.design.formatCount
import com.biliss.core.design.rememberPlayerTone
import com.biliss.core.motion.PlaylistContentActivation
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.PageBackdrop
import com.biliss.core.navigation.ReturnToTop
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
import kotlinx.coroutines.launch

/** 正文区共用的数据，避免各层逐个转手。 */
internal class VideoBodyScope(
  val state: VideoUiState,
  val model: VideoViewModel,
  val comments: CommentViewModel?,
  val panes: VideoPanes,
  val target: CommentNavigationTarget?,
  val activation: PlaylistContentActivation,
  val onTime: (Long) -> Unit,
  /** 断网时为 null，不显示入口。 */
  val menus: PlayerMenus?,
)

/**
 * 只有封面从卡片飞来；标题、作者和操作起飞前就排好，跟着页面那条进度一起显出、上浮。评论和推荐等落位后才挂。
 * 参考 MusicOne PlaylistDetailLayouts 的歌单页：封面是主角，其余一整块。
 */
@Composable
internal fun VideoPageBody(layout: PlayerPageLayout, scope: VideoBodyScope) {
  val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
  val state = scope.state
  val tone = rememberPlayerTone(state.card.coverUrl)
  ToneTheme(tone) { Box(Modifier.fillMaxSize()) {
    PageBackdrop { PlayerBackdrop(Modifier.fillMaxSize()) }
    if (state.error != null && state.info == null) {
      MessagePane(state.error, Modifier.place(layout.details).pageBody(), scope.model::load)
      return@Box
    }
    val side = layout.side
    scope.panes.wide = side != null
    val panes = scope.panes
    if (side != null) {
      layout.WideDetails(18.dp, bottom) { IntroPane(scope, wide = true, it) }
      Column(Modifier.place(side)) { Tabs(scope, bottom) }
    } else {
      Column(Modifier.below(layout)) { Tabs(scope, bottom) }
    }
  } }
}

/** 标签和发弹幕浮在列表上面，列表从它们底下滚过去。 */
@Composable
private fun Tabs(scope: VideoBodyScope, bottom: Dp) {
  val coroutine = rememberCoroutineScope()
  val panes = scope.panes
  val tabs = panes.tabs
  val replies = scope.state.info?.replyCount ?: 0L
  val edge = if (panes.wide) 0.dp else 14.dp
  val inset = if (panes.wide) 0.dp else Gap.S
  UnderTabs({
    DanmakuTabRow(scope.menus.takeUnless { panes.wide }, Modifier.padding(start = edge, end = edge, top = inset), tabs = {
      GlassTabs(tabs.map { if (it == VideoTab.COMMENTS && replies > 0) "评论 ${formatCount(replies)}" else it.label },
        panes.pager.position,
        { index -> coroutine.launch { panes.pager.slideTo(index) } })
    })
  }, body = Modifier.pageBody(), bar = Modifier.pageBody(LocalTabsKept.current)) {
    Panes(panes.pager, Modifier.fillMaxSize(), key = { tabs.getOrNull(it) ?: it }) { index ->
      val padding = PaddingValues(edge, inset + ControlSize.Normal + Gap.M, edge, bottom)
      when (tabs.getOrNull(index)) {
        VideoTab.INTRO -> IntroPane(scope, wide = false, padding)
        VideoTab.COMMENTS -> if (scope.activation.mounted) {
          if (scope.comments == null) LoadingPane()
          else CommentPane(scope.comments, Modifier.fillMaxSize().pageReveal(scope.activation.progress), panes.comments, padding,
            scope.target, scope.onTime)
        }
        VideoTab.EPISODES -> scope.state.info?.let {
          EpisodesPane(it, scope.state.page, panes.episodes, padding, scope.model::selectPage, scope.model::selectEpisode)
        }
        null -> Unit
      }
    }
  }
}

@Composable
private fun IntroPane(scope: VideoBodyScope, wide: Boolean, padding: PaddingValues) {
  // 标题和作者都在首项，按键返回前复用页面回顶，让被回收的目标重新登记。
  if (wide || scope.panes.tabs.getOrNull(scope.panes.pager.current) == VideoTab.INTRO) ReturnToTop(scope.panes.intro)
  val stack = requireStack()
  val related = scope.state.related
  val arrived = rememberEntityDataEntrance(related.isNotEmpty())
  val reveal = Modifier.pageReveal { minOf(scope.activation.progress(), arrived()) }
  LazyVerticalGrid(GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), scope.panes.intro, padding,
    horizontalArrangement = Arrangement.spacedBy(CardGap)) {
    item(key = "header", span = { GridItemSpan(maxLineSpan) }) { VideoHeader(scope.state, scope.model, wide) }
    if (scope.activation.mounted && related.isNotEmpty()) {
      item(key = "related-title", span = { GridItemSpan(maxLineSpan) }) {
        Text("接着看", reveal.padding(top = 26.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
      }
      items(related, key = { "r${it.aid}" }, contentType = { "related" }) { card ->
        val key = rememberSourceKey("related", card.aid.toString())
        VideoRow(card, { stack.open(Route.Video(card), key) }, reveal, cardAnchors(key, RowCoverCorner))
      }
    }
  }
}
