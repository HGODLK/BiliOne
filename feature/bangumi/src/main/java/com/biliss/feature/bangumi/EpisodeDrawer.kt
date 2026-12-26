package com.biliss.feature.bangumi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.design.Drawer
import com.biliss.core.design.PageSearch
import com.biliss.core.design.Pill
import com.biliss.core.design.ToneTheme
import com.biliss.core.design.rememberPageSearch
import com.biliss.core.design.rememberPlayerTone
import com.biliss.core.navigation.Route
import kotlinx.coroutines.launch

/**
 * 竖屏的全部选集。打开就停在正在放的那一集，点一集就播，抽屉留着。
 * 超过一百集的默认排成数字，上面一行分段只用来跳，滑到哪标到哪；右下角可以输集数或标题。
 */
@Composable
internal fun EpisodeDrawer(route: Route.Bangumi, state: BangumiUiState, model: BangumiViewModel, panes: BangumiPanes) {
  val season = state.season ?: return
  val playing = state.episode?.id ?: 0L
  val drawer = panes.drawer
  // 关上就忘掉滚到哪，下次重新停在当前集。
  val round = drawer.visible
  val numbers = panes.numbers(season)
  val grid = remember(round, season.seasonId, numbers) { LazyGridState(season.episodes.indexOfFirst { it.id == playing }.coerceAtLeast(0)) }
  val many = season.episodes.size > RangeSize
  val word = rememberPageSearch(wait = 0) { }
  LaunchedEffect(round) { if (!round) word.close() }
  val tone = rememberPlayerTone(route.coverUrl.ifBlank { season.coverUrl })
  Drawer(drawer, "选集", grid, wrap = { ToneTheme(tone, it) }, above = if (many) ({ PageSearch(word, "输集数或标题") }) else null, title = {
    Text("选集", style = MaterialTheme.typography.headlineSmall)
    Text("${season.episodes.size}", Modifier.padding(start = 8.dp).weight(1f), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), style = MaterialTheme.typography.headlineSmall)
    if (season.episodes.size > FewEpisodes) StyleSwitch(numbers) { panes.compact = !numbers }
  }) { padding ->
    val query = word.text.trim()
    if (query.isNotEmpty()) {
      val found = remember(season, query) { season.matching(query) }
      if (found.isEmpty()) Text("没有这一集", Modifier.align(Alignment.TopCenter).padding(top = 48.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
      EpisodeGrid(found, season, playing, false, rememberLazyGridState(), padding.typing(), model)
    } else Column {
      if (many) Ranges(season, remember(grid) { derivedStateOf { grid.showing(season.episodes.size) } }.value, Modifier.padding(bottom = 6.dp), PaddingValues(horizontal = 16.dp), grid)
      EpisodeGrid(season.episodes, season, playing, numbers, grid, padding, model)
    }
  }
}

/** 键盘和搜索框盖住的那一截也能滚出来。 */
@Composable
private fun PaddingValues.typing() = PaddingValues(16.dp, 0.dp, 16.dp, maxOf(calculateBottomPadding(), WindowInsets.ime.asPaddingValues().calculateBottomPadding()) + 72.dp)

@Composable
private fun EpisodeGrid(list: List<BangumiEpisode>, season: BangumiSeason, playing: Long, numbers: Boolean, grid: LazyGridState, padding: PaddingValues, model: BangumiViewModel) =
  LazyVerticalGrid(GridCells.Fixed(if (numbers) NumbersPerRow else 1), Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    items(list, key = { it.id }, contentType = { numbers }) {
      if (numbers) EpisodeNumber(it, season, it.id == playing) { model.play(it) } else EpisodeRow(it, season, it.id == playing) { model.play(it) }
    }
  }

/** 眼前是第几段：看屏幕中间那一集，滑到底时算最后一段。 */
private fun LazyGridState.showing(total: Int): Int {
  val items = layoutInfo.visibleItemsInfo
  if (items.isEmpty()) return firstVisibleItemIndex / RangeSize
  if (!canScrollForward) return (total - 1) / RangeSize
  return items[items.size / 2].index / RangeSize
}

/** 离得远先跳到附近，最后一小段滑过去。 */
private suspend fun LazyGridState.jump(to: Int) {
  val near = NumbersPerRow * 3
  if (firstVisibleItemIndex < to - near) scrollToItem(to - near) else if (firstVisibleItemIndex > to + near) scrollToItem(to + near)
  animateScrollToItem(to)
}

@Composable
private fun Ranges(season: BangumiSeason, current: Int, modifier: Modifier, padding: PaddingValues, grid: LazyGridState) {
  val scope = rememberCoroutineScope()
  val list = rememberLazyListState((current - 1).coerceAtLeast(0))
  LaunchedEffect(current) { list.animateScrollToItem((current - 1).coerceAtLeast(0)) }
  LazyRow(modifier.fillMaxWidth(), list, padding, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    items(season.episodes.pages()) { index ->
      Pill("${index * RangeSize + 1}-${minOf((index + 1) * RangeSize, season.episodes.size)}", index == current) { scope.launch { grid.jump(index * RangeSize) } }
    }
  }
}
