package com.biliss.core.playerui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import com.biliss.core.design.DarkControls
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.motion.MotionCorners
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionCorners
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.motionTween
import com.biliss.core.player.isHighRange

/**
 * 控制器模式的播放画面：从卡片放大铺满屏幕，返回再缩回去。
 * 没有窗口态、没有触摸手势，按键和面板都由控制器那边自己画在 [overlay] 里。
 */
@Composable
fun FullStage(
  controller: PlayerController,
  coverUrl: String,
  host: Size,
  /** 卡片封面此刻的位置；没有就从屏幕中间放大。 */
  from: () -> Rect?,
  corner: Float,
  progress: () -> Float,
  /** 铺满停稳了，才出声、才放弹幕。 */
  settled: Boolean,
  leaving: Boolean,
  /** 面板显示着：字幕让位，玻璃跟着画面更新。 */
  panel: Boolean,
  underlay: @Composable BoxScope.(settled: Boolean) -> Unit,
  overlay: @Composable BoxScope.() -> Unit,
) {
  val engine = controller.engine
  val owned = controller.ownedSnapshot()
  val density = LocalDensity.current.density
  val stream = owned?.playData?.let { it.streams.getOrNull(it.currentStreamIndex) }
  val highRange = isHighRange(stream?.id)
  SideEffect {
    controller.highRange = highRange
    controller.controlsVisible = panel
    controller.screen.forced = true
  }
  controller.host = host
  controller.safeArea = playerSafeArea()
  controller.density = density
  controller.inlineWidthDp = host.width / density
  HighRangeBrightness(highRange && settled && !leaving && owned?.firstFrameRendered == true && !controller.ended, controller::systemBrightness, engine.canvas::headroom)
  KeepScreenOn(controller.settings.keepScreenOn && owned != null && controller.clock.playing)
  LaunchedEffect(controller, panel, owned != null) { if (owned != null) controller.clock.run(if (panel) 250L else 1_000L) { controller.ended = it } }
  ReleaseScrubWhenSettled(controller.clock, controller.seeking)
  val full = Rect(0f, 0f, host.width, host.height)
  val start = { from() ?: Rect(full.center, host.minDimension * .2f) }
  val covered by animateFloatAsState(if (owned?.firstFrameRendered != true || !settled && !leaving) 1f else 0f, motionTween(Pace.TOUCH), label = "cover")
  val surround = LocalAppSettings.current.fullscreenBackgroundBrightness
  PlayerStage(
    engine = engine,
    active = owned != null && (settled || leaving),
    coverUrl = coverUrl,
    // 缩回的路上化成封面，落到卡片时接得上。
    coverVisible = { if (leaving) maxOf(covered, 1f - progress().coerceIn(0f, 1f)) else covered },
    host = host,
    pictureScale = controller::pictureScale,
    rect = { motionRect(start(), full, progress()) },
    corners = { motionCorners(MotionCorners(corner), MotionCorners(controller.safeArea.radius), progress()) },
    onAspect = { controller.aspect = it },
    expected = stream?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width / it.height.toFloat() },
    surround = { surround * progress() },
    sampled = panel,
  ) {
    Box(Modifier.steadyLayout(moving = !settled)) { underlay(settled) }
    // 控制器模式始终是深色。
    if (settled) DarkControls { overlay() }
  }
}
