package com.biliss.core.design

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.biliss.core.settings.SubtitleHorizontalPosition
import com.biliss.core.settings.SubtitleStyle

private val SubtitleColors = listOf(0xFFFFFF to "白色", 0xFFE14D to "黄色", 0xFF8FB1 to "粉色", 0x7FD8FF to "蓝色", 0x8CE99A to "绿色", 0xFFB36B to "橙色")

/** 字幕样式，播放器菜单和设置页共用；改了立刻反映到画面上。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleStyleRows(style: SubtitleStyle, change: (SubtitleStyle.() -> SubtitleStyle) -> Unit) {
  SliderRow("字号", style.fontScale, { change { copy(fontScale = it) } }, range = .5f..1.8f)
  SliderRow("文字不透明度", style.textOpacity, { change { copy(textOpacity = it) } }, range = .1f..1f)
  SliderRow("底色不透明度", style.backgroundOpacity, { change { copy(backgroundOpacity = it) } })
  Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
    Text("颜色", style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      SubtitleColors.forEach { (color, name) ->
        ColorDot(SolidColor(Color(color or 0xFF000000.toInt())), color == style.textColor, name) { change { copy(textColor = color) } }
      }
    }
    Text("位置", style = MaterialTheme.typography.bodyLarge)
    Choices(SubtitleHorizontalPosition.entries, style.horizontalPosition, { change { copy(horizontalPosition = it) } }) { it.label }
  }
}

/** 一颗可选的颜色。 */
@Composable
fun ColorDot(brush: Brush, active: Boolean, label: String, onClick: () -> Unit) {
  val ring = MaterialTheme.colorScheme.onSurface
  Box(Modifier.pressable(onClick = onClick).size(34.dp).semantics { contentDescription = label }
    .border(2.dp, if (active) ring else Color.Transparent, CircleShape).padding(4.dp)
    .background(brush, CircleShape).border(1.dp, ring.copy(alpha = .15f), CircleShape))
}
