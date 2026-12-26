package com.biliss.feature.video

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.biliss.core.design.BiliPink
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.cos
import kotlin.math.sin

/** 平时是不透明的柔和灰，做过的是粉色；取消时只褪回灰，不再动一遍。 */
@Composable
internal fun markInk(active: Boolean): Color {
  val scheme = MaterialTheme.colorScheme
  return animateColorAsState(if (active) BiliPink else lerp(scheme.background, scheme.onSurface, if (scheme.background.luminance() < .3f) .52f else .42f), motionTween(Pace.TOUCH), label = "mark").value
}

private val MarkSize = 23.dp

/** 刚做的那一下：走出去再回来，1 是最远处。进页面时本来就做过的不演。 */
@Composable
private fun rememberNudge(active: Boolean, loaded: Boolean): State<Float> {
  val nudge = remember { Animatable(0f) }
  val before = remember { booleanArrayOf(active, loaded) }
  LaunchedEffect(active, loaded) {
    val fresh = active && !before[0] && before[1]
    before[0] = active
    before[1] = loaded
    if (!fresh) return@LaunchedEffect
    nudge.animateTo(1f, motionTween(Pace.TOUCH))
    nudge.animateTo(0f, motionTween())
  }
  return nudge.asState()
}

/** 实心的拇指，袖口单独一块，中间一道细缝。[down] 时上下翻过来：同一个形状，朝下。 */
@Composable
internal fun ThumbMark(active: Boolean, loaded: Boolean, ink: Color, down: Boolean = false) {
  val nudge = rememberNudge(active, loaded)
  Box(Modifier.size(MarkSize).semantics { contentDescription = if (down) "不喜欢" else "点赞" }.graphicsLayer {
    val away = if (down) -1f else 1f
    scaleY = away
    transformOrigin = TransformOrigin(.2f, .5f)
    // 手腕不动，拇指抬一下再落回来。
    rotationZ = -16f * nudge.value * away
    translationY = -3.dp.toPx() * nudge.value * away
  }.markPath(ThumbPath, ink))
}

/** 实心圆角五角星；收藏时轻轻放大再落稳。 */
@Composable
internal fun StarMark(active: Boolean, loaded: Boolean, ink: Color) {
  val nudge = rememberNudge(active, loaded)
  Box(Modifier.size(MarkSize).semantics { contentDescription = "收藏" }.graphicsLayer {
    scaleX = 1f + .22f * nudge.value
    scaleY = scaleX
  }.markPath(StarPath, ink, round = 4.4f))
}

/** 投币：硬币从上面落下来盖住原来那枚，投两枚就叠两枚。 */
@Composable
internal fun CoinMark(coins: Int, ink: Color) {
  val rim = MaterialTheme.colorScheme.background
  val rest = markInk(false)
  Box(Modifier.size(MarkSize).semantics { contentDescription = if (coins > 0) "已投 $coins 枚" else "投币" }) {
    val first = coinDrop(coins >= 1)
    val second = coinDrop(coins >= 2)
    Box(Modifier.matchParentSize().graphicsLayer { alpha = if (first.value >= 1f) 0f else 1f }.coin(rest))
    Coin(first, 0f, rim, covered = { second.value > .8f })
    Coin(second, 1f, rim)
  }
}

@Composable
private fun coinDrop(landed: Boolean): State<Float> = animateFloatAsState(if (landed) 1f else 0f, motionTween(), label = "coin")

@Composable
private fun BoxScope.Coin(drop: State<Float>, stacked: Float, rim: Color, covered: () -> Boolean = { false }) {
  Box(Modifier.matchParentSize().graphicsLayer {
    alpha = (drop.value * 2f).coerceAtMost(1f)
    translationX = 5.dp.toPx() * stacked
    translationY = -22.dp.toPx() * (1f - drop.value) - 4.dp.toPx() * stacked
  }.drawBehind { if (stacked > 0f) drawCircle(rim, size.minDimension * .5f) }.coin(BiliPink, covered))
}

/** 实心圆，中间镂空一个“币”字符号，透出底下的颜色。 */
private fun Modifier.coin(ink: Color, covered: () -> Boolean = { false }): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
  scale(size.minDimension / Grid, Offset.Zero) {
    drawCircle(ink, 11.4f, Offset(12f, 12f))
    // 上面又叠了一枚，字就不刻了，免得从边上露出一角。
    if (covered()) return@scale
    val line = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(CoinPath, Color.Black, style = line, blendMode = BlendMode.Clear)
  }
}

private fun Modifier.markPath(path: Path, ink: Color, round: Float = 0f): Modifier = drawBehind {
  scale(size.minDimension / Grid, Offset.Zero) {
    drawPath(path, ink)
    // 同色描一圈圆角线，尖角就圆了。
    if (round > 0f) drawPath(path, ink, style = Stroke(round, join = StrokeJoin.Round))
  }
}

/** 图形都画在 24 × 24 的格子里。 */
private const val Grid = 24f

private val ThumbPath = Path().apply {
  // 袖口
  moveTo(6f, 8.6f); lineTo(3.3f, 8.6f)
  cubicTo(1.6f, 8.6f, .5f, 9.7f, .5f, 11.3f); cubicTo(.5f, 14.4f, .7f, 17.4f, 1.1f, 20.4f)
  cubicTo(1.3f, 22f, 2.4f, 23f, 4f, 23f); lineTo(6f, 23f); close()
  // 手掌和拇指
  moveTo(7.9f, 8.9f)
  cubicTo(9.7f, 8.1f, 10.9f, 6.3f, 11.1f, 3.7f)
  cubicTo(11.2f, 2f, 12.2f, 1f, 13.6f, 1f)
  cubicTo(15.4f, 1f, 16.6f, 2.5f, 16.6f, 4.4f)
  cubicTo(16.6f, 5.9f, 16.2f, 7.3f, 15.6f, 8.6f)
  lineTo(21.1f, 8.6f)
  cubicTo(22.7f, 8.6f, 23.6f, 9.7f, 23.5f, 11.1f)
  cubicTo(23.2f, 14.7f, 22.2f, 18.1f, 20.7f, 21f)
  cubicTo(20.1f, 22.3f, 19f, 23f, 17.6f, 23f)
  lineTo(7.9f, 23f); close()
}

private val StarPath = Path().apply {
  for (step in 0 until 10) {
    val angle = Math.toRadians(-90.0 + step * 36)
    val far = if (step % 2 == 0) 9.5 else 5.6
    val x = (12 + far * cos(angle)).toFloat()
    val y = (12.9 + far * sin(angle)).toFloat()
    if (step == 0) moveTo(x, y) else lineTo(x, y)
  }
  close()
}

private val CoinPath = Path().apply {
  moveTo(8.2f, 6.8f); lineTo(15.8f, 6.8f)
  moveTo(12f, 6.8f); lineTo(12f, 17.8f)
  moveTo(7.6f, 15.6f); lineTo(7.6f, 14.1f)
  cubicTo(7.6f, 11.5f, 9.5f, 9.9f, 12f, 9.9f)
  cubicTo(14.5f, 9.9f, 16.4f, 11.5f, 16.4f, 14.1f); lineTo(16.4f, 15.6f)
}
