package com.biliss.core.playerui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.biliss.core.design.rememberScreenCorner
import kotlin.math.sqrt

/** 舞台坐标里的屏幕边界，单位为像素。画面保持居中，所以按两侧较深的缺口计算。 */
internal data class PlayerSafeArea(
  val left: Float, val top: Float, val right: Float, val bottom: Float, val radius: Float,
) {
  val horizontal = maxOf(left, right)
  val vertical = maxOf(top, bottom)

  /** 从屏幕角向内沿对角线走到圆弧所需的单边距离。 */
  val cornerInset = radius * (1f - 1f / sqrt(2f))

  // 老 BiliOne PlayerViewHost.kt 160 行。真横屏接管前，先把安全边转到舞台方向。
  fun rotated(turn: Int): PlayerSafeArea = when (turn) {
    1 -> PlayerSafeArea(top, right, bottom, left, radius)
    -1 -> PlayerSafeArea(bottom, left, top, right, radius)
    else -> this
  }

  fun pictureScale(screen: Size, aspect: Float): Float {
    if (screen.minDimension <= 0f || aspect <= 0f) return 1f
    val picture = fitSize(screen, aspect)
    val w = picture.width / 2f
    val h = picture.height / 2f
    val halfWidth = screen.width / 2f
    val halfHeight = screen.height / 2f
    val scale = minOf(1f, (halfWidth - horizontal) / w, (halfHeight - vertical) / h).coerceAtLeast(0f)
    // 在已经留有黑边的情况下，只检查画面四角是否还落在屏幕圆弧外面。
    val x = halfWidth - radius
    val y = halfHeight - radius
    val dx = w * scale - x
    val dy = h * scale - y
    if (radius <= 0f || dx <= 0f || dy <= 0f || dx * dx + dy * dy <= radius * radius) return scale
    // 画面对角线与屏幕圆弧的交点，取靠外的根。
    val a = w * w + h * h
    val b = w * x + h * y
    val c = x * x + y * y - radius * radius
    return ((b + sqrt((b * b - a * c).coerceAtLeast(0f))) / a).coerceIn(0f, scale)
  }
}

@Composable
internal fun playerSafeArea(): PlayerSafeArea {
  val density = LocalDensity.current
  val cutout = WindowInsets.displayCutout
  val direction = LocalLayoutDirection.current
  val left = cutout.getLeft(density, direction).toFloat()
  val top = cutout.getTop(density).toFloat()
  val right = cutout.getRight(density, direction).toFloat()
  val bottom = cutout.getBottom(density).toFloat()
  val radius = rememberScreenCorner()
  return PlayerSafeArea(left, top, right, bottom, radius)
}
