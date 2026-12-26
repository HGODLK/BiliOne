package com.biliss.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.motion.rememberEntityDataEntrance

/** 按可用宽度决定列数：窄屏固定 [narrow] 列，宽屏每列不小于 [minimum]。 */
class FitCells(private val narrow: Int, private val minimum: Dp) : GridCells {
  override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
    val columns = fitColumns(availableSize.toDp().value, narrow, minimum.value)
    val free = availableSize - spacing * (columns - 1)
    return List(columns) { free / columns + if (it < free % columns) 1 else 0 }
  }

  override fun hashCode() = narrow * 31 + minimum.hashCode()
  override fun equals(other: Any?) = other is FitCells && other.narrow == narrow && other.minimum == minimum
}

internal fun fitColumns(width: Float, narrow: Int, minimum: Float): Int =
  if (width < 560f) narrow else (width / minimum).toInt().coerceAtLeast(narrow)

/** 卡片有自己的渐变底，横竖留一样的缝。 */
val CardGap = Gap.M
val CardRowGap = Gap.M
val CardCells = FitCells(2, 224.dp)
val PosterCells = FitCells(3, 158.dp)
val RowCells = FitCells(1, 380.dp)

private const val PagedFooter = "paged-footer"

/** 全应用统一的分页网格：续页、下拉刷新、空态和出错重试都在这里。 */
@Composable
fun <T : Any> PagedGrid(
  loader: PagedLoader<*, T>,
  padding: PaddingValues,
  key: (T) -> Any,
  modifier: Modifier = Modifier,
  grid: LazyGridState = rememberLazyGridState(),
  cells: GridCells = CardCells,
  gap: Dp = CardGap,
  rowGap: Dp = CardRowGap,
  empty: String = "这里还没有内容",
  refreshable: Boolean = true,
  /** 页面还在展开时先只排 [header]，列表等落位再挂。 */
  ready: Boolean = true,
  span: (T) -> Boolean = { false },
  header: LazyGridScope.() -> Unit = {},
  item: @Composable (T) -> Unit,
) {
  val state by key(loader) { loader.state.collectAsStateWithLifecycle() }
  val current by rememberUpdatedState(state)
  val entrance = rememberEntityDataEntrance(state.items.isNotEmpty())
  LaunchedEffect(loader) { if (loader.state.value.blank && !loader.state.value.refreshing) loader.refresh() }
  LaunchedEffect(grid, loader) {
    // 总数一起观察：首屏不满一屏时，新数据到了也要继续补。
    snapshotFlow {
      val info = grid.layoutInfo
      ((info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 8) to current.items.size
    }.collect { (near, _) -> if (near && current.error == null) loader.loadMore() }
  }
  // 首批数据插在“加载中”前面，不管它的话列表会守着“加载中”停到最底下。
  val filled = remember(loader) { booleanArrayOf(state.items.isNotEmpty()) }
  SideEffect {
    if (state.items.isNotEmpty() && !filled[0] && grid.layoutInfo.visibleItemsInfo.firstOrNull()?.key == PagedFooter) grid.requestScrollToItem(0)
    filled[0] = state.items.isNotEmpty()
  }
  val shown = state.items
  key(loader) { KeepPlace(grid, shown, key) }
  val body: @Composable () -> Unit = {
    LazyVerticalGrid(cells, Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(rowGap)) {
      header()
      if (!ready) return@LazyVerticalGrid
      items(shown, key, span = { GridItemSpan(if (span(it)) maxLineSpan else 1) }, contentType = { it::class }) {
        Box(sortable().graphicsLayer { alpha = entrance() }, propagateMinConstraints = true) { item(it) }
      }
      item(key = PagedFooter, span = { GridItemSpan(maxLineSpan) }) {
        val area = Modifier.fillMaxWidth().height(if (state.items.isEmpty()) 260.dp else 72.dp)
        when {
          state.error != null -> MessagePane(state.error.orEmpty(), if (state.items.isEmpty()) area else area.height(120.dp)) {
            if (state.items.isEmpty()) loader.refresh() else loader.loadMore()
          }
          state.items.isEmpty() && state.end -> MessagePane(empty, area)
          state.items.isEmpty() || state.loadingMore -> LoadingPane(area)
        }
      }
    }
  }
  if (refreshable) PullRefresh(state.refreshing && state.items.isNotEmpty(), { loader.refresh() }, modifier.fillMaxSize(), padding.calculateTopPadding(), onRefreshed = { if (state.error == null) grid.requestScrollToItem(0) }) { body() }
  else Box(modifier.fillMaxSize()) { body() }
}

/** 顶部的模块晚到时，列表会守着原来第一项，把新来的顶到屏幕外；只要还停在最上面，就跟着露出来。 */
@Composable
fun StayAtTop(grid: LazyGridState, vararg arrivals: Any?) = DisposableEffect(*arrivals) {
  if (grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0) grid.requestScrollToItem(0)
  onDispose { }
}
