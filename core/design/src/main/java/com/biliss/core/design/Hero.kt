package com.biliss.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.motionSmooth
import kotlin.math.roundToInt

/** 番剧各频道的头图：一次只推一部，画面铺满，字压在左下角；窄屏的字占满整行。 */
@Composable
fun HeroCard(cover: String, title: String, highlight: String, note: String, summary: String, wide: Boolean, onClick: () -> Unit,
  modifier: Modifier = Modifier, anchors: CardAnchors = NoAnchors, onLongClick: (() -> Unit)? = null) {
  val colors = rememberCardColors(cover)
  val tone = rememberCoverTextTone(colors)
  val sheet = tone.background(colors.sheet().value)
  val shape = RoundedCornerShape(Corner.Panel)
  Box(modifier.then(tone.bounds).cardPress(onClick, onLongClick).clip(shape).then(anchors.part(CardPart.CARD, corner = Corner.Panel))) {
    Box(Modifier.fillMaxSize().then(anchors.cover).clipToBounds()) { Box(Modifier.coverFit()) { SharpCover(cover, tone::feed) } }
    Box(Modifier.matchParentSize().clip(shape)) {
      Box(Modifier.fillMaxSize().then(anchors.words).drawWithCache {
        val side = Brush.horizontalGradient(*Array(7) { step -> step / 6f * .62f to sheet.copy(alpha = .82f * (1f - motionSmooth(step / 6f))) }, startX = 0f, endX = size.width)
        val foot = coverScrim(sheet, if (wide) .45f else .2f)
        onDrawBehind { if (wide) drawRect(side); drawRect(foot, alpha = if (wide) .8f else 1f) }
      })
      val strong = sheetInk(sheet)
      val soft = strong.copy(alpha = .84f)
      Column(Modifier.align(Alignment.BottomStart).then(tone.words).fillMaxWidth(if (wide) .52f else 1f)
        .padding(horizontal = if (wide) 32.dp else 20.dp, vertical = if (wide) 26.dp else 18.dp), Arrangement.spacedBy(if (wide) 10.dp else 6.dp)) {
        val heading = if (wide) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall
        Text(title, anchors.part(CardPart.TITLE, heading.fontSize), color = strong, style = heading, maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis)
        Row(anchors.words, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          if (highlight.isNotBlank()) Text(highlight, color = strong, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1)
          Text(note, color = soft, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (summary.isNotBlank()) Text(summary, anchors.words, color = soft, style = MaterialTheme.typography.bodyMedium, maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/** 按 16:9 铺满：放不下的部分居中裁掉，画面不变形。 */
private fun Modifier.coverFit(): Modifier = layout { measurable, constraints ->
  val width = constraints.maxWidth
  val height = constraints.maxHeight
  val fitted = maxOf(width, (height * 16f / 9f).roundToInt())
  val placeable = measurable.measure(Constraints.fixed(fitted, (fitted * 9f / 16f).roundToInt()))
  layout(width, height) { placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2) }
}
