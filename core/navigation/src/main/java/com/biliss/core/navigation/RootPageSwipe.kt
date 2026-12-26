package com.biliss.core.navigation

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.biliss.core.design.LocalShelves
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** 松手后的落点：快速甩动按方向翻页，否则按拖过的位置就近落位。 */
internal fun rootPageSwipeTarget(position: Float, velocityX: Float, threshold: Float, last: Int): Int {
  val clamped = position.coerceIn(0f, last.toFloat())
  return when {
    // 手指向左甩，页面向后翻。
    velocityX <= -threshold -> ceil(clamped).toInt()
    velocityX >= threshold -> floor(clamped).toInt()
    else -> clamped.roundToInt()
  }.coerceIn(0, last)
}

/**
 * 在根页面没有横向操作的地方左右拖动换页：页面跟手，胶囊的选中块读同一位置一起移动。
 * 子组件优先：横向列表先拿到横向拖动时这里自动让出；纵向滚动先越过触摸阈值时同样让出。
 *
 * 参考 MusicOne RootPageSwipe.kt 66-99 行，没有改动。
 */
@Composable
fun Modifier.rootPageSwipe(navigation: RootPageNavigation, enabled: () -> Boolean): Modifier {
  val allowed by rememberUpdatedState(enabled)
  return pointerInput(navigation) {
    val flingThreshold = 600.dp.toPx()
    val last = navigation.lastPage.toFloat()
    awaitEachGesture {
      // 卡片点击会消费按下事件，这里仍要接住，后续是否横拖再看移动是否被子组件消费。
      val down = awaitFirstDown(requireUnconsumed = false)
      if (!allowed()) return@awaitEachGesture
      var overSlop = 0f
      val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
        change.consume()
        overSlop = over
      } ?: return@awaitEachGesture
      if (!allowed()) return@awaitEachGesture
      val width = size.width.toFloat().coerceAtLeast(1f)
      val tracker = VelocityTracker()
      tracker.addPosition(start.uptimeMillis, start.position)
      var position = (navigation.position - overSlop / width).coerceIn(0f, last)
      navigation.dragTo(position)
      val completed = horizontalDrag(start.id) { change ->
        tracker.addPosition(change.uptimeMillis, change.position)
        position = (position - change.positionChange().x / width).coerceIn(0f, last)
        change.consume()
        navigation.dragTo(position)
      }
      val velocity = if (completed) tracker.calculateVelocity().x else 0f
      navigation.animateTo(rootPageSwipeTarget(position, velocity, flingThreshold, navigation.lastPage))
    }
  }
}

/** 供页面内的分页在滑到尽头时把手势交给根页面；[enabled] 与根页面左右滑动同一条件。 */
class RootPageEdgeHandoff(val navigation: RootPageNavigation, val enabled: () -> Boolean)

val LocalRootPageEdgeHandoff = staticCompositionLocalOf<RootPageEdgeHandoff?> { null }

/**
 * 首页、番剧里的标签页已滑到尽头时，继续朝外滑直接带动根页面，与空白处左右滑动同一手感。
 * 在 Initial 阶段抢在分页之前判断方向：只有分页在该方向滚不动、根页面在该方向还有页时才接手并消费。
 *
 * 参考 MusicOne RootPageSwipe.kt 113-181 行。改动：手指底下还有一排没滑到头的货架（[LocalShelves]）时让给它，MusicOne 的货架不套在分页里。
 */
@Composable
fun Modifier.rootPageEdgeSwipe(state: () -> ScrollableState): Modifier {
  val handoff = LocalRootPageEdgeHandoff.current ?: return this
  val shelves = LocalShelves.current
  val scrollable by rememberUpdatedState(state)
  // 跟手比例按窗口宽度算。
  val width by rememberUpdatedState(LocalWindowInfo.current.containerSize.width.toFloat())
  // 分页随根页面一起平移，本地坐标里手指位移会被抵消；拖动阶段一律换算到窗口坐标。
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  fun window(change: PointerInputChange): Offset = coordinates[0]?.takeIf { it.isAttached }?.localToWindow(change.position) ?: change.position
  return onGloballyPositioned { coordinates[0] = it }.pointerInput(handoff) {
    val navigation = handoff.navigation
    val flingThreshold = 600.dp.toPx()
    val last = navigation.lastPage.toFloat()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (!handoff.enabled()) return@awaitEachGesture
      val finger = window(down)
      var dx = 0f
      var dy = 0f
      var start: PointerInputChange? = null
      while (start == null) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (!change.pressed || change.isConsumed) return@awaitEachGesture
        val delta = change.positionChange()
        dx += delta.x
        dy += delta.y
        if (abs(dy) > slop && abs(dy) >= abs(dx)) return@awaitEachGesture
        if (abs(dx) > slop) {
          // 手指左滑：分页要向后滚、根页面向后翻。
          val forward = dx < 0f
          val pane = scrollable()
          val atEdge = if (forward) !pane.canScrollForward else !pane.canScrollBackward
          val rootHasPage = if (forward) navigation.position < last - .001f else navigation.position > .001f
          if (!atEdge || !rootHasPage || !handoff.enabled() || shelves.takes(finger, forward)) return@awaitEachGesture
          change.consume()
          start = change
        }
      }
      val pageWidth = width.coerceAtLeast(1f)
      val overSlop = dx - if (dx > 0f) slop else -slop
      val tracker = VelocityTracker()
      var lastX = window(start).x
      tracker.addPosition(start.uptimeMillis, Offset(lastX, 0f))
      var position = (navigation.position - overSlop / pageWidth).coerceIn(0f, last)
      navigation.dragTo(position)
      var completed = false
      while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
        if (!change.pressed) { completed = true; break }
        val x = window(change).x
        tracker.addPosition(change.uptimeMillis, Offset(x, 0f))
        position = (position - (x - lastX) / pageWidth).coerceIn(0f, last)
        lastX = x
        change.consume()
        navigation.dragTo(position)
      }
      val velocity = if (completed) tracker.calculateVelocity().x else 0f
      navigation.animateTo(rootPageSwipeTarget(position, velocity, flingThreshold, navigation.lastPage))
    }
  }
}
