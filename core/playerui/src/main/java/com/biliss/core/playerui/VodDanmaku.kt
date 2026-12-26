package com.biliss.core.playerui

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.BiliDanmakuApi
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.DanmakuMaskParser
import com.biliss.core.danmaku.DanmakuLayer
import com.biliss.core.danmaku.DanmakuState
import com.biliss.core.danmaku.DanmakuWindow
import com.biliss.core.danmaku.danmakuSegmentAt
import com.biliss.core.danmaku.rememberDanmakuState
import com.biliss.core.danmaku.videoDanmakuStyle
import com.biliss.core.design.ColorDot
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.SliderRow
import com.biliss.core.design.SwitchRow
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.player.Offline
import com.biliss.core.player.PlaybackIdentity
import com.biliss.core.settings.SettingsStore
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 点播弹幕会话：换集时重建分段窗口，画面状态沿用。 */
@Stable
class VodDanmaku internal constructor(internal val state: DanmakuState) {
  internal var window by mutableStateOf<DanmakuWindow?>(null)
  var identity by mutableStateOf<PlaybackIdentity?>(null)
    internal set
}

/** [provided] 非空时使用离线弹幕，不再联网。 */
@Composable
fun rememberVodDanmaku(controller: PlayerController, provided: List<DanmakuItem>? = null): VodDanmaku {
  val state = rememberDanmakuState()
  val session = remember { VodDanmaku(state) }
  val snapshot = controller.ownedSnapshot()
  val settings = LocalAppSettings.current
  val identity = snapshot?.identity
  val duration = snapshot?.playData?.durationMs ?: 0L
  LaunchedEffect(settings) { state.updateStyle(settings.videoDanmakuStyle()) }
  LaunchedEffect(identity, provided) {
    if (identity == null || identity == session.identity && provided == null) return@LaunchedEffect
    // 上一集的先淡完再清。
    if (session.identity != null) delay(Pace.TOUCH.toLong())
    state.clear()
    session.identity = identity
    // 缓存过弹幕就用本地的，断网也能看。
    val saved = if (provided == null && snapshot?.offline == true) Offline.source?.danmaku(identity) else null
    session.window = when {
      provided != null -> null
      saved != null -> DanmakuWindow(identity.cid, duration) { _, segment -> saved.filter { danmakuSegmentAt(it.timeMs, duration) == segment } }
      else -> DanmakuWindow(identity.cid, duration)
    }
    if (provided != null) state.setTimeline(provided)
  }
  val window = session.window
  val running = snapshot != null && controller.danmakuOn
  LaunchedEffect(window, running, settings.danmakuBlockLevel) {
    if (window == null || !running) return@LaunchedEffect
    launch { window.items.collect(state::setTimeline) }
    window.run(settings.danmakuBlockLevel) { controller.engine.player.currentPosition }
  }
  LaunchedEffect(session.identity, running && settings.danmakuSmartBlocking && provided == null) {
    val current = session.identity
    if (current == null || !running || !settings.danmakuSmartBlocking || provided != null || state.mask != null) return@LaunchedEffect
    // 多数视频没有蒙版，取不到时照常显示弹幕。
    state.mask = try {
      withContext(Dispatchers.IO) {
        BiliDanmakuApi.getDanmakuMaskResource(current.aid, current.cid, current.bvid)?.let(DanmakuMaskParser::parse)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
  }
  return session
}

@Composable
fun BoxScope.VodDanmakuLayer(controller: PlayerController, session: VodDanmaku, settled: Boolean) {
  val shown = settled && controller.danmakuOn && !controller.ended && controller.ownedSnapshot()?.identity == session.identity
  // 关掉、播完、换集、返回都是淡掉，不会一下子没了。
  val alpha = animateFloatAsState(if (shown) 1f else 0f, motionTween(Pace.TOUCH), label = "danmaku")
  val present by remember { derivedStateOf { alpha.value > 0f } }
  if (!shown && !present) return
  val player = controller.engine.player
  StageDanmaku(controller, session.state, controller.clock.playing, { player.currentPosition }, { player.playbackParameters.speed }, Modifier.matchParentSize().graphicsLayer { this.alpha = alpha.value })
}

/** 舞台上的弹幕：进出全屏时照最终的尺寸排好，跟着进度交叉渐变过去。 */
@Composable
fun StageDanmaku(controller: PlayerController, state: DanmakuState, playing: Boolean, position: () -> Long, speed: () -> Float, modifier: Modifier) {
  val full = controller.screen.expanded
  // 老 BiliOne DanmakuOverlayView.kt 685、1312–1319 行。画布与舞台像素一致，
  // 复用控件转向后的刘海边距，进出全屏只跟随舞台已有的进度。
  val safeTop = controller.safeArea.rotated(controller.screen.turn).top
  DanmakuLayer(state, playing, position, speed, modifier,
    fixedTopInset = { if (controller.screen.forced) safeTop else safeTop * controller.fullscreen.value.coerceIn(0f, 1f) },
    videoArea = { room -> fitArea(Rect(Offset.Zero, room), controller.aspect, controller.pictureScale()) },
    moving = controller.changing || controller.stretch.moving, target = { controller.restSize(full) },
    progress = { if (controller.changing) controller.fullscreen.value.let { if (full) it else 1f - it } else controller.stretch.arrived })
}

@Composable
fun DanmakuSettingsPanel() {
  val store = SettingsStore.get(LocalContext.current)
  val settings by store.state.collectAsStateWithLifecycle()
  Text("弹幕设置", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  DanmakuSettingRows(settings, store::update)
}

/** 播放页面板和设置页共用同一组选项。 */
@Composable
fun DanmakuSettingRows(settings: com.biliss.core.settings.AppSettings,
  update: ((com.biliss.core.settings.AppSettings) -> com.biliss.core.settings.AppSettings) -> Unit) {
  SwitchRow("智能防挡", settings.danmakuSmartBlocking, { on -> update { it.copy(danmakuSmartBlocking = on) } },
    description = "弹幕绕开画面中的人物")
  SliderRow("显示区域", settings.danmakuDisplayArea, { v -> update { it.copy(danmakuDisplayArea = v) } }, range = .1f..1f, steps = 8)
  SliderRow("屏蔽等级", settings.danmakuBlockLevel.toFloat(), { v -> update { it.copy(danmakuBlockLevel = v.roundToInt()) } },
    range = 1f..5f, steps = 3) { "${it.roundToInt()} 级" }
  SliderRow("密度", settings.danmakuDensity.toFloat(), { v -> update { it.copy(danmakuDensity = v.roundToInt()) } },
    range = 1f..5f, steps = 3) { "${it.roundToInt()} 级" }
  SliderRow("不透明度", settings.danmakuOpacity, { v -> update { it.copy(danmakuOpacity = v) } }, range = .1f..1f)
  SliderRow("字号", settings.danmakuFontScale, { v -> update { it.copy(danmakuFontScale = v) } }, range = .5f..2f)
  SliderRow("速度", settings.danmakuSpeed, { v -> update { it.copy(danmakuSpeed = v) } }, range = .5f..2f) { "%.1f 倍".format(it) }
}

val DanmakuColors = listOf(0xFFFFFF, 0xFE0302, 0xFF7204, 0xFFAA02, 0xFFD302, 0xFFFF00, 0xA0EE00, 0x00CD00, 0x019899,
  0x4266BE, 0x89D5FF, 0xCC0273, 0x222222, 0x9B9B9B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorGrid(selected: Int?, vip: Boolean, gradient: Boolean, onColor: (Int) -> Unit, onGradient: () -> Unit) {
  FlowRow(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
    DanmakuColors.forEach { color ->
      ColorDot(SolidColor(Color(color or 0xFF000000.toInt())), color == selected,
        "颜色 %06X".format(color)) { onColor(color) }
    }
    if (vip) ColorDot(Brush.linearGradient(listOf(Color(0xFFFF6699), Color(0xFFFFB65C), Color(0xFF7AC8FF))), gradient, "大会员渐变色", onGradient)
  }
}
