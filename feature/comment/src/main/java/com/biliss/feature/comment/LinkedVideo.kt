package com.biliss.feature.comment

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.RichToken
import com.biliss.core.bili.VideoInfo
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.VideoRow
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.videoStub
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext

/** 评论里最多摆两张视频卡，再多的仍留在文字里。 */
internal const val LinkedVideoLimit = 2

/** 一条链接指向的视频：[gone] 为真时稿件已经没了，只留一张不能点的兜底封面。 */
class LinkedCard(val card: FeedCard, val gone: Boolean = false)

/** 链接里往往只有编号，标题、作者和封面自己补查一次；没到之前先用已知的占着同样的高度。 */
@Composable
fun rememberLinkedCard(id: String, title: String = "", cover: String = ""): LinkedCard {
  val card by produceState(LinkedCard(videoStub(id, title, cover)), id) {
    value = try {
      val info = withContext(Dispatchers.IO) { if (id.startsWith("BV")) BiliVideoApi.getVideoInfo(id) else BiliVideoApi.getVideoInfoByAid(id.drop(2).toLong()) }
      if (info == null) LinkedCard(videoStub(id, title.ifBlank { "视频已失效" }), gone = true) else LinkedCard(info.card())
    } catch (e: CancellationException) {
      throw e
    } catch (_: IOException) {
      // 没网时照样能点开，由播放页去报错。
      value
    } catch (_: Exception) {
      LinkedCard(videoStub(id, title.ifBlank { "视频已失效" }), gone = true)
    }
  }
  return card
}

/** 一张小视频卡，点它从封面飞进播放页；[key] 交给外层时，点卡片以外的地方也能从这里起飞。 */
@Composable
fun LinkedVideo(linked: LinkedCard, key: String, modifier: Modifier = Modifier, comment: CommentNavigationTarget? = null, onLongClick: (() -> Unit)? = null) {
  val stack = requireStack()
  VideoRow(linked.card, { if (!linked.gone) stack.open(Route.Video(linked.card, comment = comment), key) }, modifier, cardAnchors(key, RowCoverCorner), subtitle = "这个视频看不了了".takeIf { linked.gone }, onLongClick = onLongClick)
}

@Composable
internal fun LinkedVideo(link: RichToken.Video, section: String) = LinkedVideo(rememberLinkedCard(link.id, link.title), rememberSourceKey(section, "link${link.id}"))

private fun VideoInfo.card() = FeedCard(aid, bvid, cid, title, coverUrl, uploaderName, uploaderFace, uploaderMid, playCount, danmakuCount, durationSeconds, publishedAt)
