package com.biliss.core.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.Pace
import com.biliss.core.motion.appears
import com.biliss.core.motion.motionTween

/** 全应用统一的按压反馈：轻微缩小再回位，不用水波纹。 */
fun Modifier.pressable(
  enabled: Boolean = true,
  role: Role? = Role.Button,
  pressedScale: Float = .94f,
  onLongClick: (() -> Unit)? = null,
  onClick: () -> Unit,
): Modifier = composed {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale = animateFloatAsState(if (pressed) pressedScale else 1f, motionTween(Pace.TOUCH), label = "press")
  graphicsLayer {
    scaleX = scale.value
    scaleY = scale.value
  }.combinedClickable(interaction, null, enabled, role = role, onLongClick = onLongClick, onClick = onClick)
}

/** 主操作：墨色实心胶囊。 */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
  val colors = MaterialTheme.colorScheme
  PillLayout(text, icon, colors.surface, modifier.pressable(enabled, onClick = onClick)
    .graphicsLayer { alpha = if (enabled) 1f else .4f }.background(colors.onSurface, CircleShape))
}

/** 次要操作：很淡的胶囊；[selected] 时加深并加粗，不换颜色。 */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null,
  selected: Boolean = false, enabled: Boolean = true) {
  val colors = MaterialTheme.colorScheme
  PillLayout(text, icon, colors.onSurface,
    modifier.pressable(enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else .4f }
      .background(colors.onSurface.copy(alpha = if (selected) .14f else .06f), CircleShape))
}

@Composable
private fun PillLayout(text: String, icon: ImageVector?, color: Color, modifier: Modifier) {
  Row(modifier.height(48.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
    icon?.let { Icon(it, null, Modifier.size(22.dp), tint = color) }
    Text(text, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
  }
}

/** 主按钮旁边的圆形操作。 */
@Composable
fun RoundAction(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
  Box(modifier.pressable(onClick = onClick).size(48.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .06f), CircleShape), contentAlignment = Alignment.Center) {
    SwapIcon(icon, description, Modifier.size(22.dp), tint)
  }
}

/** 列表里的小胶囊：关注、参与之类。[strong] 是还没做、希望被点的状态。 */
@Composable
fun ActionPill(text: String, strong: Boolean, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  Text(text, modifier.background(if (strong) colors.onSurface else colors.onSurface.copy(alpha = .06f), CircleShape).padding(horizontal = 18.dp, vertical = 8.dp),
    color = if (strong) colors.surface else colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
fun GlassIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, onLongClick: (() -> Unit)? = null) {
  Box(modifier.pressable(onLongClick = onLongClick, onClick = onClick).size(size).glass(CircleShape, GlassTone.CONTROL), contentAlignment = Alignment.Center) {
    Icon(icon, description, Modifier.size(size * .48f), tint = MaterialTheme.colorScheme.onSurface)
  }
}

/** 细圆弧加载指示。 */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 28.dp, color: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f)) {
  val turn = rememberInfiniteTransition(label = "spinner")
    .animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn")
  Canvas(modifier.size(size).graphicsLayer { rotationZ = turn.value }.semantics { contentDescription = "正在加载" }) {
    drawArc(color, 0f, 270f, false, style = Stroke(this.size.minDimension * .09f, cap = StrokeCap.Round))
  }
}

@Composable
fun LoadingPane(modifier: Modifier = Modifier) {
  Box(modifier.fillMaxSize().appears(260), contentAlignment = Alignment.Center) { Spinner() }
}

@Composable
fun MessagePane(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
  Column(
    modifier.fillMaxSize().appears().padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    if (onRetry != null) SoftButton("重试", onRetry)
  }
}
