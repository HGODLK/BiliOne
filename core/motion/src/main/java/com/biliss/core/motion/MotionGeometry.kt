package com.biliss.core.motion

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect

fun motionLerp(start: Float, end: Float, progress: Float): Float =
    start + (end - start) * progress.coerceIn(0f, 1f)

/** 飞行元素的上下圆角，分别插值。 */
@Immutable
data class MotionCorners(val top: Float, val bottom: Float = top) {
    fun outline(rect: Rect): RoundRect {
        val limit = rect.minDimension.coerceAtLeast(0f) / 2f
        val up = CornerRadius(top.coerceIn(0f, limit))
        val down = CornerRadius(bottom.coerceIn(0f, limit))
        return RoundRect(rect, up, up, down, down)
    }
}

/** 圆角跟着进度均匀变。参考 MusicOne FlyingPlaylistArtwork.kt 55 行；改动：上下两边分开，封面底边常常是直角。 */
fun motionCorners(start: MotionCorners, end: MotionCorners, progress: Float): MotionCorners =
    MotionCorners(motionLerp(start.top, end.top, progress), motionLerp(start.bottom, end.bottom, progress))

/** 两头都是正圆的头像，路上每一刻都按当前边长取一半，不会中途变方。 */
fun flightCorners(start: MotionAnchor, end: MotionAnchor, now: Rect, progress: Float): MotionCorners =
    if (start.round && end.round) MotionCorners(now.minDimension / 2f) else motionCorners(start.corners, end.corners, progress)

/** 页面里的字从进度两成多开始显出。参考 MusicOne MotionGeometry.kt 35 行。 */
fun contentReveal(progress: Float): Float = ((progress - .22f) / .78f).coerceIn(0f, 1f)

/** 页面底色在头三分之一里盖上来，遮住来源那颗按钮。参考 MusicOne PlayerMotionHost.kt 231-234 行。 */
fun playerSurfaceReveal(progress: Float): Float = motionSmooth(progress / .32f)

/** 两端速度为零的缓动，用于画静止的渐变；随进度变的透明度直接用进度，不再套它。 */
fun motionSmooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

fun motionRect(start: Rect, end: Rect, progress: Float): Rect = Rect(
    motionLerp(start.left, end.left, progress), motionLerp(start.top, end.top, progress),
    motionLerp(start.right, end.right, progress), motionLerp(start.bottom, end.bottom, progress),
)

/** 部分露出的锚点只要求可见区域落在宿主内，完整范围允许超出屏幕。 */
fun partialAnchorUsable(visible: Rect, host: Rect): Boolean = anchorFits(visible, host)

fun anchorFits(anchor: Rect, host: Rect): Boolean =
    anchor.width > 1f && anchor.height > 1f &&
        anchor.left >= host.left - 1f && anchor.top >= host.top - 1f &&
        anchor.right <= host.right + 1f && anchor.bottom <= host.bottom + 1f
