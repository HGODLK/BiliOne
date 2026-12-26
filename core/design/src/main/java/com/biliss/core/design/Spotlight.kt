package com.biliss.core.design

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard

val FeatureCorner = Corner.Feature

/**
 * 主推大卡：标题、作者、播放量和时长都压在封面上。
 * 封面始终完整显示；[fill] 时卡片比封面高，多出来的部分接上封面自己的颜色；字号和间距在手机上收小。
 */
@Composable
fun FeatureCard(card: FeedCard, onClick: () -> Unit, modifier: Modifier = Modifier, anchors: CardAnchors = NoAnchors, label: String? = null, onLongClick: (() -> Unit)? = null,
  fill: Boolean = false) {
  val colors = rememberCardColors(card.coverUrl)
  val sheet = colors.sheet()
  val tone = rememberCoverTextTone(colors)
  val footColor = if (fill) sheet.value else tone.background(sheet.value)
  val sheetEnd = colors.sheetEnd()
  androidx.compose.runtime.SideEffect { anchors.surface { sheet.value to sheetEnd.value } }
  val phone = fill && LocalConfiguration.current.screenWidthDp < 600
  val radius = if (phone) Corner.Thumb else FeatureCorner
  val shape = RoundedCornerShape(radius)
  val roomy = fill && LocalConfiguration.current.screenWidthDp >= 600
  Box(modifier.then(tone.bounds).cardPress(onClick, onLongClick).clip(shape).drawBehind {
    // 底色只铺在封面下面，铺满的话上面两个圆角会透出一圈黑边。
    val from = size.width * 9f / 16f - 1f
    if (!anchors.lifted() && size.height > from + 1f) drawRect(Brush.horizontalGradient(listOf(sheet.value, sheetEnd.value)), Offset(0f, from), Size(size.width, size.height - from))
  }.then(anchors.part(CardPart.CARD, corner = radius))) {
    // 让取色渐变与封面录入同一个来源层，遮罩文字仍走准备进度。
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).then(anchors.cover)) {
      SharpCover(card.coverUrl, if (fill) colors::feed else tone::feed)
      Box(Modifier.matchParentSize().drawWithCache {
      if (!fill) return@drawWithCache onDrawBehind { drawRect(coverScrim(footColor, .2f)) }
      // 文字在封面下面，封面只有最底下一段化进底色里，两边各接各的颜色。
      val sink = Brush.verticalGradient(.66f to Color.Transparent, 1f to Color.Black)
      onDrawWithContent {
        drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        drawRect(Brush.horizontalGradient(listOf(sheet.value, sheetEnd.value)))
        drawRect(sink, blendMode = BlendMode.DstIn)
        drawContext.canvas.restore()
      }
      })
    }
    Box(Modifier.matchParentSize().clip(shape)) {
    Column(Modifier.align(Alignment.BottomStart).then(tone.words).fillMaxWidth().padding(horizontal = if (phone) Gap.M else if (roomy) 24.dp else 18.dp, vertical = if (phone) Gap.S else if (roomy) 22.dp else 16.dp), Arrangement.spacedBy(if (phone) Gap.XS else if (roomy) 12.dp else 8.dp)) {
      label?.let { Text(it, anchors.words, color = BiliPink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
      val heading = if (phone) MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 21.sp) else if (roomy) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall
      val ink = sheetInk(footColor)
      Text(card.title, anchors.part(CardPart.TITLE, heading.fontSize), color = ink, style = heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Row(horizontalArrangement = Arrangement.spacedBy(if (roomy) 10.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (card.uploaderFace.isNotBlank()) Avatar(card.uploaderFace, if (roomy) AvatarSize.Card else 24.dp, anchors.part(CardPart.FACE))
        val soft = ink.copy(alpha = .84f)
        val style = if (roomy) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          if (card.uploaderName.isNotBlank()) Text(card.uploaderName, Modifier.weight(1f, fill = false).then(anchors.part(CardPart.NAME, style.fontSize)), color = soft, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (card.playCount > 0) Text("${if (card.uploaderName.isNotBlank()) "  ·  " else ""}${formatCount(card.playCount)}播放", color = soft, style = style, maxLines = 1)
        }
        if (card.durationSeconds > 0) Text(formatDuration(card.durationSeconds), color = soft, style = style)
      }
    }
    }
  }
}

/** “作者 · 播放量”，没有播放量就只写作者。 */
fun FeedCard.byline(): String = listOf(uploaderName, if (playCount > 0) "${formatCount(playCount)}播放" else "").filter(String::isNotBlank).joinToString("  ·  ")

/** 底下垫一张与转场同尺寸的图，点开时才能立刻起飞；上面是给大屏准备的高清图。 */
@Composable
fun SharpCover(url: String, onImage: ((Bitmap) -> Unit)? = null, background: Boolean = true) {
  Box(Modifier.fillMaxSize()) {
    CoverImage(url, Modifier.fillMaxSize(), onImage = onImage, background = background)
    CoverImage(url, Modifier.fillMaxSize(), 1280, 720, background = false)
  }
}

/** 越过父列表的左右边距，铺满屏幕宽度。 */
fun Modifier.fullBleed(bleed: Dp): Modifier = layout { measurable, constraints ->
  val extra = bleed.roundToPx()
  val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2))
  layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** 横向一排：左右滑到屏幕边缘，而不是切在页边距上。 */
@Composable
fun ShelfRow(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), gap: Dp = CardGap, content: LazyListScope.() -> Unit) {
  val edge = PageEdge
  LazyRow(modifier.fullBleed(edge).shelf(state), state, PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(gap), content = content)
}
