package com.biliss.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.biliss.core.bili.AccountMessage
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.bili.MessageTargetKind
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.bili.articleIdOf
import com.biliss.core.bili.videoIdOf
import com.biliss.core.design.MediaRow
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.feature.comment.LinkedCard
import com.biliss.feature.comment.LinkedVideo
import com.biliss.feature.comment.rememberLinkedCard

/** 一条消息说的是哪个作品。 */
internal sealed interface MessageLink {
  data class Video(val id: String) : MessageLink
  data class Page(val route: Route, val note: String) : MessageLink
  /** 动态，编号之外的由动态页自己取。 */
  data class Dynamic(val route: Route.Dynamic) : MessageLink
  /** 认不出来的，只留一行正文。 */
  data object None : MessageLink
}

/** 回复、@ 和评论被赞的消息，打开作品后要跳到的那条评论。 */
internal fun AccountMessage.commentTarget(): CommentNavigationTarget? {
  val root = rootId.takeIf { it > 0 } ?: targetCommentId
  return if (!isPrivate && root > 0 && oid > 0) CommentNavigationTarget(oid, commentType, root, targetCommentId.takeIf { it > 0 } ?: root) else null
}

internal fun AccountMessage.link(): MessageLink {
  val article = articleIdOf(linkUrl)
  val video = videoIdOf(linkUrl)
  val bangumi = Regex("/bangumi/play/(ep|ss)(\\d+)").find(linkUrl)
  val live = Regex("live\\.bilibili\\.com/(?:h5/)?(\\d+)").find(linkUrl)?.groupValues?.get(1)?.toLongOrNull()
  val dynamic = dynamicId()
  return when {
    dynamic != null -> MessageLink.Dynamic(Route.Dynamic(SpaceDynamicItem(dynamic, subjectTitle, 0L, 0L, "", "", commentOid = oid, commentType = commentType), commentTarget()))
    targetKind == MessageTargetKind.ARTICLE && article != null -> MessageLink.Page(Route.Article(ArticleItem(article, subjectTitle, coverUrl = coverUrl), commentTarget()), "专栏")
    bangumi != null -> bangumi.groupValues[2].toLong().let { id -> MessageLink.Page(if (bangumi.groupValues[1] == "ep") Route.Bangumi(0L, id, subjectTitle, coverUrl) else Route.Bangumi(id, 0L, subjectTitle, coverUrl), "番剧影视") }
    live != null -> MessageLink.Page(Route.Live(live, subjectTitle, coverUrl), "直播")
    video != null -> MessageLink.Video(video)
    targetKind == MessageTargetKind.VIDEO && oid > 0 -> MessageLink.Video("av$oid")
    else -> MessageLink.None
  }
}

/** 评论区类型 11、17 是动态。链接里没有编号时，17 的评论区编号就是动态编号。 */
private fun AccountMessage.dynamicId(): String? {
  val linked = Regex("(?:t\\.bilibili\\.com/|following/detail/)(\\d+)").find(linkUrl) ?: Regex("/opus/(\\d+)").find(linkUrl)?.takeIf { commentType == 11 || commentType == 17 }
  return linked?.groupValues?.get(1) ?: oid.takeIf { commentType == 17 && it > 0 }?.toString()
}

/** 消息里的作品卡：和评论区的小视频卡一样，封面在左，标题和作者在右。 */
internal class LinkCard(val key: String, private val video: LinkedCard?, private val page: MessageLink.Page?, private val message: AccountMessage, val dynamic: Route.Dynamic? = null) {
  /** 点卡片以外的地方去哪；没有就是点不开。 */
  val route: Route? = when {
    dynamic != null -> dynamic
    page != null -> page.route
    video != null && !video.gone -> Route.Video(video.card, comment = message.commentTarget())
    else -> null
  }

  @Composable
  fun Show(modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    val stack = requireStack()
    // 卡片本身进作品；跳到那条评论是点别处的事。
    if (video != null) LinkedVideo(video, key, modifier, onLongClick = onLongClick)
    else if (page != null) MediaRow(message.coverUrl, message.subjectTitle.ifBlank { page.note }, page.note, {
      stack.open(page.route.let { if (it is Route.Article) it.copy(comment = null) else it }, key)
    }, modifier, anchors = cardAnchors(key, RowCoverCorner), onLongClick = onLongClick)
  }
}

@Composable
internal fun rememberLinkCard(message: AccountMessage, section: String): LinkCard? {
  val key = rememberSourceKey(section, "${message.id}/${message.messageKey}")
  return when (val link = message.link()) {
    MessageLink.None -> null
    is MessageLink.Dynamic -> LinkCard(key, null, null, message, link.route)
    is MessageLink.Page -> LinkCard(key, null, link, message)
    is MessageLink.Video -> LinkCard(key, rememberLinkedCard(link.id, message.subjectTitle, message.coverUrl), null, message)
  }
}
