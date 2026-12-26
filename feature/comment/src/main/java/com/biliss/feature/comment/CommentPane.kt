package com.biliss.feature.comment

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.CommentItem
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.bili.CommentSort
import com.biliss.core.design.GlassScene
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PagedState
import com.biliss.core.design.SegmentStage
import com.biliss.core.design.formatCount
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import kotlin.coroutines.resume
import kotlinx.coroutines.launch

@Composable
fun rememberCommentModel(subject: CommentSubject): CommentViewModel =
  viewModel(key = "comments/${subject.type}/${subject.oid}") { CommentViewModel(subject) }

/**
 * 完整评论区：列表、排序、悬浮输入条和楼中楼。[header] 放在评论之前，与评论一起滚动，
 * 视频简介、专栏正文和动态正文都从这里接入。
 */
@Composable
fun CommentPane(
  model: CommentViewModel,
  modifier: Modifier = Modifier,
  listState: LazyListState = rememberLazyListState(),
  contentPadding: PaddingValues = PaddingValues(),
  target: CommentNavigationTarget? = null,
  onTime: ((Long) -> Unit)? = null,
  /** 评论自己的入场，正文已经在 [header] 里先到了的页面用。 */
  reveal: Modifier = Modifier,
  header: LazyListScope.() -> Unit = {},
) {
  val floor by model.floor.collectAsStateWithLifecycle()
  LaunchedEffect(target) { target?.let(model::openTarget) }
  val direction = LocalLayoutDirection.current
  val padding = PaddingValues(contentPadding.calculateStartPadding(direction), contentPadding.calculateTopPadding(),
    contentPadding.calculateEndPadding(direction), contentPadding.calculateBottomPadding() + 72.dp)
  val actions = rememberCommentActions(model)
  // 输入框和评论在同一块里，换标签、下拉、返回都跟着评论一起走。
  GlassScene(modifier, under = LocalGlassBackdrop.current, over = {
    CommentComposer(model, floor?.root, contentPadding.calculateBottomPadding() + 8.dp) { actions.resume(floor?.root) }
  }) {
    AnimatedContent(floor, Modifier.fillMaxSize(), contentKey = { it?.root?.rpid ?: 0L },
      transitionSpec = {
        val opening = targetState != null
        (fadeIn(motionTween(Pace.TOUCH)) + slideInHorizontally(motionTween()) { if (opening) it / 5 else -it / 8 }) togetherWith
          (fadeOut(motionTween(Pace.TOUCH)) + slideOutHorizontally(motionTween()) { if (opening) -it / 8 else it / 5 })
      }, label = "floor") { shown ->
      if (shown == null) CommentList(model, listState, padding, onTime, reveal, header) else FloorList(model, shown, padding, onTime)
    }
  }
  if (floor != null) BackHandler(onBack = model::closeFloor)
}

@Composable
private fun CommentList(model: CommentViewModel, listState: LazyListState, padding: PaddingValues,
  onTime: ((Long) -> Unit)?, reveal: Modifier, header: LazyListScope.() -> Unit) {
  val sort by model.sort.collectAsStateWithLifecycle()
  val segment = rememberSegment(sort, { from, to -> to.ordinal - from.ordinal }, model::changeSort, model::comments)
  val state = segment.state
  // 第一批评论到了整块淡进来，不是从转圈一下子换成列表。
  val arrived = rememberEntityDataEntrance(state.items.isNotEmpty())
  val actions = rememberCommentActions(model)
  val scope = rememberCoroutineScope()
  LoadMoreEffect(listState, state.items.size, segment.loader::loadMore)
  // 刚发出去的那条在最上面，翻远了就回到它那里再展开。
  val written = model.written.takeIf { id -> state.items.firstOrNull()?.rpid == id }
  LaunchedEffect(written) {
    if (written == null) return@LaunchedEffect
    val info = listState.layoutInfo
    if (info.visibleItemsInfo.none { it.key == "comment-head" }) listState.animateScrollToItem((info.totalItemsCount - state.items.size - 2).coerceAtLeast(0))
  }
  // 排序那行以上是正文，换排序时不动。
  SegmentStage(segment.switch, listState, Modifier.fillMaxSize(), { (listState.layoutInfo.totalItemsCount - state.items.size - 2).coerceAtLeast(0) }) { LazyColumn(Modifier.fillMaxSize(), listState, padding) {
    header()
    item(key = "comment-head") {
      Row(reveal.segmentHeader(segment.switch).fillMaxWidth().padding(top = 2.dp), Arrangement.spacedBy(18.dp)) {
          CommentSort.entries.forEach { option ->
            Text(option.label, Modifier.pressable { model.changeSort(option) }.padding(vertical = 6.dp),
              color = if (option == sort) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f),
              fontWeight = if (option == sort) FontWeight.Bold else FontWeight.Medium, style = MaterialTheme.typography.labelMedium)
          }
      }
    }
    items(state.items, key = { it.rpid }, contentType = { "comment" }) { item ->
      Box(reveal.pageReveal(arrived)) { Arrive(item.rpid == model.written, model::settled) { CommentRow(item, model.subject.ownerMid, "comment", onFold = { scope.launch { listState.keepStart(item.rpid) } }, onReply = { actions.reply(item, null) },
        onReplies = { model.openFloor(item) }, onLike = { actions.like(item) }, onMenu = { actions.menu(item, null, it) }, onTime = onTime) } }
    }
    pagedFooter(state, segment.loader::loadMore) { segment.loader.refresh() }
  } }
}

@Composable
private fun FloorList(model: CommentViewModel, floor: CommentFloor, padding: PaddingValues, onTime: ((Long) -> Unit)?) {
  val state by floor.replies.state.collectAsStateWithLifecycle()
  val actions = rememberCommentActions(model)
  val list = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val entrance = rememberEntityDataEntrance(state.items.isNotEmpty())
  LoadMoreEffect(list, state.items.size, floor.replies::loadMore)
  LaunchedEffect(state.items.size) {
    // 目标回复可能在后面几页，逐页加载直到找到。
    if (floor.targetRpid <= 0L || floor.targetRpid == floor.root.rpid || state.items.isEmpty()) return@LaunchedEffect
    val index = state.items.indexOfFirst { it.rpid == floor.targetRpid }
    if (index >= 0) list.animateScrollToItem(index + 2) else floor.replies.loadMore()
  }
  LaunchedEffect(model.written) { if (model.written != 0L && state.items.lastOrNull()?.rpid == model.written) list.animateScrollToItem(state.items.size + 1) }
  LazyColumn(Modifier.fillMaxSize(), list, padding) {
    item(key = "floor-head") {
      Row(Modifier.pressable(onClick = model::closeFloor).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回评论")
        Text("${formatCount(floor.root.replyCount)} 条回复", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      }
    }
    item(key = "root") {
      CommentRow(floor.root, model.subject.ownerMid, "floor", onReply = { actions.reply(floor.root, null) }, onReplies = null,
        onLike = { actions.like(floor.root) }, onMenu = { actions.menu(floor.root, null, it) }, onTime = onTime)
    }
    items(state.items, key = { it.rpid }, contentType = { "comment" }) { item ->
      Arrive(item.rpid == model.written, model::settled) { CommentRow(item, model.subject.ownerMid, "floor", Modifier.pageReveal(entrance).padding(start = 18.dp), highlighted = item.rpid == floor.targetRpid,
        onFold = { scope.launch { list.keepStart(item.rpid) } }, onReply = { actions.reply(floor.root, item) }, onReplies = null, onLike = { actions.like(item) },
        onMenu = { actions.menu(floor.root, item, it) }, onTime = onTime) }
    }
    pagedFooter(state, floor.replies::loadMore) { floor.replies.refresh() }
  }
}

/** 自己刚发的那条从零高度展开，其余照常。 */
@Composable
private fun Arrive(fresh: Boolean, onDone: () -> Unit, content: @Composable () -> Unit) {
  val state = remember { MutableTransitionState(!fresh) }.apply { targetState = true }
  LaunchedEffect(state.isIdle) { if (fresh && state.isIdle && state.currentState) onDone() }
  AnimatedVisibility(state, enter = expandVertically(motionTween(), Alignment.Top) + fadeIn(motionTween(Pace.PART, 80))) { content() }
}

private class CommentActions(
  /** 回复 root 楼里的 parent；都为空时发主评论。 */
  val reply: (root: CommentItem?, parent: CommentItem?) -> Unit,
  /** 点输入条：目标没变就续写草稿。 */
  val resume: (root: CommentItem?) -> Unit,
  val like: (CommentItem) -> Unit,
  val menu: (root: CommentItem, item: CommentItem?, at: Rect) -> Unit,
)

@Composable
private fun rememberCommentActions(model: CommentViewModel): CommentActions {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  fun edit(root: CommentItem?, parent: CommentItem?) {
    if (!stack.requireLogin()) return
    val same = model.draft.root?.rpid == root?.rpid && (parent == null || model.draft.parent?.rpid == parent.rpid)
    if (!same) model.resetDraft(CommentDraft(root = root, parent = parent))
    model.editing = true
  }
  return CommentActions(
    reply = ::edit,
    resume = { edit(it, null) },
    like = { if (stack.requireLogin()) model.toggleLike(it, overlay::toast) },
    menu = { root, item, at ->
      val comment = item ?: root
      overlay.menu(null, at, buildList {
        add(MenuOption("回复", icon = Icons.AutoMirrored.Rounded.Reply) { edit(root, item) })
        add(MenuOption("复制", icon = Icons.Rounded.ContentCopy) {
          scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("评论", comment.content))) }
          overlay.toast("已复制")
        })
        if (model.canPin(comment)) add(MenuOption(if (comment.isPinned) "取消置顶" else "置顶", icon = Icons.Rounded.PushPin) {
          model.togglePinned(comment, overlay::toast)
        })
        if (model.canDelete(comment)) add(MenuOption("删除", icon = Icons.Rounded.DeleteOutline, destructive = true) {
          overlay.confirm("删除评论", "删除后无法恢复。", "删除", destructive = true) { model.delete(comment, overlay::toast) }
        })
      })
    },
  )
}

/** 收起一条长评论时，它的开头要是已经滚出屏幕，就跟着滑回这条，不会一下子跳到别的评论。 */
internal suspend fun LazyListState.keepStart(key: Any) {
  val at = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: return
  if (at < 0) animateScrollBy(at.toFloat(), motionTween())
}

/** 距离底部不足 6 条时续页；内容不满一屏时也会继续补。 */
@Composable
fun LoadMoreEffect(listState: LazyListState, count: Int, onLoadMore: () -> Unit) {
  val load by rememberUpdatedState(onLoadMore)
  LaunchedEffect(listState, count) {
    snapshotFlow {
      val info = listState.layoutInfo
      info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
    }.collect { if (it) load() }
  }
}

fun LazyListScope.pagedFooter(state: PagedState<*>, onMore: () -> Unit, onRetry: () -> Unit) {
  item(key = "paged-footer") {
    val area = Modifier.fillMaxWidth().height(if (state.items.isEmpty()) 200.dp else 88.dp)
    when {
      state.error != null -> MessagePane(state.error.orEmpty(), area, if (state.items.isEmpty()) onRetry else onMore)
      state.refreshing && state.items.isEmpty() || state.loadingMore -> LoadingPane(area)
      state.items.isEmpty() -> MessagePane("这里还没有内容", area)
      state.end -> MessagePane("没有更多了", area)
      else -> Box(area)
    }
  }
}
