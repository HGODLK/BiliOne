package com.biliss.feature.live

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.DanmakuInlineEmote
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.live.LiveChatContent
import com.biliss.core.bili.live.LiveChatMessage
import com.biliss.core.danmaku.DanmakuState
import com.biliss.core.danmaku.liveDanmakuStyle
import com.biliss.core.danmaku.rememberDanmakuState
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.motion.appears
import com.biliss.core.motion.awaitSettled
import com.biliss.core.motion.collectSettled
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackStatus
import com.biliss.core.playerui.ControlFrame
import com.biliss.core.playerui.DanmakuToggle
import com.biliss.core.playerui.FullscreenButton
import com.biliss.core.playerui.Morph
import com.biliss.core.playerui.PlayPause
import com.biliss.core.playerui.PlayerAnchorButton
import com.biliss.core.playerui.PlayerButton
import com.biliss.core.playerui.PlayerController
import com.biliss.core.playerui.PlayerPage
import com.biliss.core.playerui.PlayerTextButton
import com.biliss.core.playerui.StageDanmaku
import com.biliss.core.playerui.WhitePill
import com.biliss.core.playerui.expandedHere
import com.biliss.core.playerui.ownedSnapshot
import com.biliss.core.playerui.rememberPlayerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

@Composable
fun LivePage(route: Route.Live, frame: PageFrame<Route>, stack: PageStack<Route>) {
  val app = LocalContext.current.applicationContext as android.app.Application
  val model = viewModel { LiveRoomViewModel(app, route) }
  val state by model.state.collectSettled()
  val controller = rememberPlayerController(frame)
  val overlay = LocalOverlay.current
  val settings = LocalAppSettings.current
  val danmaku = rememberDanmakuState()
  var onTop by remember { mutableStateOf(false) }
  val intro = rememberLazyGridState()
  val chat = rememberLiveChatState()
  remember(controller) {
    controller.seekable = false
    controller.danmakuOn = settings.liveShowDanmaku
  }
  val room = state.room
  val title = room?.title ?: route.title
  val stream = state.play?.sources?.getOrNull(state.source)
  val owned = controller.ownedSnapshot()

  LifecycleStartEffect(onTop) {
    model.setForeground(onTop)
    // 回到前台时画面已经落后，直接追到最新。
    if (onTop) controller.engine.seekToLiveEdge(controller.key)
    onStopOrDispose { model.setForeground(false) }
  }
  LaunchedEffect(settings) { danmaku.updateStyle(settings.liveDanmakuStyle()) }
  LaunchedEffect(model, danmaku) { model.incoming.collect { if (controller.danmakuOn) danmaku.append(listOf(it.toDanmaku())) } }
  LaunchedEffect(owned?.status) { if (owned?.status is PlaybackStatus.Failed) model.onTrouble() }
  LaunchedEffect(owned?.firstFrameRendered) { if (owned?.firstFrameRendered == true) model.onReady() }
  LaunchedEffect(controller.clock.buffering, owned != null) {
    if (owned != null && controller.clock.buffering) {
      delay(8_000)
      model.onTrouble()
    }
  }

  PlayerPage(
    frame, stack, controller,
    coverUrl = route.coverUrl.ifBlank { room?.keyframeUrl ?: room?.coverUrl.orEmpty() },
    media = remember(model) { model.state.map { now -> now.play?.sources?.getOrNull(now.source)?.let { now.token } } },
    onLoad = { ready ->
      // 直播没有“先取好地址再等”这一步，停稳了再开始放。
      if (!ready) frame.motion.awaitSettled()
      val now = model.state.value
      val source = now.play?.sources?.getOrNull(now.source)
      val place = now.room
      if (source != null && place != null) controller.engine.playLive(controller.key, place.roomId, source, place.title, now.anchor?.name ?: route.anchor)
    },
    onForeground = { onTop = it },
    underlay = { settled -> if (settled) LiveDanmaku(controller, danmaku) },
    controls = {
      ControlFrame(controller, title) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
          PlayPause(controller)
          Morph("reload") { PlayerButton(Icons.Rounded.Refresh, "重新加载") { model.loadPlay(state.play?.currentQn ?: 10_000) } }
          DanmakuToggle(controller)
          Morph("look") { PlayerAnchorButton("弹幕设置", { at -> overlay.panel(at) { LiveDanmakuSettings(model) } }) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
          } }
          if (controller.expandedHere()) Morph("speech") { LiveBarInput(model, chat.speech, controller) }
          Spacer(Modifier.weight(1f))
          state.play?.let { play ->
            Morph("quality") { PlayerTextButton(play.qualities.firstOrNull { it.qn == play.currentQn }?.description ?: "画质") { at ->
              overlay.menu("画质", at, play.qualities.map { quality ->
                MenuOption(quality.description, selected = quality.qn == play.currentQn) { model.loadPlay(quality.qn) }
              })
            } }
          }
          FullscreenButton(controller)
        }
      }
    },
    above = { active ->
      val notice = when {
        state.error != null -> state.error
        state.playError != null -> state.playError
        room != null && !state.living -> if (room.liveStatus == 2) "主播不在，正在轮播" else "主播还没开播"
        else -> null
      }
      if (notice != null) LiveNotice(notice, active, if (state.error != null) model::load else ({ model.loadPlay(10_000) }).takeIf { state.living })
    },
  ) { layout, activation ->
    LivePageBody(route, layout, model, state, activation, intro, chat)
  }
}

@Composable
private fun BoxScope.LiveNotice(text: String, active: Boolean, onRetry: (() -> Unit)?) {
  Box(Modifier.matchParentSize().appears().background(Color.Black.copy(alpha = .55f)))
  Column(Modifier.align(Alignment.Center).appears(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
    Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
    onRetry?.let { WhitePill("重试") { if (active) it() } }
  }
}

@Composable
private fun BoxScope.LiveDanmaku(controller: PlayerController, state: DanmakuState) {
  if (controller.danmakuOn) StageDanmaku(controller, state, true, { SystemClock.elapsedRealtime() }, { 1f }, Modifier.matchParentSize())
}

/** 直播没有播放进度，用开机时钟当时间轴。 */
fun LiveChatMessage.toDanmaku(): DanmakuItem {
  val at = SystemClock.elapsedRealtime() + 180
  return when (val value = content) {
    is LiveChatContent.Emoji -> DanmakuItem(at, 1, 25, 0xFFFFFF, value.displayName, sourceId = stableId, imageUrl = value.imageUrl, imageLarge = value.isBulge)
    is LiveChatContent.Text -> DanmakuItem(at, 1, 25, 0xFFFFFF, value.text, sourceId = stableId, inlineEmotes = value.emotes.map { DanmakuInlineEmote(it.key, it.value) })
    is LiveChatContent.System -> DanmakuItem(at, 1, 25, 0xFFFFFF, value.text, sourceId = stableId)
  }
}
