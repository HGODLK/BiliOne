package com.biliss.core.playerui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.GestureReleaseVelocity
import com.biliss.core.motion.awaitOwnedVerticalGesture
import kotlin.math.abs

enum class VerticalAction { ENTER_FULLSCREEN, EXIT_FULLSCREEN, BRIGHTNESS, VOLUME,
  /** 竖着的视频拉大、收回。 */
  STRETCH }

/** 左右各占三分之一。 */
private const val SideShare = 1f / 3f

/** 按下的位置在哪一侧：左边亮度，右边音量，中间为 null；关掉的那侧按中间处理。 */
internal fun sideAction(xFraction: Float, brightness: Boolean, volume: Boolean): VerticalAction? = when {
  xFraction < SideShare && brightness -> VerticalAction.BRIGHTNESS
  xFraction > 1f - SideShare && volume -> VerticalAction.VOLUME
  else -> null
}

/**
 * 起手时一次定下竖向拖动的含义，途中不再改变；全屏和没全屏一样。
 * 中间：没全屏时上推进全屏，下拉返回由整页手势负责；全屏时下拉退出全屏。
 */
internal fun verticalAction(
  fullscreen: Boolean,
  xFraction: Float,
  downward: Boolean,
  brightness: Boolean,
  volume: Boolean,
): VerticalAction? =
  sideAction(xFraction, brightness, volume) ?: when {
    !fullscreen -> VerticalAction.ENTER_FULLSCREEN.takeUnless { downward }
    downward -> VerticalAction.EXIT_FULLSCREEN
    else -> null
  }

interface PlayerGestureTarget {
  fun chooseVertical(xFraction: Float, downward: Boolean): VerticalAction?

  /** 返回 false 表示当前状态不能接管，手势交还给页面。 */
  fun beginVertical(action: VerticalAction): Boolean

  fun moveVertical(action: VerticalAction, deltaPx: Float)

  fun endVertical(action: VerticalAction, velocityPx: Float, distancePx: Float, completed: Boolean)

  fun tap()

  fun doubleTap()

  fun holdSpeed(active: Boolean)

  fun beginSeek(): Boolean

  /** [cancel] 表示手指已经上滑到取消区。 */
  fun moveSeek(deltaFraction: Float, cancel: Boolean)

  fun endSeek(commit: Boolean)

  /** 双指张开为 true，捏合为 false。 */
  fun pinch(open: Boolean)

  /** 双指双击左半区或右半区。 */
  fun twoFingerDoubleTap(right: Boolean)
}

/** 拖进度时往上滑这么远就是取消。 */
internal val SeekCancelLift = 72.dp

/** 捏合判定：跨度变化超过初始跨度的 3.5% 与最小位移中的较大值。 */
internal fun pinchDirection(startSpan: Float, span: Float, minimum: Float): Boolean? {
  val change = span - startSpan
  if (abs(change) < maxOf(startSpan * .035f, minimum)) return null
  return change > 0f
}

/** 第二指落下后本轮手势由这里独占，单指操作随之取消。 */
private suspend fun PointerInputScope.detectTwoFingers(target: () -> PlayerGestureTarget) {
  var lastTapAt = 0L
  var lastRight = false
  awaitEachGesture {
    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var startSpan = 0f
    var startedAt = 0L
    var center = 0f
    var pinched = false
    var time = first.uptimeMillis
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val pressed = event.changes.filter { it.pressed }
      time = event.changes.maxOf { it.uptimeMillis }
      if (pressed.size >= 2) {
        val span = (pressed[0].position - pressed[1].position).getDistance()
        if (startSpan == 0f) {
          startSpan = span.coerceAtLeast(1f)
          startedAt = time
          center = (pressed[0].position.x + pressed[1].position.x) / 2
        } else if (!pinched) {
          pinchDirection(startSpan, span, 14.dp.toPx())?.let {
            pinched = true
            target().pinch(it)
          }
        }
      }
      if (startSpan > 0f) event.changes.forEach { it.consume() }
      if (pressed.isEmpty()) break
    }
    if (startSpan == 0f || pinched || time - startedAt > 280) return@awaitEachGesture
    val right = center > size.width / 2
    if (time - lastTapAt < 420 && right == lastRight) {
      lastTapAt = 0L
      target().twoFingerDoubleTap(right)
    } else {
      lastTapAt = time
      lastRight = right
    }
  }
}

@Composable
fun Modifier.playerGestures(enabled: Boolean, target: PlayerGestureTarget): Modifier {
  val current by rememberUpdatedState(target)
  if (!enabled) return this
  return this
    .pointerInput(Unit) { detectTwoFingers { current } }
    .pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        val release = GestureReleaseVelocity(down.uptimeMillis, density, stablePlayerSettlement = true)
        var action: VerticalAction? = null
        var distance = 0f
        val end =
          awaitOwnedVerticalGesture(
            down, tracker, release,
            begin = { over ->
              action = current.chooseVertical(down.position.x / size.width, over > 0f)
              action?.let(current::beginVertical) == true
            },
            move = {
              distance += it
              action?.let { chosen -> current.moveVertical(chosen, it) }
            },
          )
        val chosen = action
        if (end != null && chosen != null) {
          val velocity =
            release.settlingVelocity(end.timeMillis, tracker.calculateVelocity().y, end.completed)
          current.endVertical(chosen, velocity, distance, end.completed)
        }
      }
    }
    .pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
        if (!current.beginSeek()) return@awaitEachGesture
        var x = start.position.x
        val finished = horizontalDrag(start.id) { change ->
          current.moveSeek((change.position.x - x) / size.width, start.position.y - change.position.y > SeekCancelLift.toPx())
          x = change.position.x
          change.consume()
        }
        current.endSeek(finished)
      }
    }
    .pointerInput(Unit) {
      var holding = false
      detectTapGestures(
        onTap = { current.tap() },
        onDoubleTap = { current.doubleTap() },
        onLongPress = {
          holding = true
          current.holdSpeed(true)
        },
        onPress = {
          tryAwaitRelease()
          if (holding) {
            holding = false
            current.holdSpeed(false)
          }
        },
      )
    }
}
