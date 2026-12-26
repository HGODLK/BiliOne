package com.biliss.core.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil
import com.biliss.core.bili.FeedCard
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionSmooth
import com.biliss.core.motion.motionTween

// 宽图两侧各多排同样的整数像素，避免交接时出现半像素偏移。
fun videoSheetWidth(width: Int, height: Int): Int =
  width + 2 * ceil(((height * FeedCoverRatio - width) / 2f).coerceAtLeast(0f)).toInt()

fun Modifier.fullVideoSheet() = layout { measurable, constraints ->
  val w = constraints.maxWidth
  val h = constraints.maxHeight
  val full = videoSheetWidth(w, h)
  val picture = measurable.measure(Constraints.fixed(full, h))
  layout(w, h) { picture.place((w - full) / 2, 0) }
}

/** 普通封面保留 16:9 原图。手机视频卡仅在显示时裁为 4:3。 */
const val FeedCoverRatio = 16f / 9f

/** 视频卡：封面是主角，播放量、弹幕和时长压在封面底边上；下面只有标题和作者，平板多一颗小头像和日期。 */
@Composable
fun VideoCard(
  card: FeedCard,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  anchors: CardAnchors = NoAnchors,
  onLongClick: (() -> Unit)? = null,
  progress: Float? = null,
) = CardFrame(card.coverUrl, if (card.durationSeconds > 0) formatDuration(card.durationSeconds) else "", onClick, modifier, anchors, onLongClick, progress = progress, ratio = FeedCoverRatio,
  stats = card.playCount to card.danmakuCount) {
  val title = MaterialTheme.typography.titleSmall
  CardTitle(card.title, 2, anchors, if (LocalConfiguration.current.screenWidthDp < 600) title.copy(fontSize = 13.sp, lineHeight = 17.sp) else title)
  if (LocalConfiguration.current.screenWidthDp < 600) CardNote(card.uploaderName, anchors.part(CardPart.NAME, MaterialTheme.typography.labelSmall.fontSize).padding(top = Gap.XS))
  else Row(Modifier.padding(top = 6.dp).height(AvatarSize.Tiny), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    if (card.uploaderFace.isNotBlank()) Avatar(card.uploaderFace, AvatarSize.Tiny, anchors.part(CardPart.FACE))
    CardNote(card.uploaderName, anchors.part(CardPart.NAME, MaterialTheme.typography.labelSmall.fontSize).weight(1f))
    CardNote(formatPublished(card.pubdate))
  }
}

/** 直播、番剧、专栏、缓存共用的卡片：标题下面一行说明。 */
@Composable
fun MediaCard(
  cover: String,
  title: String,
  note: String,
  /** 封面右下角的小字。 */
  corner: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  anchors: CardAnchors = NoAnchors,
  onLongClick: (() -> Unit)? = null,
  /** 海报为竖图，按原比例请求，展开时才不会换裁切。 */
  poster: Boolean = false,
  /** 已观看比例，为 null 不显示。 */
  progress: Float? = null,
  /** 封面左下角的大字：评分，或者更新到第几话。 */
  highlight: String = "",
  /** 排行榜的名次。 */
  rank: Int? = null,
  /** 标题固定占几行，同一排才一样高。 */
  titleLines: Int = if (poster) 1 else 2,
  ratio: Float = if (poster) 3f / 4f else 16f / 9f,
  /** 说明前面的小头像，直播卡用。 */
  face: String = "",
) = CardFrame(cover, corner, onClick, modifier, anchors, onLongClick, poster, progress, highlight, ratio) {
  if (rank == null) {
    CardTitle(title, titleLines, anchors)
    if (face.isBlank()) CardNote(note, Modifier.padding(top = 4.dp))
    else Row(Modifier.padding(top = 6.dp).height(AvatarSize.Tiny), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
      Avatar(face, AvatarSize.Tiny)
      CardNote(note, Modifier.weight(1f))
    }
  } else Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("$rank", color = if (rank <= 3) BiliPink else MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
    Column(Modifier.weight(1f)) {
      CardTitle(title, 1, anchors)
      CardNote(note, Modifier.padding(top = 4.dp))
    }
  }
}

@Composable
private fun CardFrame(cover: String, corner: String, onClick: () -> Unit, modifier: Modifier, anchors: CardAnchors, onLongClick: (() -> Unit)?,
  poster: Boolean = false, progress: Float? = null, highlight: String = "", ratio: Float = 16f / 9f, stats: Pair<Long, Long>? = null,
  info: @Composable ColumnScope.() -> Unit) {
  val colors = rememberCardColors(cover)
  val compact = stats != null && LocalConfiguration.current.screenWidthDp < 600
  val radius = if (compact) Corner.PhoneVideo else CardCorner
  val coverShape = RoundedCornerShape(topStart = radius, topEnd = radius)
  Column(modifier.cardPress(onClick, onLongClick).cardSurface(colors, RoundedCornerShape(radius), anchors).then(anchors.part(CardPart.CARD, corner = radius))) {
    Box(Modifier.fillMaxWidth().aspectRatio(if (compact) 4f / 3f else ratio)) {
      val image = if (compact) Modifier.clip(coverShape).then(anchors.phoneVideoCover).fullVideoSheet()
        else anchors.cover.clip(coverShape)
      Box(Modifier.matchParentSize().then(image)) {
        if (poster) CoverImage(cover, Modifier.matchParentSize(), PosterWidth, PosterHeight, crop = false, onImage = colors::feed)
        else CoverImage(cover, Modifier.matchParentSize(), onImage = colors::feed)
        if (hasCoverNote(corner, progress, highlight, stats)) CoverGradient()
      }
      CoverNote(corner, progress, coverShape, anchors.words, highlight, stats, gradient = false)
    }
    val inset = if (compact) Modifier.padding(horizontal = Gap.S, vertical = Gap.XS)
      else Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)
    CompositionLocalProvider(
      LocalContentColor provides colors.cardInk()
    ) { Column(Modifier.fillMaxWidth().then(inset), content = info) }
  }
}

@Composable
private fun CardTitle(text: String, lines: Int, anchors: CardAnchors, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall) =
  Text(text, anchors.part(CardPart.TITLE, style.fontSize), color = LocalContentColor.current, style = style, minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** 渐变底上的次要文字：同一种墨色调淡，不用灰色，灰色压在彩底上会发脏。 */
@Composable
internal fun CardNote(text: String, modifier: Modifier = Modifier, color: Color = LocalContentColor.current.copy(alpha = .72f)) =
  Text(text, modifier, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** 播放数和弹幕数。 */
@Composable
internal fun CardStats(plays: Long, danmaku: Long, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)) {
  Row(modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
    if (plays > 0) {
      Icon(Icons.Rounded.PlayArrow, "播放", Modifier.size(IconSize.Inline), tint = tint)
      CardNote(formatCount(plays), color = tint)
    }
    if (danmaku > 0) {
      Icon(Icons.Rounded.Subtitles, "弹幕", Modifier.padding(start = 6.dp).size(IconSize.Inline - 2.dp), tint = tint)
      CardNote(formatCount(danmaku), color = tint)
    }
  }
}

internal fun hasCoverNote(text: String, progress: Float?, highlight: String = "", stats: Pair<Long, Long>? = null) =
  text.isNotBlank() || highlight.isNotBlank() || progress != null || stats != null

// 渐变归属封面图层，120ms 准备只让开文字和进度条。
@Composable
internal fun BoxScope.CoverGradient() {
  Box(Modifier.matchParentSize().background(Brush.verticalGradient(.62f to Color.Transparent, 1f to Color.Black.copy(alpha = .5f))))
}

/** 封面上的小字和观看进度。 */
@Composable
fun BoxScope.CoverNote(text: String, progress: Float?, shape: Shape, modifier: Modifier = Modifier, highlight: String = "", stats: Pair<Long, Long>? = null, gradient: Boolean = true) {
  if (!hasCoverNote(text, progress, highlight, stats)) return
  Box(modifier.matchParentSize().clip(shape)) {
    if (gradient) CoverGradient()
    if (highlight.isNotBlank()) Text(highlight, Modifier.align(Alignment.BottomStart).padding(start = 11.dp, bottom = if (progress != null) 11.dp else 6.dp),
      color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, maxLines = 1)
    if (stats != null) CardStats(stats.first, stats.second, Modifier.align(Alignment.BottomStart).padding(start = 9.dp, bottom = if (progress != null) 11.dp else 6.dp), Color.White)
    if (text.isNotBlank()) Text(text, Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = if (progress != null) 11.dp else 7.dp),
      color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    progress?.let { value ->
      Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp).padding(bottom = 6.dp).fillMaxWidth().height(2.5.dp).background(Color.White.copy(alpha = .35f), CircleShape)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(2.5.dp).background(BiliPink, CircleShape))
      }
    }
  }
}

/** 收藏夹、合集：一张图就是一张卡，名字压在图的下半部。 */
@Composable
fun CoverCard(cover: String, title: String, note: String, onClick: () -> Unit, modifier: Modifier = Modifier, anchors: CardAnchors = NoAnchors, onLongClick: (() -> Unit)? = null) {
  val colors = rememberCardColors(cover)
  val tone = rememberCoverTextTone(colors)
  val sheet = tone.background(colors.sheet().value)
  val shape = RoundedCornerShape(CoverCardCorner)
  val ink = sheetInk(sheet)
  Box(modifier.cardPress(onClick, onLongClick).fillMaxWidth().aspectRatio(1.18f).then(tone.bounds)) {
    Box(Modifier.matchParentSize().clip(shape).then(anchors.cover).fullVideoSheet()) { CoverImage(cover, Modifier.matchParentSize(), onImage = tone::feed) }
    Box(Modifier.matchParentSize().clip(shape)) {
      Box(anchors.words.matchParentSize().drawBehind { drawRect(coverScrim(sheet, .4f)) })
      Column(Modifier.align(Alignment.BottomStart).then(tone.words).padding(horizontal = 15.dp, vertical = 13.dp), Arrangement.spacedBy(2.dp)) {
        Text(title, anchors.words, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(note, anchors.words, color = ink.copy(alpha = .82f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/** 文字压在封面上时的遮罩：从 [from] 往下慢慢化进封面自己的颜色，起头没有一道边。 */
fun coverScrim(sheet: Color, from: Float): Brush {
  val steps = 6
  return Brush.verticalGradient(*Array(steps + 1) { step ->
    val t = step / steps.toFloat()
    (from + (1f - from) * t) to sheet.copy(alpha = .9f * motionSmooth(t))
  })
}

val CoverCardCorner = Corner.Feature
const val PosterWidth = 480
const val PosterHeight = 640

/** 整张卡片的点按。[sink] 是按下时缩到多少：会起飞的卡片不缩，否则放手弹回的那一下会撞上起飞。 */
fun Modifier.cardPress(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, sink: Float = 1f): Modifier = composed {
  val interaction = remember { MutableInteractionSource() }
  if (sink >= 1f) return@composed combinedClickable(interaction, null, onClick = onClick, onLongClick = onLongClick)
  val pressed by interaction.collectIsPressedAsState()
  val scale = animateFloatAsState(if (pressed) sink else 1f, motionTween(Pace.TOUCH), label = "cardPress")
  graphicsLayer { scaleX = scale.value; scaleY = scale.value }
    .combinedClickable(interaction, null, onClick = onClick, onLongClick = onLongClick)
}
