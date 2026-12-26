package com.biliss.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * 原地展开和收起。字一直不动，只有下边缘上下走：收起时边缘往上收，把底下的内容一起盖住，新露出的尾几行化开，本来就看得见的不淡；
 * 落稳才换成 [short]（带省略号的几行，可以留空）。中途随时能反向。
 */
@Composable
fun Unfold(open: Boolean, modifier: Modifier = Modifier, short: @Composable () -> Unit = {}, full: @Composable () -> Unit) {
  val shown = remember { Animatable(if (open) 1f else 0f) }
  LaunchedEffect(open) { shown.animateTo(if (open) 1f else 0f, motionTween()) }
  // 收起时本来就看得见的那几行有多高：它们从头到尾不淡。
  val seen = remember { intArrayOf(0) }
  val needed by remember { derivedStateOf { shown.value > 0f } }
  Layout(contents = listOf(
    { Box { short() } },
    { if (open || needed) Box { full() } },
  ), modifier = modifier.graphicsLayer {
    clip = shown.value < 1f
    compositingStrategy = if (shown.value > 0f && shown.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
  }.drawWithContent {
    drawContent()
    val t = shown.value
    if (t <= 0f || t >= 1f) return@drawWithContent
    // 边缘附近的几行化开；快到两头时收窄，和静止时接得上。
    val fade = UnfoldFade.toPx() * (minOf(t, 1f - t) * 8f).coerceAtMost(1f)
    val top = maxOf(size.height - fade, seen[0].toFloat())
    if (size.height - top > 1f) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), top, size.height), Offset(0f, top), Size(size.width, size.height - top), blendMode = BlendMode.DstIn)
  }) { (shorts, fulls), constraints ->
    val loose = constraints.copy(minHeight = 0)
    val small = shorts.first().measure(loose)
    val large = fulls.firstOrNull()?.measure(loose)
    seen[0] = small.height
    val t = shown.value
    val height = if (large == null) small.height else motionLerp(small.height.toFloat(), large.height.toFloat(), t).roundToInt()
    layout(maxOf(small.width, large?.width ?: 0), height.coerceAtLeast(0)) {
      if (large == null || t <= 0f) small.place(0, 0) else large.place(0, 0)
    }
  }
}

/** 平时不在，用到时从上往下展开的一段。 */
@Composable
fun Fold(open: Boolean, content: @Composable () -> Unit) = Unfold(open, full = content)

/** 最多先露 [lines] 行的一段字，[open] 时露全文。 */
@Composable
fun UnfoldText(text: String, open: Boolean, lines: Int, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) =
  Unfold(open, modifier, { Text(text, color = color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis) }) { Text(text, color = color, style = style) }

private val UnfoldFade = 40.dp
