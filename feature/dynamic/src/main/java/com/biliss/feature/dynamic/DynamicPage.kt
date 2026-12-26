package com.biliss.feature.dynamic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.BiliSpaceApi
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.design.CardPart
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.MessagePane
import com.biliss.core.design.userMessage
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.navigation.LocalPageActivation
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.ReturnToTop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pagePart
import com.biliss.feature.comment.CommentPane
import com.biliss.feature.comment.CommentSubject
import com.biliss.feature.comment.rememberCommentModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 动态详情：头像、名字、正文、图片就是卡片里那几样，直接移到这里。手机上正文与评论同列滚动，宽屏左右分栏。 */
@Composable
fun DynamicPage(route: Route.Dynamic) {
  // 从消息进来时手里只有编号。
  var failure by remember { mutableStateOf<String?>(null) }
  var round by remember { mutableIntStateOf(0) }
  val found by produceState(route.item.takeIf { it.authorMid > 0 }, round) {
    if (value != null) return@produceState
    failure = null
    try {
      value = withContext(Dispatchers.IO) { BiliSpaceApi.getDynamic(route.item.id) } ?: error("这条动态看不了了")
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      failure = e.userMessage("动态加载失败")
    }
  }
  val item = found ?: return PageScaffold("动态", atTop = { true }) { padding ->
    failure?.let { MessagePane(it, Modifier.fillMaxSize().padding(padding)) { round++ } } ?: LoadingPane(Modifier.fillMaxSize().padding(padding))
  }
  val comments = rememberCommentModel(CommentSubject(item.commentOid, item.commentType, item.authorMid))
  LaunchedEffect(comments, route.comment) { route.comment?.let(comments::openTarget) }
  val list = rememberLazyListState()
  val body = rememberScrollState()
  val wide = LocalConfiguration.current.screenWidthDp >= 840
  if (wide) ReturnToTop(body) else ReturnToTop(list)
  PageScaffold("动态", atTop = { if (wide) body.value == 0 else !list.canScrollBackward }, early = true) { padding ->
    // 评论和操作不在卡片里，展开停稳以后才淡进来；往回缩时整页是一张图，不再单独变。
    val reveal = LocalPageActivation.current?.let { Modifier.pageReveal(it.progress) } ?: Modifier
    Box(if (route.item.authorMid > 0) Modifier.fillMaxSize() else Modifier.fillMaxSize().appears()) {
      if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.spacedBy(44.dp)) {
        Column(Modifier.weight(1.15f).fillMaxHeight().verticalScroll(body).padding(padding)) { Detail(item, reveal) }
        CommentPane(comments, Modifier.weight(1f).fillMaxHeight().then(reveal), list, padding)
      } else CommentPane(comments, Modifier.fillMaxSize(), list,
        PaddingValues(20.dp, padding.calculateTopPadding(), 20.dp, padding.calculateBottomPadding()), reveal = reveal) {
        item(key = "dynamic") { Detail(item, reveal) }
      }
    }
  }
}

@Composable
private fun Detail(item: SpaceDynamicItem, reveal: Modifier) {
  Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(16.dp)) {
    val parts: @Composable (CardPart, TextUnit) -> Modifier = { part, font -> Modifier.pagePart(part, font) }
    DynamicAuthor(item, "detail", parts)
    DynamicContent(item, "detail", parts)
    Box(reveal) { DynamicActions(item) }
  }
}
