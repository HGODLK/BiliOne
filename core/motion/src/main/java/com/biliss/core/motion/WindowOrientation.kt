package com.biliss.core.motion

import android.content.pm.ActivityInfo
import android.view.Window
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private const val TABLET_MIN_WIDTH_DP = 600

fun isPhone(smallestWidthDp: Int) = smallestWidthDp < TABLET_MIN_WIDTH_DP

/** 只适配手机竖屏、平板横屏、平板竖屏：手机页面锁竖屏，平板跟随系统。 */
fun pageOrientation(smallestWidthDp: Int): Int =
  if (isPhone(smallestWidthDp)) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
  else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

/** 非全屏时该显示哪些系统栏：平板的时间和电量由应用自己画，状态栏收起来，从边上划一下仍能临时看到。 */
fun Window.showPageBars(smallestWidthDp: Int) {
  val bars = WindowCompat.getInsetsController(this, decorView)
  bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
  bars.show(WindowInsetsCompat.Type.navigationBars())
  if (isPhone(smallestWidthDp)) bars.show(WindowInsetsCompat.Type.statusBars()) else bars.hide(WindowInsetsCompat.Type.statusBars())
}

/** 全屏按视频方向，方形和未知比例沿用页面方向。 */
fun fullscreenOrientation(smallestWidthDp: Int, videoAspect: Float): Int = when {
  videoAspect > 1f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
  videoAspect > 0f && videoAspect < 1f -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
  else -> pageOrientation(smallestWidthDp)
}

/**
 * 手机只有全屏视频会横过来，被它盖住的页面仍按竖屏排。
 * 否则底下的列表会跟着重排，返回时原来的卡片、滚动位置和焦点都对不上。
 */
@Composable
fun Modifier.holdPortrait(covered: Boolean = true): Modifier {
  val phone = isPhone(LocalConfiguration.current.smallestScreenWidthDp)
  return if (!phone) this else layout { measurable, constraints ->
    val turned = covered && constraints.hasBoundedWidth && constraints.hasBoundedHeight && constraints.maxWidth > constraints.maxHeight
    val placeable = measurable.measure(if (turned) Constraints.fixed(constraints.maxHeight, constraints.maxWidth) else constraints)
    if (turned) layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    else layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
}
