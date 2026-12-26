package com.biliss.core.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/**
 * 下拉退出：手指往下拉就是倒着走页面那条进度，整页原地淡掉；只有主角（封面、头像、画面）单独跟着手指。
 * 松手后主角从眼前的位置飞回来源，或弹回原位。
 *
 * 参考 MusicOne PlaylistPullGesture.kt 18-55 行。改动：把 [pulled] 单独取出来，没有来源的主角也要用。
 */
class PlaylistPullState {
    var displacement by mutableStateOf(Offset.Zero)
    var releaseProgress by mutableFloatStateOf(1f)
    var released by mutableStateOf(false)
    var active by mutableStateOf(false)
    private var rebound = Animatable(0f)

    fun begin() {
        active = true
        released = false
        rebound = Animatable(0f)
    }

    fun returnToOrigin(motion: PageMotion, initialVelocity: Float = 0f) {
        motion.request(true, rebound = true, settle = {
            if (MotionPreferences.reduceMotion) rebound.snapTo(1f)
            else rebound.animateTo(1f, motionSpring(Pull.PART), initialVelocity.coerceIn(0f, 4f))
        })
    }

    /** 主角被手指带到了哪里；松手后就是松手那一刻的位置。 */
    fun pulled(motion: PageMotion, target: Rect): Rect =
        pulledPlaylistArtworkBounds(target, displacement, if (released) releaseProgress else motion.value)

    /** 主角此刻的范围。[source] 是来源的位置，[target] 是它在页面里的位置。 */
    fun artworkBounds(motion: PageMotion, source: Rect, target: Rect): Rect {
        if (!active || !motion.moving) return motionRect(source, target, motion.value)
        val dragged = pulled(motion, target)
        if (!released) return dragged
        return if (motion.wantsOpen) motionRect(dragged, target, rebound.value)
        else motionRect(source, dragged, (motion.value / releaseProgress.coerceAtLeast(.001f)).coerceIn(0f, 1f))
    }
}

internal fun pulledPlaylistArtworkBounds(target: Rect, displacement: Offset, motionProgress: Float): Rect {
    val pullProgress = 1f - motionProgress.coerceIn(0f, 1f)
    val scale = 1f - .28f * pullProgress
    val center = target.center + displacement
    val halfWidth = target.width * scale / 2f
    val halfHeight = target.height * scale / 2f
    return Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight)
}

/**
 * 参考 MusicOne PlaylistPullGesture.kt 60-142 行。
 * 改动：能不能开始由 [canStartAt] 一次给出（我们的页面不都是列表）；保留菜单和普通页各自的行程；其余不变。
 */
fun Modifier.playlistPullGesture(
    motion: PageMotion,
    pull: PlaylistPullState,
    onClose: () -> Unit,
    entityPage: Boolean = false,
    canStartAt: (Offset, IntSize) -> Boolean,
): Modifier = composed {
    val close by rememberUpdatedState(onClose)
    val regionAllowed by rememberUpdatedState(canStartAt)
    val minimumProgress = if (entityPage) 0f else .15f
    pointerInput(motion, pull, entityPage) {
        val activation = maxOf(12 * density, viewConfiguration.touchSlop)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // 在按下瞬间锁定资格；惯性滑到顶部时允许下一次下拉接管。
            if (motion.phase != MotionPhase.SHOWN || !regionAllowed(down.position, size)) return@awaitEachGesture
            val travel = playlistPullTravel(size.height.toFloat(), motion.hostBounds.height, entityPage)
            val velocityTracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var dragging = false
            var rejected = false
            var releasedNormally = false
            var displacement = Offset.Zero
            val release = GestureReleaseVelocity(down.uptimeMillis, density)
            var releaseTime = down.uptimeMillis
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    if (event.changes.count { it.pressed } > 1) { rejected = true; break }
                    val delta = change.position - change.previousPosition
                    releaseTime = change.uptimeMillis
                    release.moved(change.uptimeMillis, delta.y)
                    displacement += delta
                    if (!dragging && !rejected) {
                        if (displacement.y < -activation && -displacement.y > abs(displacement.x) * 1.5f) rejected = true
                        if (abs(displacement.x) > activation * 2f && abs(displacement.x) > abs(displacement.y) * 1.5f) rejected = true
                        if (!rejected && displacement.y > activation && displacement.y >= abs(displacement.x) * .8f) {
                            dragging = motion.beginDrag()
                            if (dragging) pull.begin()
                        }
                    }
                    if (dragging) {
                        change.consume()
                        pull.displacement = Offset(displacement.x, displacement.y - activation)
                        motion.dragTo(playlistPullProgress(pull.displacement.y.coerceAtLeast(0f), travel, minimumProgress))
                    }
                    if (event.changes.none { it.pressed }) releasedNormally = true
                } while (event.changes.any { it.pressed })
            } finally {
                if (dragging) {
                    pull.releaseProgress = motion.value
                    pull.released = true
                    val rawVelocityY = velocityTracker.calculateVelocity().y
                    val completed = releasedNormally && !rejected
                    val velocityY = release.released(releaseTime, rawVelocityY, completed)
                    val releaseVelocity = playlistProgressVelocity(release.settlingVelocity(releaseTime, rawVelocityY, completed), travel)
                    motion.releaseDragWithVelocity(releaseVelocity)
                    if (completed && playlistPullShouldClose(pull.displacement.y / density, velocityY / density, release.effectiveDistancePx / density)) {
                        // 先让导航刷新返回锚点并发起关闭；回调未处理时再补上动画终点。
                        close()
                        if (motion.wantsOpen) motion.request(false)
                    } else pull.returnToOrigin(motion, abs(releaseVelocity))
                }
            }
        }
    }
}

/** 留一点进度给松手后的封面归位。参考 MusicOne PlaylistPullGesture.kt 150-159 行。 */
internal fun playlistPullProgress(distance: Float, travel: Float, minimumProgress: Float = .15f): Float =
    (1f - distance.coerceAtLeast(0f) / travel.coerceAtLeast(1f)).coerceIn(minimumProgress, 1f)

internal fun playlistPullShouldClose(pulledDp: Float, velocityDp: Float, effectiveDistanceDp: Float): Boolean =
    pageGestureTarget(pulledDp / 48f, velocityDp, effectiveDistanceDp, original = false, completed = true,
        threshold = 1f, commitDistanceDp = 60f, flingVelocityDp = 240f)

internal fun playlistProgressVelocity(velocityY: Float, travel: Float): Float =
    (-velocityY / travel.coerceAtLeast(1f)).coerceIn(-1.6f, 1.6f)
