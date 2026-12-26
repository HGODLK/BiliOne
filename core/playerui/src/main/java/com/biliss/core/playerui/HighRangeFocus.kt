package com.biliss.core.playerui

import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import com.biliss.core.motion.Pace
import com.biliss.core.motion.findActivity
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.launch

/**
 * HDR、杜比视界播放期间把窗口亮度慢慢提到最高，结束、离开或播完再慢慢还原。
 * 亮度手势在此期间停用，由 [PlayerController.highRange] 控制。
 */
@Composable
internal fun HighRangeBrightness(active: Boolean, system: () -> Float, headroom: (Float) -> Unit) {
  val window = LocalView.current.context.findActivity()?.window ?: return
  var before by remember { mutableStateOf<Float?>(null) }
  LaunchedEffect(window, active) {
    val now = window.attributes.screenBrightness
    val target = if (active) 1f else before ?: return@LaunchedEffect
    if (before == null) before = now
    val level = Animatable(resolved(now, system()))
    launch {
      Animatable(if (active) 1f else FullHeadroom).animateTo(if (active) FullHeadroom else 1f, motionTween(if (active) Pace.LIGHT else Pace.TOUCH)) { headroom(value) }
      if (active) headroom(0f)
    }
    level.animateTo(resolved(target, system()), motionTween(if (active) Pace.LIGHT else Pace.TOUCH)) { window.brightness(value) }
    if (!active) {
      window.brightness(target)
      before = null
    }
  }
  // 页面直接消失时来不及渐变，立刻还给系统。
  DisposableEffect(window) { onDispose { before?.let(window::brightness) } }
}

/** 画面本身的亮度：刚出来时和普通内容一样，再慢慢放开；离开时先收回来。 */
private const val FullHeadroom = 4f

/** 窗口没有指定亮度时用系统亮度作为起点。 */
internal fun resolved(window: Float, system: Float): Float = (if (window >= 0f) window else system).coerceIn(.01f, 1f)

private fun Window.brightness(value: Float) {
  attributes = attributes.apply {
    screenBrightness = if (value < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else value
  }
}
