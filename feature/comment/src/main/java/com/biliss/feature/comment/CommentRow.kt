package com.biliss.feature.comment

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.cardAnchors
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.CommentImage
import com.biliss.core.bili.CommentItem
import com.biliss.core.bili.RichToken
import com.biliss.core.bili.parseRichText
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.BiliPink
import com.biliss.core.design.Corner
import com.biliss.core.design.IdentityLine
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.RichText
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.Tag
import com.biliss.core.design.Unfold
import com.biliss.core.design.ViewerImage
import com.biliss.core.design.ViewerThumb
import com.biliss.core.design.ViewerThumbs
import com.biliss.core.design.avatarGlow
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatPublished
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.soft
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack

/** 一条评论。[onReplies] 为 null 时不显示“查看回复”，用于楼中楼内部。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentRow(
  item: CommentItem,
  ownerMid: Long,
  section: String,
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onReply: () -> Unit,
  onReplies: (() -> Unit)?,
  onLike: () -> Unit,
  onMenu: (Rect) -> Unit,
  onTime: ((Long) -> Unit)? = null,
  /** 长评论开始收起。 */
  onFold: () -> Unit = {},
) {
  val stack = requireStack()
  val colors = MaterialTheme.colorScheme
  val settings = LocalAppSettings.current
  val overlay = LocalOverlay.current
  val key = rememberSourceKey(section, "face${item.rpid}")
  val openUser = { stack.open(Route.Space(item.mid, item.name, item.face, item.vipActive), key) }
  val bounds = remember { arrayOf(Rect.Zero) }
  val glow = rememberCardColors(item.face)
  val tokens = remember(item.rpid, item.content, settings.showCommentEmotes) {
    parseRichText(item.content, if (settings.showCommentEmotes) item.emotes else emptyMap(), item.mentions, item.jumpLinks, times = true)
  }
  // 视频链接变成卡片，正文里就不再重复一遍。
  val videos = remember(tokens) { tokens.filterIsInstance<RichToken.Video>().distinctBy { it.id }.take(LinkedVideoLimit) }
  val words = remember(tokens, videos) { tokens.filterNot { it in videos } }
  val shape = RoundedCornerShape(Corner.Card)
  Row(
    modifier.fillMaxWidth().padding(vertical = 4.dp).onGloballyPositioned { bounds[0] = it.boundsInRoot() }
      .avatarGlow(glow, shape, DpOffset(32.dp, 32.dp))
      .then(if (highlighted) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
      .combinedClickable(remember { MutableInteractionSource() }, null, onClick = onReply,
        onLongClick = { onMenu(overlay.here() ?: bounds[0]) })
      .padding(12.dp),
    Arrangement.spacedBy(11.dp),
  ) {
    val radius = with(LocalDensity.current) { (AvatarSize.Row / 2).toPx() }
    Avatar(item.face, AvatarSize.Row, Modifier.pressable(onClick = openUser).pageSource(key, radius), glow::feed)
    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
      IdentityLine(item.name, nameModifier = cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.labelLarge.fontSize).pressable(onClick = openUser), vip = item.vipActive, level = item.level, verification = item.officialVerification,
        style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant) {
        if (item.mid == ownerMid && ownerMid > 0) Tag("UP", BiliPink)
      }
      if (words.any { it !is RichToken.Text || it.value.isNotBlank() }) CommentBody(item, words, onTime, onFold)
      videos.forEach { LinkedVideo(it, section) }
      if (item.images.isNotEmpty()) CommentImages(item.images)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          listOfNotNull("置顶".takeIf { item.isPinned }, formatPublished(item.ctime),
            item.location.takeIf { settings.showCommentLocation && it.isNotBlank() },
            when { item.upLiked && item.upReplied -> "UP 赞过并回复"; item.upReplied -> "UP 回复过"; item.upLiked -> "UP 赞过"; else -> null }).joinToString("  ·  "),
          Modifier.weight(1f), color = colors.onSurfaceVariant.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Row(Modifier.pressable(onClick = onLike).padding(vertical = 4.dp, horizontal = 2.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
          val tint = if (item.liked) BiliPink else colors.onSurfaceVariant
          if (item.likeCount > 0) Text(formatCount(item.likeCount), color = tint, style = MaterialTheme.typography.labelSmall)
          SwapIcon(if (item.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, "点赞", Modifier.size(16.dp), tint)
        }
      }
      if (onReplies != null && item.replyCount > 0) ReplyPreview(item, onReplies)
    }
  }
}

/** 楼中楼预览：带出前两条，点开进入完整楼层。 */
@Composable
private fun ReplyPreview(item: CommentItem, onOpen: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().padding(top = 2.dp).pressable(pressedScale = .985f, onClick = onOpen).soft(RoundedCornerShape(Corner.Thumb), .05f)
    .padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
    item.previews.take(2).forEach { reply ->
      Text(buildAnnotatedString {
        withStyle(SpanStyle(colors.onSurface, fontWeight = FontWeight.SemiBold)) { append(reply.name) }
        append("  ")
        append(reply.content.replace('\n', ' '))
      }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Text("${formatCount(item.replyCount)} 条回复", color = colors.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun CommentBody(item: CommentItem, tokens: List<RichToken>, onTime: ((Long) -> Unit)?, onFold: () -> Unit) {
  var expanded by rememberSaveable(item.rpid) { mutableStateOf(false) }
  var long by remember(item.rpid) { mutableStateOf(false) }
  Unfold(expanded, short = { RichText(tokens, maxLines = 6, onOverflow = { if (it) long = true }, onTime = onTime) }) { RichText(tokens, onTime = onTime) }
  if (long) Text(if (expanded) "收起" else "展开", Modifier.pressable { if (expanded) onFold(); expanded = !expanded }.padding(vertical = 2.dp),
    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
}

/** 单图保持比例，多图三列方格；点击从缩略图展开查看。 */
@Composable
fun CommentImages(images: List<CommentImage>, modifier: Modifier = Modifier) {
  val all = remember(images) { images.map { ViewerImage(it.url, it.width, it.height) } }
  val thumbs = remember(images) { ViewerThumbs() }
  if (images.size == 1) {
    val image = images[0]
    val ratio = if (image.width > 0 && image.height > 0) (image.width / image.height.toFloat()).coerceIn(.6f, 2.2f) else 1f
    ViewerThumb(all, 0, thumbs, modifier.widthIn(max = if (ratio < 1f) 170.dp else 260.dp).fillMaxWidth().aspectRatio(ratio))
  } else {
    Column(modifier.widthIn(max = MediaWidth), Arrangement.spacedBy(6.dp)) {
      images.indices.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          repeat(3) { slot -> row.getOrNull(slot)?.let { ViewerThumb(all, it, thumbs, Modifier.weight(1f).aspectRatio(1f)) } ?: Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

/** 评论和动态里一组图最宽占这么多，动态里的视频封面也按它。 */
val MediaWidth = 380.dp
