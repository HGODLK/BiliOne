package com.biliss.feature.dynamic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.HomeDynamicUploader
import com.biliss.core.design.Avatar
import com.biliss.core.design.CardGap
import com.biliss.core.design.Corner
import com.biliss.core.design.InkButton
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.MessagePane
import com.biliss.core.design.Pill
import com.biliss.core.design.PullRefresh
import com.biliss.core.design.SegmentStage
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.Spinner
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.requireStack
import kotlinx.coroutines.delay

/** 首页动态：手机顶部横排 UP，宽屏左侧竖排；每 5 秒检查一次新内容。 */
@Composable
fun DynamicFeed(gridState: LazyStaggeredGridState, padding: PaddingValues, active: Boolean) {
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  if (!user.isLogin) {
    SignInPane("登录后，关注的人发了什么都会在这里")
    return
  }
  val stack = requireStack()
  val model = viewModel(key = "dynamic/${user.mid}") { DynamicFeedViewModel() }
  val filter by model.filter.collectAsStateWithLifecycle()
  val segment = rememberSegment(filter, model::side, model::back, model::feed)
  val state = segment.state
  val entrance = rememberEntityDataEntrance(state.items.isNotEmpty())
  // 取得慢时在选中的头像上转一个小圈，不动别的。
  var slow by remember { mutableStateOf(false) }
  LaunchedEffect(segment.waiting) { slow = false; if (segment.waiting) { delay(400); slow = true } }
  val covered = stack.frames.isNotEmpty()
  val owner = LocalLifecycleOwner.current
  LaunchedEffect(active, covered, owner) {
    // 上层打开视频或详情时不改动列表，返回后再应用，避免来源卡片位移。
    if (active && !covered) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.poll() }
  }
  LaunchedEffect(active) { if (!active) model.applyUploaderOrder() }
  val loadMore by rememberUpdatedState(segment.loader::loadMore)
  LaunchedEffect(gridState, state.items.size) {
    snapshotFlow { (gridState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: 0) >= gridState.layoutInfo.totalItemsCount - 5 }
      .collect { if (it) loadMore() }
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 840.dp
    Row(Modifier.fillMaxSize()) {
      if (wide) UploaderColumn(model, filter, slow, padding, Modifier.width(232.dp).fillMaxHeight())
      SegmentStage(segment.switch, gridState, Modifier.weight(1f).fillMaxHeight()) { PullRefresh(state.refreshing && state.items.isNotEmpty(), model::refresh, Modifier.fillMaxSize(), padding.calculateTopPadding(), onRefreshed = { if (state.error == null) gridState.requestScrollToItem(0) }) {
        LazyVerticalStaggeredGrid(if (wide) StaggeredGridCells.Adaptive(330.dp) else StaggeredGridCells.Fixed(1), Modifier.fillMaxSize(), gridState,
          if (wide) PaddingValues(14.dp, padding.calculateTopPadding(), 32.dp, padding.calculateBottomPadding()) else padding,
          horizontalArrangement = Arrangement.spacedBy(CardGap), verticalItemSpacing = CardGap) {
          item(key = "filters", span = StaggeredGridItemSpan.FullLine) {
            Column(Modifier.segmentHeader(segment.switch), verticalArrangement = Arrangement.spacedBy(14.dp)) {
              if (!wide) UploaderRow(model, filter, slow)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("全部", !filter.videoOnly) { model.filterVideo(false) }
                Pill("仅视频", filter.videoOnly) { model.filterVideo(true) }
              }
            }
          }
          items(state.items, key = { it.id }, contentType = { if (it.video != null) "video" else "text" }) { DynamicCard(it, "home", Modifier.pageReveal(entrance)) }
          item(key = "footer", span = StaggeredGridItemSpan.FullLine) {
            val area = Modifier.fillMaxWidth().height(if (state.items.isEmpty()) 260.dp else 80.dp)
            when {
              state.error != null -> MessagePane(state.error.orEmpty(), area, if (state.items.isEmpty()) model::refresh else segment.loader::loadMore)
              state.items.isEmpty() && !state.end || state.loadingMore -> LoadingPane(area)
              state.items.isEmpty() -> MessagePane("还没有动态", area)
              else -> Box(area)
            }
          }
        }
      } }
    }
  }
}

/** 需要账号才能看的页面共用的空状态。 */
@Composable
fun SignInPane(message: String, modifier: Modifier = Modifier) {
  val stack = requireStack()
  Column(modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    InkButton("登录", { stack.openPlain(Route.Login) })
  }
}

@Composable
private fun UploaderRow(model: DynamicFeedViewModel, filter: DynamicFilter, slow: Boolean) {
  val uploaders by model.uploaders.state.collectAsStateWithLifecycle()
  val list = rememberLazyListState()
  LaunchedEffect(list, uploaders.items.size) {
    snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= uploaders.items.size - 4 }.collect { if (it) model.uploaders.loadMore() }
  }
  ShelfRow(state = list) {
    item(key = 0L) { UploaderChip(null, filter.mid == 0L, slow) { model.filterUploader(0) } }
    items(uploaders.items, key = { it.mid }) { up -> UploaderChip(up, filter.mid == up.mid, slow) { model.filterUploader(up.mid) } }
  }
}

@Composable
private fun UploaderChip(up: HomeDynamicUploader?, selected: Boolean, slow: Boolean, onClick: () -> Unit) {
  Column(Modifier.width(62.dp).pressable(onClick = onClick), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    UploaderFace(up, selected, 52, selected && slow)
    Text(up?.name ?: "全部", color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
      style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun UploaderColumn(model: DynamicFeedViewModel, filter: DynamicFilter, slow: Boolean, padding: PaddingValues, modifier: Modifier) {
  val uploaders by model.uploaders.state.collectAsStateWithLifecycle()
  val list = rememberLazyListState()
  LaunchedEffect(list, uploaders.items.size) {
    snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= uploaders.items.size - 4 }.collect { if (it) model.uploaders.loadMore() }
  }
  LazyColumn(modifier, list, PaddingValues(24.dp, padding.calculateTopPadding(), 10.dp, padding.calculateBottomPadding())) {
    items(listOf<HomeDynamicUploader?>(null) + uploaders.items, key = { it?.mid ?: 0L }) { up ->
      val selected = filter.mid == (up?.mid ?: 0L)
      Row(Modifier.fillMaxWidth().pressable(pressedScale = .97f) { model.filterUploader(up?.mid ?: 0L) }
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) .07f else 0f), RoundedCornerShape(Corner.Card)).padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        UploaderFace(up, false, 40, selected && slow)
        Text(up?.name ?: "全部动态", style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun UploaderFace(up: HomeDynamicUploader?, selected: Boolean, size: Int, busy: Boolean) {
  val colors = MaterialTheme.colorScheme
  Box(Modifier.size(size.dp).then(if (selected) Modifier.border(2.dp, colors.onSurface, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
    val inner = if (selected) (size - 8).dp else size.dp
    if (up == null) Box(Modifier.size(inner).background(colors.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
      Icon(Icons.Rounded.AllInclusive, null, Modifier.size(22.dp))
    } else {
      Avatar(up.face, inner)
      if (up.live) Text("直播", Modifier.align(Alignment.BottomCenter).background(colors.primary, CircleShape).padding(horizontal = 6.dp),
        color = colors.onPrimary, style = MaterialTheme.typography.labelSmall)
      else if (up.hasUpdate) Box(Modifier.align(Alignment.BottomEnd).size(12.dp).background(colors.background, CircleShape).padding(2.dp)
        .background(colors.primary, CircleShape))
    }
    if (busy) Box(Modifier.size(inner).appears().background(Color.Black.copy(alpha = .35f), CircleShape), contentAlignment = Alignment.Center) { Spinner(size = 18.dp, color = Color.White) }
  }
}
