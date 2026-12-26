package com.biliss.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biliss.core.bili.FeedCard

val RowCoverCorner = Corner.Thumb
private val RowCoverWidth = 128.dp
/** 横条卡片：视频、用户、消息。 */
val RowShape = RoundedCornerShape(Corner.Card)

/** 列表行：和视频卡是同一种渐变底，封面嵌在左边。 */
@Composable
fun MediaRow(
  cover: String,
  title: String,
  note: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  corner: String = "",
  anchors: CardAnchors = NoAnchors,
  onLongClick: (() -> Unit)? = null,
  progress: Float? = null,
  lead: (@Composable () -> Unit)? = null,
  detail: @Composable () -> Unit = { if (note.isNotBlank()) CardNote(note) },
  trailing: @Composable RowScope.() -> Unit = {},
) {
  val colors = rememberCardColors(cover)
  Row(modifier.fillMaxWidth().padding(vertical = 5.dp).cardPress(onClick, onLongClick).cardSurface(colors, RowShape, anchors).then(anchors.part(CardPart.CARD, corner = Corner.Card)).padding(7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    if (lead != null) Box(anchors.words) { lead() }
    Box(Modifier.width(RowCoverWidth).aspectRatio(16f / 9f)) {
      Box(Modifier.matchParentSize().then(anchors.cover).clip(RoundedCornerShape(RowCoverCorner))) {
        CoverImage(cover, Modifier.matchParentSize(), onImage = colors::feed)
        if (hasCoverNote(corner, progress)) CoverGradient()
      }
      CoverNote(corner, progress, RoundedCornerShape(RowCoverCorner), anchors.words, gradient = false)
    }
    Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
        Text(title, anchors.part(CardPart.TITLE, MaterialTheme.typography.titleSmall.fontSize), color = colors.cardInk(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        CompositionLocalProvider(LocalContentColor provides colors.cardInk()) { detail() }
      }
      trailing()
    }
  }
}

@Composable
fun VideoRow(card: FeedCard, onClick: () -> Unit, modifier: Modifier = Modifier, anchors: CardAnchors = NoAnchors, subtitle: String? = null, onLongClick: (() -> Unit)? = null,
  trailing: @Composable RowScope.() -> Unit = {}) =
  MediaRow(card.coverUrl, card.title, "", onClick, modifier, if (card.durationSeconds > 0) formatDuration(card.durationSeconds) else "", anchors, onLongClick,
    detail = { if (subtitle != null) CardNote(subtitle) else VideoDetail(card, anchors) }, trailing = trailing)

/** 作者一行，播放和弹幕一行。 */
@Composable
private fun VideoDetail(card: FeedCard, anchors: CardAnchors) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
  if (card.uploaderName.isNotBlank()) CardNote(card.uploaderName, anchors.part(CardPart.NAME, MaterialTheme.typography.labelSmall.fontSize))
  CardStats(card.playCount, card.danmakuCount)
}

/** 榜单行：名次本身就是内容，用大号数字；前三名更深，彩底上不另外上色。 */
@Composable
fun RankRow(card: FeedCard, rank: Int, onClick: () -> Unit, modifier: Modifier = Modifier, anchors: CardAnchors = NoAnchors, onLongClick: (() -> Unit)? = null) {
  val ink = MaterialTheme.colorScheme.onSurface
  MediaRow(card.coverUrl, card.title, "", onClick, modifier, if (card.durationSeconds > 0) formatDuration(card.durationSeconds) else "", anchors, onLongClick, lead = {
    Text("$rank", Modifier.padding(start = 3.dp).width(if (rank < 100) 26.dp else 32.dp), color = if (rank <= 3) ink else ink.copy(alpha = .5f), textAlign = TextAlign.Center, maxLines = 1,
      style = MaterialTheme.typography.titleLarge.copy(fontSize = if (rank < 100) 20.sp else 15.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
  }, detail = { VideoDetail(card, anchors) })
}
