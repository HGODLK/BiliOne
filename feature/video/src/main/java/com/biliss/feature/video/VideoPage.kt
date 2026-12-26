package com.biliss.feature.video

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.motion.collectSettled
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.RecentVideo
import com.biliss.core.playerui.EndLayer
import com.biliss.core.playerui.PanelVideo
import com.biliss.core.playerui.NextItem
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun VideoPage(route: Route.Video, frame: PageFrame<Route>, stack: PageStack<Route>) {
  val viewModel = viewModel { VideoViewModel(route) }
  val state by viewModel.state.collectSettled()
  val controller = rememberPlayerController(frame)
  val danmaku = rememberVodDanmaku(controller)
  val scope = rememberCoroutineScope()
  val info = state.info
  // 评论按稿件缓存，换集后回到原稿件仍是之前的位置。
  val comments = info?.let { current ->
    viewModel(key = "comments/${current.aid}") { CommentViewModel(CommentSubject(current.aid, 1, current.uploaderMid)) }
  }
  val panes = rememberVideoPanes(
    tabs = videoTabs(info),
    intro = rememberLazyGridState(),
    comments = rememberLazyListState(),
    episodes = rememberLazyListState(),
  )
  LaunchedEffect(comments?.editing) { controller.pauseWhileEditing(comments?.editing == true) }
  LaunchedEffect(route.comment) { if (route.comment != null) panes.show(VideoTab.COMMENTS) }
  val menus = rememberPlayerMenus(controller, danmaku,
    if (hasEpisodes(info)) ({ controller.leaveFullscreen { scope.launch { panes.show(VideoTab.EPISODES) } } }) else null)
  val next = nextEpisode(info, state.page)
  val playNext = next?.let { { viewModel.play(it) } }

  PlayerPage(
    frame, stack, controller,
    coverUrl = route.card.coverUrl,
    media = remember(viewModel) { viewModel.state.map { it.selection } },
    onLoad = { play ->
      // 界面上可能还扣着旧的，直接问数据源要最新的。
      val now = viewModel.state.value
      controller.engine.load(PlaybackRequest(
        key = frame.key, videoUrl = now.url, title = now.info?.title ?: now.card.title, artist = now.info?.uploaderName ?: now.card.uploaderName,
        coverUrl = now.card.coverUrl, page = now.page, startPositionMs = viewModel.takeStartPosition(), playWhenReady = play))
    },
    mini = { info?.let { PanelVideo(Route.Video(state.card.copy(uploaderName = it.uploaderName), state.page), it.title, it.uploaderName, it.coverUrl.ifBlank { state.card.coverUrl }) } },
    onForeground = viewModel::setActive,
    underlay = { settled ->
      VodDanmakuLayer(controller, danmaku, settled)
      SubtitleLayer(controller, settled)
    },
    controls = { VodControls(controller, menus, info?.title ?: state.card.title, playNext, videoExtras(state)) },
    above = { active ->
      EndLayer(controller, active,
        next = next?.let {
          when (it) {
            is NextEpisode.Page -> NextItem("P${it.page.page} ${it.page.part}", state.card.coverUrl, playNext!!)
            is NextEpisode.Episode -> NextItem(it.episode.title, it.episode.coverUrl, playNext!!)
          }
        },
        recommendations = state.related,
        onReplay = { controller.seekTo(0L); controller.engine.play(frame.key) },
        onOpen = { card, key -> controller.leaveFullscreen { stack.open(Route.Video(card), key) } })
    },
  ) { layout, activation ->
    VideoPageBody(layout, VideoBodyScope(state, viewModel, comments, panes, route.comment, activation,
      onTime = { controller.seekTo(it * 1000L) }, menus = menus.takeIf { it.canSend }))
  }
  RememberRecent(controller, info?.let { it.bvid to state.page }) {
    info?.let { RecentVideo(it.bvid, it.aid, it.title, it.coverUrl.ifBlank { state.card.coverUrl }, it.uploaderName, 0L, 0L, state.page?.page ?: 1, state.page?.cid ?: 0L) }
  }
}
