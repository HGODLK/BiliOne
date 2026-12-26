package com.biliss.core.design

import com.biliss.core.motion.Pace
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * 标签下的横向分页。左右滑按顺序一页一页翻；点标签跳得远时，临时把目标页排到眼前这页的旁边，
 * 只从那一侧滑进来一次，中间的页不闪过；滑完再把顺序排回去，屏幕上看不出来。
 */
@Stable
class PanesState internal constructor(internal val pager: PagerState, private val count: () -> Int) {
  /** 第几格现在放的是第几页；空表示原样。 */
  private var order by mutableStateOf(emptyList<Int>())

  internal fun pageAt(slot: Int): Int = order.getOrElse(slot) { slot }

  val current: Int
    get() = pageAt(pager.currentPage)

  /** 正往哪一页走。 */
  val target: Int
    get() = pageAt(pager.targetPage)

  /** 给外面判断是不是滑到头了。 */
  val scroll: ScrollableState
    get() = pager

  /** 手指按着没有。 */
  val touches: InteractionSource
    get() = pager.interactionSource

  /** 停住的那一页。 */
  val settled: Int
    get() = pageAt(pager.settledPage)

  val moving: Boolean
    get() = pager.isScrollInProgress

  /** 选中的位置，跳着翻页时也是从原来的标签直接走到目标标签。 */
  val position: () -> Float = {
    val at = pager.currentPage + pager.currentPageOffsetFraction
    val slot = at.toInt()
    motionLerp(pageAt(slot).toFloat(), pageAt((slot + 1).coerceAtMost((count() - 1).coerceAtLeast(slot))).toFloat(), at - slot)
  }

  // 参考 MusicOne ListeningTabs.kt 34–39 行。跨页时只在实际相邻的两个槽之间插值。
  fun weightOf(page: Int): Float {
    val at = pager.currentPage + pager.currentPageOffsetFraction
    val slot = if (order.isEmpty()) page else order.indexOf(page)
    return (1f - abs(at - slot)).coerceIn(0f, 1f)
  }

  suspend fun jumpTo(page: Int) {
    order = emptyList()
    pager.scrollToPage(page)
  }

  suspend fun slideTo(page: Int, duration: Int = Pace.PART) {
    if (page !in 0 until count()) return
    val at = pager.currentPage + pager.currentPageOffsetFraction
    val slot = (0 until count()).first { pageAt(it) == page }
    if (abs(slot - at) > 1f) {
      order = paneOrder((0 until count()).map(::pageAt), at, page)
      // 等分页器按新顺序量一次，眼前这页原地不动。
      withFrameNanos { }
      withFrameNanos { }
    }
    pager.animateScrollToPage((0 until count()).first { pageAt(it) == page }, animationSpec = motionTween(duration))
  }

  internal suspend fun restore() = snapshotFlow { pager.isScrollInProgress to order }.collect { (moving, now) -> if (!moving && now.isNotEmpty() && pager.currentPageOffsetFraction == 0f && settled()) order = emptyList() }

  private suspend fun settled(): Boolean {
    repeat(3) { withFrameNanos { } }
    return !pager.isScrollInProgress
  }
}

/** 眼前露着的一两页不动，[target] 紧挨着排到它该来的那一侧，其余的按原来的先后分在两头。 */
internal fun paneOrder(now: List<Int>, at: Float, target: Int): List<Int> {
  val first = at.toInt().coerceIn(now.indices)
  val seen = if (at - first > 0f && first < now.lastIndex) listOf(now[first], now[first + 1]) else listOf(now[first])
  val forward = target > seen.last()
  val rest = now.filter { it !in seen && it != target }.sorted()
  val middle = if (forward) seen + target else listOf(target) + seen
  return rest.filter { if (forward) it < target else it < target } + middle + rest.filter { it > target }
}

@Composable
fun rememberPanes(initial: Int = 0, count: () -> Int): PanesState {
  val total by rememberUpdatedState(count)
  val pager = rememberPagerState(initial) { total() }
  val state = remember(pager) { PanesState(pager) { total() } }
  LaunchedEffect(state) { state.restore() }
  return state
}

/** 触摸可以滑动换页。 */
@Composable
fun Panes(state: PanesState, modifier: Modifier = Modifier, key: (Int) -> Any = { it }, userScrollEnabled: Boolean = true,
  beyondViewportPageCount: Int = 0,
  content: @Composable (Int) -> Unit) =
  HorizontalPager(state.pager, modifier, key = { key(state.pageAt(it)) }, userScrollEnabled = userScrollEnabled, beyondViewportPageCount = beyondViewportPageCount) { slot ->
    Box(Modifier.fillMaxSize()) { content(state.pageAt(slot)) }
  }

/** 分页里那些自己能横着滑的货架。滑到头的分页要把手势交给根页面之前，先问手指底下有没有还能滑的一排。 */
@Stable
class Shelves {
  internal val rows = HashMap<ScrollableState, LayoutCoordinates>()

  fun takes(finger: Offset, forward: Boolean): Boolean = rows.any { (state, place) ->
    place.isAttached && (if (forward) state.canScrollForward else state.canScrollBackward) && place.boundsInWindow().contains(finger)
  }
}

val LocalShelves = staticCompositionLocalOf { Shelves() }

/** 挂在横向滑动的一排上，和它自己的滚动状态一起登记。 */
fun Modifier.shelf(state: ScrollableState): Modifier = composed {
  val shelves = LocalShelves.current
  DisposableEffect(shelves, state) { onDispose { shelves.rows.remove(state) } }
  onGloballyPositioned { shelves.rows[state] = it }
}
