package com.biliss.app

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.biliss.core.design.Corner
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.SlidingTabs
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.RootPageNavigation
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

enum class RootPage(val label: String, val icon: ImageVector, val activeIcon: ImageVector) {
  HOME("首页", Icons.Outlined.Home, Icons.Rounded.Home),
  BANGUMI("番剧", Icons.Outlined.Movie, Icons.Rounded.Movie),
  MINE("我的", Icons.Outlined.Person, Icons.Rounded.Person),
}

private val BarHeight = 62.dp
private val BarCorner = Corner.Feature

/** 往下看内容时收起，一往回滑就出来；换页面、回到顶上也出来。 */
@Stable
internal class BarSink(private val down: Float, private val up: Float) {
  var sunk by mutableStateOf(false)
    private set
  private var travel = 0f

  val scroll = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
      val y = consumed.y
      if (y != 0f) {
        if (y < 0f != travel < 0f) travel = 0f
        travel += y
        if (travel < -down) sunk = true else if (travel > up) sunk = false
      }
      // 已经到顶，还在往下拉。
      if (available.y > 0f) rise()
      return Offset.Zero
    }
  }

  fun rise() {
    travel = 0f
    sunk = false
  }
}

@Composable
internal fun rememberBarSink(): BarSink = with(LocalDensity.current) { remember { BarSink(24.dp.toPx(), 10.dp.toPx()) } }

/**
 * 底部切页面的胶囊，画在所有页面之上。打开页面时跟着那一页同一条进度淡掉让位，返回时原路回来；往下看时沉下去半个身位。
 * 选中块平时读根页面的位置，拖胶囊时页面实时跟着走。
 *
 * 参考 MusicOne BottomNavigationCapsule.kt 28-130 行、BottomPlayerBar.kt。
 * 改动：三个页面，行程按页数算；没有上滑打开播放队列。
 */
@Composable
internal fun BottomNavigationCapsule(navigation: RootPageNavigation, backdrop: GlassBackdrop, sunk: Boolean, coverage: () -> Float, onTop: () -> Unit, modifier: Modifier = Modifier) {
  val sink = animateFloatAsState(if (sunk) 1f else 0f, motionTween(Pace.BAR), label = "sink")
  val visible = { (1f - coverage()).coerceIn(0f, 1f) * (1f - sink.value) }
  val here by remember { derivedStateOf { visible() > 0f } }
  val scope = rememberCoroutineScope()
  val pages = RootPage.entries
  var dragPosition by remember { mutableStateOf<Float?>(null) }
  val position = { dragPosition ?: navigation.position }
  val cell = if (LocalConfiguration.current.screenWidthDp < 600) 64.dp else 80.dp
  val travel = with(LocalDensity.current) { cell.toPx() }
  val colors = MaterialTheme.colorScheme
  CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    // 完全让开以后读屏也不该再念到它。
    Box((if (here) modifier else modifier.clearAndSetSemantics { }).layout { measurable, constraints ->
      val child = measurable.measure(constraints)
      layout(child.width, child.height) { if (here) child.place(0, 0) }
    }.graphicsLayer {
      alpha = visible()
      // 参考 MusicOne BottomPlayerBar.kt 222–235 行。页面覆盖与滚动共用一次下沉。
      translationY = size.height * .5f * (1f - visible())
    }) {
      SlidingTabs(pages.size, position, { index -> if (abs(navigation.position - index) < .001f) onTop() else navigation.animateTo(index) },
        Modifier.navigationCapsuleGesture(
          onHorizontalDrag = { amount ->
            val next = ((dragPosition ?: navigation.position) + amount / travel).coerceIn(0f, pages.lastIndex.toFloat())
            dragPosition = next
            navigation.dragTo(next)
          },
          onHorizontalEnd = {
            navigation.animateTo((dragPosition ?: navigation.position).roundToInt())
            scope.launch {
              // 保留拖动终点一帧，等承接动画起步后再撤下，避免闪跳旧位置。
              withFrameNanos { }
              dragPosition = null
            }
          }),
        corner = BarCorner, inset = 5.dp, describe = { pages[it].label }) { index, active ->
        val entry = pages[index]
        val tint = if (active) colors.onSurface else colors.onSurface.copy(alpha = .68f)
        Column(Modifier.size(cell, BarHeight - 10.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
          Icon(if (active) entry.activeIcon else entry.icon, null, Modifier.size(20.dp), tint)
          Text(entry.label, color = tint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
      }
    }
  }
}

/**
 * 同一轮输入只归属一个方向，横着越过阈值才接管，点按照常落到下面的标签上。
 *
 * 参考 MusicOne NavigationCapsuleGesture.kt 27-106 行。改动：去掉上滑打开播放队列那一支。
 */
@Composable
private fun Modifier.navigationCapsuleGesture(onHorizontalDrag: (Float) -> Unit, onHorizontalEnd: () -> Unit): Modifier {
  val horizontal by rememberUpdatedState(onHorizontalDrag)
  val horizontalEnd by rememberUpdatedState(onHorizontalEnd)
  return pointerInput(Unit) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (down.isConsumed) return@awaitEachGesture
      val slop = viewConfiguration.touchSlop
      var dragging = false
      var total = Offset.Zero
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          if (event.changes.count { it.pressed } > 1 || !dragging && change.isConsumed) break
          val delta = change.position - change.previousPosition
          total += delta
          if (dragging) {
            horizontal(delta.x)
            change.consume()
          } else if (abs(total.x) > slop && abs(total.x) >= abs(total.y)) {
            dragging = true
            horizontal(total.x - if (total.x > 0f) slop else -slop)
            change.consume()
          } else if (abs(total.y) > slop) break
          if (!change.pressed) break
        }
      } finally {
        if (dragging) horizontalEnd()
      }
    }
  }
}
