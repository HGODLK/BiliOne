package com.biliss.feature.article

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.ArticleBlock
import com.biliss.core.bili.ArticleDetail
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.BiliArticleApi
import com.biliss.core.bili.parseRichText
import com.biliss.core.design.Corner
import com.biliss.core.design.EditorialTitle
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.MessagePane
import com.biliss.core.design.RichText
import com.biliss.core.design.SharpCover
import com.biliss.core.design.ViewerImage
import com.biliss.core.design.ViewerThumb
import com.biliss.core.design.ViewerThumbs
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatPublished
import com.biliss.core.design.soft
import com.biliss.core.design.userMessage
import com.biliss.core.motion.LocalPageMotion
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.appears
import com.biliss.core.motion.collectSettled
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.FlyingPlaylistArtwork
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.ReturnToTop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.UserRow
import com.biliss.core.navigation.rememberSharedArtwork
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.sharedArtworkTarget
import com.biliss.feature.comment.CommentPane
import com.biliss.feature.comment.CommentSubject
import com.biliss.feature.comment.LinkedVideo
import com.biliss.feature.comment.rememberCommentModel
import com.biliss.feature.comment.rememberLinkedCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ArticleState {
  data object Loading : ArticleState
  data class Failed(val message: String) : ArticleState
  data class Ready(val detail: ArticleDetail) : ArticleState
}

class ArticleViewModel(private val item: ArticleItem) : ViewModel() {
  private val _state = MutableStateFlow<ArticleState>(ArticleState.Loading)
  val state = _state.asStateFlow()

  init {
    load()
  }

  fun load() {
    _state.value = ArticleState.Loading
    viewModelScope.launch {
      try {
        _state.value = ArticleState.Ready(withContext(Dispatchers.IO) { BiliArticleApi.getArticleDetail(item) })
        // 登录后进入云端历史；失败不影响阅读。
        if (AccountCenter.signedIn) withContext(Dispatchers.IO) { runCatching { BiliArticleApi.reportArticleRead(item.id) } }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _state.value = ArticleState.Failed(e.userMessage("专栏加载失败"))
      }
    }
  }
}

/** 正文按舒适行宽排版；宽屏时评论固定在右侧，窄屏接在正文后面。封面从列表飞来，标题随后出现，全文等落位再挂。 */
@Composable
fun ArticlePage(route: Route.Article) {
  val model = viewModel { ArticleViewModel(route.item) }
  val state by model.state.collectSettled()
  val body = rememberLazyListState()
  val comments = rememberLazyListState()
  val art = rememberSharedArtwork()
  val cover = route.item.coverUrl
  ReturnToTop(body)
  PageScaffold("专栏", atTop = { !body.canScrollBackward && !comments.canScrollBackward }, early = true) { padding ->
    val motion = LocalPageMotion.current ?: return@PageScaffold
    val top = padding.calculateTopPadding()
    val bottom = padding.calculateBottomPadding()
    val ready = (state as? ArticleState.Ready)?.detail
    // 正文很长，等封面完全落位再挂；从子页回来时已经展示过，不再重播。
    var settled by rememberSaveable { mutableStateOf(motion.phase == MotionPhase.SHOWN) }
    LaunchedEffect(motion) { snapshotFlow { motion.phase }.first { it == MotionPhase.SHOWN }; settled = true }
    val full = settled && ready != null
    val entrance = rememberEntityDataEntrance(full)
    val reveal = Modifier.pageReveal(entrance)
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val wide = maxWidth >= 840.dp
      val content: LazyListScope.() -> Unit = {
        if (cover.isNotBlank()) item(key = "cover") {
          val corner = with(LocalDensity.current) { FeatureCorner.toPx() }
          Box(Modifier.padding(bottom = 20.dp).fillMaxWidth().aspectRatio(16f / 9f).sharedArtworkTarget(art, corner).clip(RoundedCornerShape(FeatureCorner))) { SharpCover(cover) }
        }
        item(key = "head") { Head(ready?.article ?: route.item) }
        if (full) article(ready!!, cover, reveal)
        else (state as? ArticleState.Failed)?.let { failed -> item(key = "failed") { MessagePane(failed.message, Modifier.appears().fillMaxWidth().height(260.dp), model::load) } }
      }
      val pane = if (full) rememberCommentModel(CommentSubject(ready!!.commentOid, ready.commentType, ready.article.authorMid)) else null
      if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.spacedBy(44.dp)) {
        Box(Modifier.weight(1.5f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
          LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), body, PaddingValues(top = top, bottom = bottom), content = content)
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { if (pane != null) CommentPane(pane, Modifier.fillMaxSize().then(reveal), comments, padding, route.comment) }
      } else {
        val inner = PaddingValues(20.dp, top, 20.dp, bottom)
        if (pane != null) CommentPane(pane, Modifier.fillMaxSize(), body, inner, route.comment, header = content)
        else LazyColumn(Modifier.fillMaxSize(), body, inner, content = content)
      }
    }
    FlyingPlaylistArtwork(art, cover, sharp = true)
  }
}

@Composable
private fun Head(item: ArticleItem) {
  Column(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) {
    Text(item.title, Modifier.fillMaxWidth(), style = EditorialTitle)
    Text(listOf(item.categoryName, formatPublished(item.publishedAt), if (item.viewCount > 0) "${formatCount(item.viewCount)}阅读" else "").filter { it.isNotBlank() }.joinToString("  ·  "),
      color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    if (item.authorMid > 0) UserRow(item.authorMid, item.authorName, item.authorFace, "", "article-author")
  }
}

private fun LazyListScope.article(detail: ArticleDetail, cover: String, reveal: Modifier) {
  // 不少专栏把封面又当第一张图放一遍，页首已经有了就不重复。
  val name = cover.substringAfterLast('/').substringBefore('@')
  val blocks = detail.blocks.let { if (name.isNotBlank() && (it.firstOrNull() as? ArticleBlock.Image)?.url?.contains(name) == true) it.drop(1) else it }
  val thumbs = ViewerThumbs()
  val images = blocks.filterIsInstance<ArticleBlock.Image>()
  val viewer = images.map { ViewerImage(it.url, it.width, it.height) }
  itemsIndexed(blocks, key = { index, _ -> "block$index" }, contentType = { _, block -> block::class }) { index, block ->
    Box(reveal.fillMaxWidth().padding(bottom = 18.dp)) { Block(block, viewer, images.indexOfFirst { it === block }, thumbs) }
  }
}

@Composable
private fun Block(block: ArticleBlock, images: List<ViewerImage>, index: Int, thumbs: ViewerThumbs) {
  val colors = MaterialTheme.colorScheme
  when (block) {
    is ArticleBlock.Text -> {
      val tokens = remember(block) { parseRichText(block.content, block.emotes, block.mentions) }
      when {
        block.heading -> RichText(tokens, Modifier.padding(top = 10.dp), MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        block.quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp)) {
          Box(Modifier.width(4.dp).fillMaxHeight().background(colors.onSurface.copy(alpha = .22f), CircleShape))
          RichText(tokens, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 29.sp), color = colors.onSurfaceVariant)
        }
        else -> RichText(tokens, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 31.sp))
      }
    }
    is ArticleBlock.Image -> {
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val ratio = if (block.width > 0 && block.height > 0) block.width / block.height.toFloat() else 16f / 9f
        ViewerThumb(images, index, thumbs, Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(.45f, 6f)), Corner.Card, width = 1280)
        if (block.caption.isNotBlank()) Text(block.caption, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
      }
    }
    is ArticleBlock.Code -> SelectionContainer {
      Text(block.content, Modifier.fillMaxWidth().soft(RoundedCornerShape(Corner.Card)).horizontalScroll(rememberScrollState()).padding(16.dp),
        style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
    }
    is ArticleBlock.Video -> LinkedVideo(rememberLinkedCard(block.bvid), rememberSourceKey("article-video", block.bvid))
    ArticleBlock.Divider -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(colors.onSurface.copy(alpha = .08f)))
  }
}
