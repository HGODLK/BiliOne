package com.biliss.core.design

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt

/** 连续或分档滑杆；[steps] 为中间档位数。松手才触发 [onDone]，适合写入设置。 */
@Composable
fun Slider(
  value: Float,
  onChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  range: ClosedFloatingPointRange<Float> = 0f..1f,
  steps: Int = 0,
  label: String = "",
  onDone: () -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val change by rememberUpdatedState(onChange)
  val done by rememberUpdatedState(onDone)
  var held by remember { mutableStateOf(false) }
  val knob by animateFloatAsState(if (held) 11f else 8.5f, motionTween(Pace.TOUCH), label = "knob")
  val span = range.endInclusive - range.start
  Canvas(
    modifier.height(36.dp).semantics { contentDescription = label; stateDescription = value.toString() }
      .pointerInput(range, steps) {
        val edge = 11.dp.toPx()
        fun at(x: Float): Float {
          var fraction = ((x - edge) / (size.width - edge * 2)).coerceIn(0f, 1f)
          if (steps > 0) fraction = (fraction * (steps + 1)).roundToInt() / (steps + 1f)
          return range.start + fraction * span
        }
        awaitEachGesture {
          val down = awaitFirstDown()
          held = true
          // 先等横向意图再占用手势，放在可滚动面板里也能上下滑。
          val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume(); change(at(c.position.x)) }
          if (drag != null) horizontalDrag(drag.id) { it.consume(); change(at(it.position.x)) }
          else if (currentEvent.changes.all { !it.pressed && !it.isConsumed }) change(at(down.position.x))
          held = false
          done()
        }
      }
  ) {
    val edge = 11.dp.toPx()
    val y = size.height / 2
    val x = edge + ((value - range.start) / span).coerceIn(0f, 1f) * (size.width - edge * 2)
    drawLine(colors.onSurface.copy(alpha = .12f), Offset(edge, y), Offset(size.width - edge, y), 5.dp.toPx(), StrokeCap.Round)
    drawLine(colors.onSurface, Offset(edge, y), Offset(x, y), 5.dp.toPx(), StrokeCap.Round)
    drawCircle(Color.Black.copy(alpha = .12f), knob.dp.toPx() + 1.dp.toPx(), Offset(x, y + .5f.dp.toPx()))
    drawCircle(Color.White, knob.dp.toPx(), Offset(x, y))
  }
}

@Composable
fun Switch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
  SwitchTrack(checked, modifier.pressable(enabled, Role.Switch) { onChange(!checked) }.graphicsLayer { alpha = if (enabled) 1f else .4f })
}

@Composable
private fun SwitchTrack(checked: Boolean, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val position by animateFloatAsState(if (checked) 1f else 0f, motionTween(), label = "switch")
  Canvas(modifier.size(52.dp, 32.dp)) {
    val radius = size.height / 2
    drawRoundRect(lerp(colors.surfaceContainerHighest, colors.onSurface, position), cornerRadius = CornerRadius(radius))
    drawCircle(lerp(colors.onSurfaceVariant, colors.surface, position), 12.dp.toPx(), Offset(radius + position * (size.width - radius * 2), radius))
  }
}

/** 设置行：整行可点，右侧放开关或当前值。 */
@Composable
fun SettingRow(
  title: String,
  modifier: Modifier = Modifier,
  description: String? = null,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  onClick: (() -> Unit)? = null,
  trailing: @Composable RowScope.() -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier.fillMaxWidth()
      .then(if (onClick != null) Modifier.pressable(enabled, pressedScale = .985f, onClick = onClick) else Modifier)
      .graphicsLayer { alpha = if (enabled) 1f else .45f }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
  ) {
    icon?.let { Icon(it, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      description?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
    trailing()
  }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
  description: String? = null, icon: ImageVector? = null, enabled: Boolean = true) =
  SettingRow(title, modifier, description, icon, enabled, { onChange(!checked) }) { SwitchTrack(checked) }

/** 标题、当前值和滑杆的组合。拖动时只改本地值，松手才提交。 */
@Composable
fun SliderRow(title: String, value: Float, onCommit: (Float) -> Unit, modifier: Modifier = Modifier,
  range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, format: (Float) -> String = { "${(it * 100).roundToInt()}%" }) {
  var local by remember(value) { mutableStateOf(value) }
  Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
    Row {
      Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
      Text(format(local), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
    Slider(local, { local = it }, Modifier.fillMaxWidth(), range, steps, title) { onCommit(local) }
  }
}

/** 一组互斥或筛选选项，放不下自动换行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<T>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, label: (T) -> String) {
  FlowRow(modifier, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
    options.forEach { Pill(label(it), it == selected) { onSelect(it) } }
  }
}

/** 筛选项：平时只是一行灰字，选中才垫一层很淡的底并加重。 */
@Composable
fun Pill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by animateFloatAsState(if (selected) 1f else 0f, motionTween(Pace.TOUCH), label = "pill")
  Text(text,
    modifier.pressable(role = Role.Tab, onClick = onClick)
      .background(colors.onSurface.copy(alpha = .08f * on), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
    color = if (selected) colors.onSurface else colors.onSurfaceVariant, maxLines = 1,
    style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
}

@Composable
fun InputField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  /** 最左边放一个放大镜，和搜索按钮上的是同一个。 */
  lens: Boolean = false,
  singleLine: Boolean = true,
  imeAction: ImeAction = ImeAction.Done,
  keyboard: KeyboardType = KeyboardType.Unspecified,
  onSubmit: () -> Unit = {},
  plain: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
  Row(
    modifier.then(if (plain) Modifier else Modifier.background(colors.surfaceVariant, RoundedCornerShape(if (singleLine) 24.dp else 18.dp)))
      .heightIn(min = 46.dp).padding(end = 16.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
  ) {
    if (lens) SearchLens()
    Spacer(Modifier.width(if (lens) LensGap else 16.dp))
    BasicTextField(value, onValueChange, Modifier.weight(1f), textStyle = style, singleLine = singleLine,
      cursorBrush = SolidColor(colors.primary), keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = if (singleLine) imeAction else ImeAction.Default),
      keyboardActions = KeyboardActions { onSubmit() }) { field ->
      Box(contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Placeholder(placeholder)
        field()
      }
    }
    if (singleLine && value.isNotEmpty()) {
      Icon(Icons.Rounded.Close, "清空", Modifier.padding(start = 10.dp).pressable { onValueChange("") }.size(18.dp), tint = colors.onSurfaceVariant)
    }
  }
}

/** 设置分组：一张圆角底板，行与行之间自动画细线；没有高度的行不参与分隔。 */
@Composable
fun SectionCard(modifier: Modifier = Modifier, title: String? = null, content: @Composable () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val line = colors.outline.copy(alpha = .45f)
  var lines by remember { mutableStateOf(emptyList<Int>()) }
  Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    title?.let { Text(it, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall) }
    Layout(content, Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(20.dp)).padding(vertical = 4.dp).drawWithContent {
      drawContent()
      val inset = 16.dp.toPx()
      lines.forEach { y -> drawLine(line, Offset(inset, y.toFloat()), Offset(size.width - inset, y.toFloat()), .7.dp.toPx().coerceAtLeast(1f)) }
    }) { measurables, constraints ->
      val rows = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
      layout(constraints.maxWidth, rows.sumOf { it.height }) {
        var y = 0
        val breaks = ArrayList<Int>()
        rows.forEach { row ->
          if (row.height > 0 && y > 0) breaks += y
          row.place(0, y)
          y += row.height
        }
        if (breaks != lines) lines = breaks
      }
    }
  }
}
