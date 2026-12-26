package com.biliss.feature.dynamic

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliSpaceApi
import com.biliss.core.bili.CommentImage
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.bili.SpaceDynamicVideo
import com.biliss.core.bili.parseRichText
import com.biliss.core.design.Avatar
import com.biliss.core.design.BiliPink
import com.biliss.core.design.CardPart
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverImage
import com.biliss.core.design.CoverNote
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.RichText
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.anchored
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatDuration
import com.biliss.core.design.formatPublished
import com.biliss.core.design.isFallbackCover
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.userMessage
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import com.biliss.feature.comment.CommentImages
import com.biliss.feature.comment.MediaWidth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 点赞结果在列表与详情之间共享，返回时不会变回旧状态。 */
internal object DynamicLikes {
  private val changed = mutableStateMapOf<String, Boolean>()

  fun liked(item: SpaceDynamicItem) = changed[item.id] ?: item.liked

  fun count(item: SpaceDynamicItem): Long {
    val now = liked(item)
    return (item.likeCount + if (now == item.liked) 0 else if (now) 1 else -1).coerceAtLeast(0)
  }

  suspend fun toggle(item: SpaceDynamicItem) {
    val before = liked(item)
    changed[item.id] = !before
    try {
      withContext(Dispatchers.IO) { BiliSpaceApi.setDynamicLike(item.id, !before, AccountCenter.mid) }
    } catch (e: Exception) {
      changed[item.id] = before
      throw e
    }
  }
}

/** 底色从哪张图取：视频、专栏、直播用自己的封面，图文和纯文字用作者头像。 */
internal fun SpaceDynamicItem.colorSource(): String =
  listOfNotNull(video?.coverUrl, article?.coverUrl, live?.let { it.keyframeUrl ?: it.coverUrl }).firstOrNull { it.isNotBlank() && !isFallbackCover(it) } ?: authorFace

/** 一条动态，底色见 [colorSource]。[section] 区分来源列表；[onMore] 只在自己的空间里提供。 */
@Composable
fun DynamicCard(item: SpaceDynamicItem, section: String, modifier: Modifier = Modifier, onMore: ((Rect) -> Unit)? = null) {
  val stack = requireStack()
  val key = rememberSourceKey("dynamic-$section", item.id)
  val anchors = cardAnchors(key, Corner.Card)
  val parts: @Composable (CardPart, TextUnit) -> Modifier = { part, font -> anchors.part(part, font) }
  val source = remember(item) { item.colorSource() }
  val colors = rememberCardColors(source)
  Column(modifier.fillMaxWidth().cardPress({ stack.open(Route.Dynamic(item), key) }, sink = .97f).cardSurface(colors, DynamicShape, anchors).then(anchors.part(CardPart.CARD, corner = Corner.Card))
    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
    DynamicAuthor(item, section, parts, onMore, colors::feed.takeIf { source == item.authorFace })
    DynamicContent(item, section, parts, maxLines = 8, onCover = colors::feed.takeIf { source != item.authorFace })
    DynamicActions(item)
  }
}

private val DynamicShape = RoundedCornerShape(Corner.Card)

@Composable
internal fun DynamicAuthor(item: SpaceDynamicItem, section: String, parts: @Composable (CardPart, TextUnit) -> Modifier, onMore: ((Rect) -> Unit)? = null, onFace: ((Bitmap) -> Unit)? = null) {
  val stack = requireStack()
  val colors = MaterialTheme.colorScheme
  val key = rememberSourceKey("dynamic-author-$section", item.id)
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
    val open = { stack.open(Route.Space(item.authorMid, item.authorName, item.authorFace), key) }
    Avatar(item.authorFace, 40.dp, parts(CardPart.FACE, TextUnit.Unspecified).pressable(onClick = open).pageSource(key, with(LocalDensity.current) { 20.dp.toPx() }), onFace)
    // 日期跟着名字一起走。
    Column(Modifier.weight(1f).then(parts(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize))) {
      Text(item.authorName, cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      Text(listOfNotNull("置顶".takeIf { item.pinned }, formatPublished(item.publishTimestamp).ifBlank { null }).joinToString("  ·  "),
        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
    onMore?.let { Icon(Icons.Rounded.MoreHoriz, "更多", Modifier.anchored(it).size(24.dp), tint = colors.onSurfaceVariant) }
  }
}

@Composable
internal fun DynamicContent(item: SpaceDynamicItem, section: String, parts: @Composable (CardPart, TextUnit) -> Modifier, maxLines: Int = Int.MAX_VALUE, onCover: ((Bitmap) -> Unit)? = null) {
  val stack = requireStack()
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    if (item.text.isNotBlank()) {
      val tokens = remember(item.text, item.emotes) { parseRichText(item.text, item.emotes) }
      RichText(tokens, parts(CardPart.BODY, MaterialTheme.typography.bodyLarge.fontSize), style = MaterialTheme.typography.bodyLarge, maxLines = maxLines)
    }
    if (item.images.isNotEmpty()) Box(parts(CardPart.MEDIA, TextUnit.Unspecified)) { CommentImages(remember(item.images) { item.images.map { CommentImage(it.url, it.width, it.height) } }) }
    item.video?.let { video ->
      val card = remember(video, item) { video.toCard(item) }
      Embed(card.coverUrl, card.title, if (card.durationSeconds > 0) formatDuration(card.durationSeconds) else "", true, "dynamic-video-$section", item, parts, onCover) { Route.Video(card) }
    }
    item.article?.let { article -> Embed(article.coverUrl, article.title, "专栏", false, "dynamic-article-$section", item, parts, onCover) { Route.Article(article) } }
    item.live?.let { room ->
      val cover = room.keyframeUrl ?: room.coverUrl.orEmpty()
      Embed(cover, room.title, if (room.liveStatus == 1) "直播中" else "直播已结束", room.liveStatus == 1, "dynamic-live-$section", item, parts, onCover) { Route.Live(room.roomId, room.title, cover, room.uname) }
    }
  }
}

/**
 * 动态里带的视频、专栏、直播：封面和动态图片同宽同圆角，角上只留一行小字。
 * 作者自己写了话，标题就在话下面加粗一行；没写，标题就是正文。点封面或标题打开它，点别处进详情。
 */
@Composable
private fun Embed(cover: String, title: String, corner: String, play: Boolean, section: String, item: SpaceDynamicItem, parts: @Composable (CardPart, TextUnit) -> Modifier, onCover: ((Bitmap) -> Unit)?, route: () -> Route) {
  val stack = requireStack()
  val key = rememberSourceKey(section, item.id)
  val anchors = cardAnchors(key, Corner.Thumb)
  val spoken = item.text.isNotBlank()
  val style = if (spoken) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyLarge
  Column(Modifier.widthIn(max = MediaWidth).fillMaxWidth().pressable(pressedScale = .98f) { stack.open(route(), key) }.then(anchors.part(CardPart.CARD, corner = Corner.Thumb)).then(if (spoken) parts(CardPart.MEDIA, TextUnit.Unspecified) else Modifier), Arrangement.spacedBy(if (spoken) 8.dp else 12.dp)) {
    if (title.isNotBlank()) Text(title, (if (spoken) Modifier else parts(CardPart.BODY, style.fontSize)).then(anchors.part(CardPart.TITLE, style.fontSize)), style = style,
      maxLines = if (spoken) 1 else 4, overflow = TextOverflow.Ellipsis)
    Box((if (spoken) Modifier else parts(CardPart.MEDIA, TextUnit.Unspecified)).fillMaxWidth().aspectRatio(16f / 9f)) {
      // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。视频封面与图标、时长一起交接，专栏和直播沿用原来的文字淡出。
      val video = item.video != null
      val shape = RoundedCornerShape(Corner.Thumb)
      Box(Modifier.matchParentSize().then(if (video) anchors.cover else Modifier).clip(shape)) {
        CoverImage(cover, Modifier.matchParentSize().then(if (video) Modifier else anchors.cover), onImage = onCover)
        Box(Modifier.matchParentSize().then(if (video) Modifier else anchors.words), contentAlignment = Alignment.Center) {
          CoverNote(corner, null, shape)
          if (play) Icon(Icons.Rounded.PlayArrow, null, Modifier.size(ControlSize.Normal).background(Color.Black.copy(alpha = .38f), CircleShape).padding(10.dp), tint = Color.White)
        }
      }
    }
  }
}

fun SpaceDynamicVideo.toCard(author: SpaceDynamicItem): FeedCard = FeedCard(
  aid = aid, bvid = bvid, cid = 0L, title = title, coverUrl = coverUrl, uploaderName = author.authorName, uploaderFace = author.authorFace,
  uploaderMid = author.authorMid, playCount = parseCount(playCount), danmakuCount = parseCount(danmakuCount),
  durationSeconds = parseClock(duration), pubdate = author.publishTimestamp, description = description)

/** 接口给的是“12.3万”这类展示文字。 */
internal fun parseCount(text: String): Long {
  val number = Regex("[0-9.]+").find(text)?.value?.toDoubleOrNull() ?: return 0L
  return (number * when { '亿' in text -> 100_000_000.0; '万' in text -> 10_000.0; else -> 1.0 }).toLong()
}

internal fun parseClock(text: String): Long =
  text.split(':').map { it.trim().toLongOrNull() ?: return 0L }.fold(0L) { total, part -> total * 60 + part }

@Composable
internal fun DynamicActions(item: SpaceDynamicItem) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val liked = DynamicLikes.liked(item)
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Count(Icons.Outlined.Repeat, item.repostCount, "转发")
    Count(Icons.AutoMirrored.Outlined.Comment, item.commentCount, "评论")
    Count(if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, DynamicLikes.count(item), "点赞",
      if (liked) BiliPink else null, Modifier.pressable {
        if (stack.requireLogin()) scope.launch {
          try {
            DynamicLikes.toggle(item)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            overlay.toast(e.userMessage("点赞失败"))
          }
        }
      })
  }
}

@Composable
private fun Count(icon: ImageVector, count: Long, label: String, tint: Color? = null, modifier: Modifier = Modifier) {
  val color = tint ?: MaterialTheme.colorScheme.onSurfaceVariant
  Row(modifier.padding(horizontal = 4.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    SwapIcon(icon, label, Modifier.size(18.dp), color)
    Text(if (count > 0) formatCount(count) else label, color = color, style = MaterialTheme.typography.labelMedium)
  }
}
