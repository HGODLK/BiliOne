package com.biliss.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween

/** 分区按钮，照 MusicOne“我的”里的那一颗：选中是墨色底，位置始终不动，只换颜色。 */
@Composable
fun SegmentButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val ground by animateColorAsState(if (selected) colors.onSurface else colors.surfaceContainer, motionTween(Pace.STEP_IN), label = "segmentGround")
  val ink by animateColorAsState(if (selected) colors.surface else colors.onSurfaceVariant, motionTween(Pace.STEP_IN), label = "segmentInk")
  Box(modifier.pressable(role = Role.Tab, pressedScale = .97f, onClick = onClick).semantics { this.selected = selected }.heightIn(min = SegmentHeight).drawBehind { drawRoundRect(ground, cornerRadius = CornerRadius(CardCorner.toPx())) },
    contentAlignment = Alignment.Center) {
    Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
  }
}

/** 一排分区按钮：放得下就平分一行，放不下就横着滑，选中的那颗自己滑到看得见的地方。 */
@Composable
fun SegmentRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, edge: Dp = 0.dp, widest: Dp = 640.dp) {
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val room = maxWidth - edge * 2
    if (room / labels.size >= SegmentRoom) Row(Modifier.padding(horizontal = edge).widthIn(max = widest).fillMaxWidth(), Arrangement.spacedBy(Gap.S)) {
      labels.forEachIndexed { index, label -> SegmentButton(label, index == selected, Modifier.weight(1f)) { onSelect(index) } }
    } else {
      val list = rememberLazyListState()
      LaunchedEffect(selected) {
        val info = list.layoutInfo
        val own = info.visibleItemsInfo.firstOrNull { it.index == selected } ?: return@LaunchedEffect list.animateScrollToItem(selected.coerceAtLeast(0))
        list.animateScrollBy(own.offset + own.size / 2f - (info.viewportEndOffset + info.viewportStartOffset) / 2f, motionTween(Pace.SWITCH))
      }
      LazyRow(Modifier.fillMaxWidth().shelf(list), list, PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(Gap.S)) {
        itemsIndexed(labels) { index, label -> SegmentButton(label, index == selected, Modifier.widthIn(min = SegmentRoom)) { onSelect(index) } }
      }
    }
  }
}

val SegmentHeight = 46.dp
/** 一颗按钮至少这么宽，再挤就改成横滑。 */
private val SegmentRoom = 72.dp
