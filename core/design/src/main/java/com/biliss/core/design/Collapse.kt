package com.biliss.core.design

import androidx.compose.runtime.saveable.Saver
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import com.biliss.core.motion.motionTween

/** 可折叠页头：先收页头再滚内容，回到顶部才展开；各标签页共用同一个页头位置。 */
@Stable
class CollapseState {
  var offset by mutableFloatStateOf(0f)
    internal set
  internal var range by mutableFloatStateOf(0f)

  /** 0 完全展开，1 完全收起。 */
  val fraction: Float
    get() = if (range <= 0f) 0f else (offset / range).coerceIn(0f, 1f)

  val connection: NestedScrollConnection = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
      if (available.y < 0f) Offset(0f, move(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
      if (available.y > 0f) Offset(0f, move(available.y)) else Offset.Zero
  }

  /** 把收起的页头放下来；返回之前和列表一起回到顶部。 */
  suspend fun expand(millis: Int) {
    if (offset > 0f) Animatable(offset).animateTo(0f, motionTween(millis)) { offset = value }
  }

  private fun move(delta: Float): Float {
    val before = offset
    offset = (offset - delta).coerceIn(0f, range)
    return before - offset
  }
}

@Composable
fun rememberCollapse() = rememberSaveable(saver = Saver({ it.offset }, { CollapseState().apply { offset = it } })) { CollapseState() }

/**
 * 页头浮在上面、内容铺满整页的写法：先收页头再滚内容，内容能一直滚到屏幕最上沿。
 * [header] 是页头总高，[pin] 是收起后仍被占住的高度，列表的顶部留白要等于 [pin]。
 */
fun Modifier.collapseUnder(state: CollapseState, header: Float, pin: Float): Modifier {
  state.range = (header - pin).coerceAtLeast(0f)
  if (state.range > 0f && state.offset > state.range) state.offset = state.range
  return graphicsLayer { translationY = state.range - state.offset }.drawWithContent {
    // 换标签时，别的列表可能停在半截，不能从页头底下露出来。
    clipRect(top = pin * (1f - state.fraction), bottom = size.height) { this@drawWithContent.drawContent() }
  }
}

/** [pinned] 收起后停在 [pinTop] 之下，[content] 占满其余空间。 */
@Composable
fun CollapsingLayout(
  state: CollapseState,
  pinTop: Dp,
  modifier: Modifier = Modifier,
  header: @Composable BoxScope.() -> Unit,
  pinned: @Composable BoxScope.() -> Unit,
  content: @Composable BoxScope.() -> Unit,
) {
  Layout({ Box(content = content); Box(content = header); Box(content = pinned) }, modifier.fillMaxSize().nestedScroll(state.connection)) { (body, head, bar), constraints ->
    val loose = constraints.copy(minHeight = 0)
    val top = head.measure(loose.copy(maxHeight = Constraints.Infinity))
    val strip = bar.measure(loose)
    val stop = pinTop.roundToPx()
    state.range = (top.height - stop).coerceAtLeast(0).toFloat()
    val height = constraints.constrainHeight(constraints.maxHeight)
    val main = body.measure(constraints.copy(minHeight = 0, maxHeight = (height - stop - strip.height).coerceAtLeast(0)))
    layout(constraints.maxWidth, height) {
      // 滚动位移只影响摆放，不触发重新测量。
      val y = -state.offset.coerceAtMost(state.range)
      main.placeWithLayer(0, 0) { translationY = top.height + y + strip.height }
      top.placeWithLayer(0, 0) { translationY = y; alpha = 1f - state.fraction * state.fraction }
      strip.placeWithLayer(0, 0) { translationY = top.height + y }
    }
  }
}
