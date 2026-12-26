package com.biliss.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.PixelPrecision
import com.biliss.core.motion.motionSpring
import kotlinx.coroutines.launch

/** 下拉刷新：内容带阻尼跟手，玻璃圆环随距离画满，过线松手触发。只有手指真的拉过才露面，别的原因在加载时不掉下来。 */
@Composable
fun PullRefresh(
  refreshing: Boolean,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
  topInset: Dp = 0.dp,
  onRefreshed: () -> Unit,
  content: @Composable BoxScope.() -> Unit,
) {
  val threshold = with(LocalDensity.current) { 68.dp.toPx() }
  val offset = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val busy by rememberUpdatedState(refreshing)
  val refresh by rememberUpdatedState(onRefresh)
  // 只响应本次手动刷新，后台更新和返回页面不改滚动位置。
  val manual = remember { androidx.compose.runtime.mutableStateOf(false) }
  val finished by rememberUpdatedState(onRefreshed)
  fun finishRefresh() {
    if (!manual.value) return
    manual.value = false
    finished()
  }
  LaunchedEffect(refreshing) { if (!refreshing) finishRefresh() }
  LaunchedEffect(refreshing) { if (!refreshing && offset.value > 0f) offset.animateTo(0f, motionSpring(visibilityThreshold = PixelPrecision)) }
  val connection = remember(threshold) {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (busy || offset.value <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val used = maxOf(available.y, -offset.value / DAMPING)
        scope.launch { offset.snapTo((offset.value + used * DAMPING).coerceAtLeast(0f)) }
        return Offset(0f, used)
      }

      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (busy || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        scope.launch { offset.snapTo((offset.value + available.y * DAMPING).coerceAtMost(threshold * 1.8f)) }
        return Offset(0f, available.y)
      }

      override suspend fun onPreFling(available: Velocity): Velocity {
        if (busy || offset.value <= 0f) return Velocity.Zero
        val pulled = offset.value >= threshold
        if (pulled) {
          manual.value = true
          refresh()
        }
        offset.animateTo(if (pulled) threshold else 0f, motionSpring(visibilityThreshold = PixelPrecision))
        // 刷新在弹回之前就结束了，或者根本没开始，也要收回去。
        if (pulled && !busy) {
          finishRefresh()
          offset.animateTo(0f, motionSpring(visibilityThreshold = PixelPrecision))
        }
        return available
      }
    }
  }
  Box(modifier.nestedScroll(connection)) {
    Box(Modifier.graphicsLayer { translationY = offset.value }, content = content)
    val visible = offset.value > 1f
    if (visible) {
      Box(
        Modifier.align(Alignment.TopCenter).offset(y = topInset).graphicsLayer {
          val p = (offset.value / threshold).coerceIn(0f, 1f)
          alpha = p
          scaleX = .6f + .4f * p
          scaleY = scaleX
          translationY = offset.value * .5f - 20.dp.toPx()
        }.size(40.dp).glass(CircleShape, GlassTone.PANEL),
        contentAlignment = Alignment.Center,
      ) {
        if (refreshing) Spinner(size = 20.dp)
        else {
          val color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f)
          Canvas(Modifier.size(20.dp)) {
            val sweep = 330f * (offset.value / threshold).coerceIn(0f, 1f)
            drawArc(color, -90f, sweep, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
          }
        }
      }
    }
  }
}

private const val DAMPING = .45f
