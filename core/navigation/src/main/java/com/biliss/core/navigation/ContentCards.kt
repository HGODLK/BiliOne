package com.biliss.core.navigation

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.cardAnchors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.OfficialVerification
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.CoverImage
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MediaCard
import com.biliss.core.design.MenuOption
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.RowShape
import com.biliss.core.design.VideoCard
import com.biliss.core.design.VideoRow
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatPublished
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors

/** 点开即播放的视频卡，长按出快捷面板。[section] 区分同一页里的不同来源。 */
@Composable
fun FeedVideoCard(card: FeedCard, section: String, modifier: Modifier = Modifier, progress: Float? = null, extra: List<MenuOption> = emptyList()) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = feedKey(section, card)
  VideoCard(card, { stack.open(Route.Video(card), key) }, modifier, cardAnchors(key), { overlay.videoPanel(card, stack, extra = extra) }, progress)
}

/** 同一张卡的列表写法，右侧三个点和长按打开的是同一个面板。 */
@Composable
fun FeedVideoRow(card: FeedCard, section: String, modifier: Modifier = Modifier, extra: List<MenuOption> = emptyList()) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = feedKey(section, card)
  val more = { overlay.videoPanel(card, stack, extra = extra) }
  VideoRow(card, { stack.open(Route.Video(card), key) }, modifier, cardAnchors(key, RowCoverCorner), onLongClick = more) {
    Icon(Icons.Rounded.MoreHoriz, "更多", Modifier.pressable(onClick = more).padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
fun feedKey(section: String, card: FeedCard): String = rememberSourceKey(section, card.bvid.ifBlank { card.aid.toString() })

/** 番剧影视的竖版海报。 */
@Composable
fun PosterCard(title: String, cover: String, note: String, section: String, route: Route.Bangumi, modifier: Modifier = Modifier, corner: String = "", progress: Float? = null,
  highlight: String = "", rank: Int? = null) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey(section, "${route.seasonId}/${route.episodeId}")
  MediaCard(cover, title, note, corner, { stack.open(route, key) }, modifier, cardAnchors(key), { overlay.bangumiPanel(route, note, stack) }, poster = true, progress = progress, highlight = highlight, rank = rank)
}

fun SpaceContentCard.route() = Route.Bangumi(seasonId, episodeId, title, coverUrl)

/** 番剧影视的横版卡，用在头图同款的横封面和时间表里。 */
@Composable
fun BangumiCard(title: String, cover: String, note: String, section: String, route: Route.Bangumi, modifier: Modifier = Modifier, corner: String = "", highlight: String = "") {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey(section, "${route.seasonId}/${route.episodeId}")
  MediaCard(cover, title, note, corner, { stack.open(route, key) }, modifier, cardAnchors(key), { overlay.bangumiPanel(route, note, stack) }, highlight = highlight, titleLines = 1)
}

/** 看过的番剧影视：历史只有横版分集封面，配上看到第几集。 */
@Composable
fun WatchingCard(card: SpaceContentCard, title: String, note: String, section: String, modifier: Modifier = Modifier) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey(section, card.id)
  val cover = card.historyCoverUrl.ifBlank { card.coverUrl }
  val route = card.route().copy(coverUrl = cover)
  val progress = card.watchProgress
  MediaCard(cover, title, note, progress?.episodeIndex.orEmpty(), { stack.open(route, key) }, modifier,
    cardAnchors(key), { overlay.bangumiPanel(route, note, stack) }, progress = progress?.percent?.let { it / 100f })
}

/** 专栏封面在左，缺图时文字占满整行。 */
@Composable
fun ArticleRow(item: ArticleItem, section: String, modifier: Modifier = Modifier) {
  val stack = requireStack()
  val key = rememberSourceKey(section, item.id.toString())
  val anchors = cardAnchors(key, RowCoverCorner)
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val hair = MaterialTheme.colorScheme.outlineVariant
  Row(modifier.fillMaxWidth().cardPress({ stack.open(Route.Article(item), key) }).drawBehind { drawLine(hair, Offset(0f, size.height), Offset(size.width, size.height), .8.dp.toPx()) }
    .padding(vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    if (item.coverUrl.isNotBlank()) Box(Modifier.size(112.dp, 84.dp).then(anchors.cover).clip(RoundedCornerShape(RowCoverCorner))) { CoverImage(item.coverUrl, Modifier.matchParentSize()) }
    Column(Modifier.weight(1f).then(anchors.words), Arrangement.spacedBy(5.dp)) {
      Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (item.summary.isNotBlank()) Text(item.summary, color = muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(listOf(item.authorName, formatPublished(item.publishedAt), if (item.viewCount > 0) "${formatCount(item.viewCount)}阅读" else "")
        .filter { it.isNotBlank() }.joinToString("  ·  "), color = muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/** 用户行：头像飞进个人空间。[trailing] 放关注按钮等。 */
@Composable
fun UserRow(mid: Long, name: String, face: String, note: String, section: String, modifier: Modifier = Modifier,
  verification: OfficialVerification = OfficialVerification(), trailing: @Composable RowScope.() -> Unit = {}) {
  val stack = requireStack()
  val key = rememberSourceKey(section, mid.toString())
  val colors = rememberCardColors(face)
  Row(modifier.fillMaxWidth().padding(vertical = 4.dp).cardPress({ stack.open(Route.Space(mid, name, face), key) }).cardSurface(colors, RowShape).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    val anchors = cardAnchors(key, AvatarSize.User / 2)
    Avatar(face, AvatarSize.User, anchors.cover, colors::feed)
    // 只有头像在飞，名字先淡掉，头像落回来再显出。
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        // 个人认证金色，机构认证蓝色。
        if (verification.verified) Icon(Icons.Rounded.Verified, "已认证", Modifier.size(15.dp),
          tint = if (verification.type == 0) Color(0xFFF2B33D) else Color(0xFF4A9CFF))
        Text(name, anchors.part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (note.isNotBlank()) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    trailing()
  }
}
