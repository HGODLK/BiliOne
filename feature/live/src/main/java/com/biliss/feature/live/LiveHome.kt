package com.biliss.feature.live

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.live.BiliLiveApi
import com.biliss.core.bili.live.LiveAreaFilter
import com.biliss.core.bili.live.LiveAreaGroup
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.CardRowGap
import com.biliss.core.design.ChoiceText
import com.biliss.core.design.Gap
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.Pill
import com.biliss.core.design.PullRefresh
import com.biliss.core.design.SegmentStage
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.StayAtTop
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.design.shelf
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.playerui.Showcase
import com.biliss.core.playerui.ShowcaseItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiveHomeState(
  val featured: List<LiveSearchRoom> = emptyList(),
  val following: List<LiveSearchRoom> = emptyList(),
  val areas: List<LiveAreaGroup> = emptyList(),
  /** 为 null 表示全部分区。 */
  val area: LiveAreaFilter? = null,
) {
  val place: LiveArea
    get() = LiveArea(area?.parentAreaId ?: 0, area?.areaId ?: 0)
}

/** 都是 0 就是全部。 */
data class LiveArea(val parent: Int = 0, val child: Int = 0)

class LiveHomeViewModel : ViewModel() {
  private val _state = MutableStateFlow(LiveHomeState())
  val state = _state.asStateFlow()
  /** 每个分区各留一份。 */
  private val shelf = LoaderShelf<LiveArea, LiveSearchRoom> { area ->
    PagedLoader(viewModelScope, 1, LiveSearchRoom::roomId) { page: Int ->
      BiliLiveApi.getLiveRooms(area.parent, area.child, page).let { PageSlice(it.rooms, (page + 1).takeIf { _ -> it.hasMore }) }
    }
  }
  fun rooms(area: LiveArea): PagedLoader<*, LiveSearchRoom> = shelf[area]

  /** 先比大分区在页面上的先后，同一个大分区里比小分区。 */
  fun side(from: LiveArea, to: LiveArea): Int {
    val groups = _state.value.areas
    fun place(area: LiveArea) = groups.indexOfFirst { it.parent.parentAreaId == area.parent }
    if (from.parent != to.parent) return place(to) - place(from)
    val children = groups.getOrNull(place(to))?.children.orEmpty()
    fun child(area: LiveArea) = children.indexOfFirst { it.areaId == area.child }
    return child(to) - child(from)
  }

  /** 没取到，退回原来的分区。 */
  fun back(area: LiveArea) {
    val group = _state.value.areas.firstOrNull { it.parent.parentAreaId == area.parent }
    _state.update { it.copy(area = group?.children?.firstOrNull { child -> child.areaId == area.child } ?: group?.parent) }
  }

  init {
    refresh()
  }

  fun refresh() {
    shelf[_state.value.place].refresh()
    part({ BiliLiveApi.getHomeRecommendations() }) { value -> copy(featured = value) }
    part({ BiliLiveApi.getFollowedLiveRooms().rooms }) { value -> copy(following = value) }
    if (_state.value.areas.isEmpty()) part({ BiliLiveApi.getLiveAreaGroups() }) { value -> copy(areas = value) }
  }

  fun choose(area: LiveAreaFilter?) {
    _state.update { it.copy(area = area) }
  }

  /** 各板块互不影响，某一块失败时其余照常显示。 */
  private fun <T> part(load: () -> T, apply: LiveHomeState.(T) -> LiveHomeState) {
    viewModelScope.launch {
      try {
        val value = withContext(Dispatchers.IO) { load() }
        _state.update { it.apply(value) }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }
}

/** 首页直播：静音预览的主推直播间、我关注的、按分区浏览。 */
@Composable
fun LiveHome(grid: LazyGridState, padding: PaddingValues, active: Boolean) {
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val model = viewModel(key = "live/${user.mid}") { LiveHomeViewModel() }
  val state by model.state.collectAsStateWithLifecycle()
  val segment = rememberSegment(state.place, model::side, model::back, model::rooms)
  val rooms = segment.state
  LaunchedEffect(grid, rooms.items.size) {
    snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 8 }.collect { if (it) segment.loader.loadMore() }
  }
  val entrance = rememberEntityDataEntrance(rooms.items.isNotEmpty())
  val lead = listOf(state.featured, state.following).count { it.isNotEmpty() }
  SegmentStage(segment.switch, grid, Modifier.fillMaxSize(), { lead }) {
    PullRefresh(rooms.refreshing && rooms.items.isNotEmpty(), model::refresh, Modifier.fillMaxSize(), padding.calculateTopPadding(), onRefreshed = { if (rooms.error == null) grid.requestScrollToItem(0) }) {
      StayAtTop(grid, state.featured.isEmpty(), state.following.isEmpty())
      LazyVerticalGrid(CardCells, Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardRowGap)) {
        if (state.featured.isNotEmpty()) item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
          val onScreen = grid.firstVisibleItemIndex == 0
          Showcase(remember(state.featured) { state.featured.map(LiveSearchRoom::showcase) }, "live-featured", LocalConfiguration.current.screenWidthDp >= 600, active && onScreen, Modifier.appears())
        }
        if (state.following.isNotEmpty()) item(key = "following", span = { GridItemSpan(maxLineSpan) }) { Following(state.following, Modifier.appears()) }
        item(key = "areas", span = { GridItemSpan(maxLineSpan) }) { Areas(state, Modifier.segmentHeader(segment.switch), model::choose) }
        items(rooms.items, key = { it.roomId }, contentType = { "room" }) { Box(Modifier.pageReveal(entrance)) { LiveCard(it, "live-${segment.shown}") } }
        item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
          val area = Modifier.fillMaxWidth().height(if (rooms.items.isEmpty()) 240.dp else 72.dp)
          when {
            rooms.error != null -> MessagePane(rooms.error.orEmpty(), area) { if (rooms.items.isEmpty()) segment.loader.refresh() else segment.loader.loadMore() }
            rooms.items.isEmpty() && rooms.end -> MessagePane("这个分区现在没人开播", area)
            rooms.items.isEmpty() || rooms.loadingMore -> LoadingPane(area)
          }
        }
      }
    }
  }
}

private fun LiveSearchRoom.showcase() = ShowcaseItem(roomId.toString(), title, listOfNotNull(uname, areaName, watchedText).filter { it.isNotBlank() }.joinToString("  ·  "),
  picture, route(), faceUrl, "live:$roomId") { playLive(roomId) }

@Composable
private fun Following(rooms: List<LiveSearchRoom>, modifier: Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(Gap.M)) {
    Text("关注的人在播", style = MaterialTheme.typography.titleLarge)
    ShelfRow { items(rooms, key = { it.roomId }) { LiveCard(it, "live-following", Modifier.width(190.dp)) } }
  }
}

@Composable
private fun Areas(state: LiveHomeState, modifier: Modifier, onChoose: (LiveAreaFilter?) -> Unit) {
  val groups = rememberScrollState()
  val children = rememberLazyListState()
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap.M)) {
    Text("正在直播", style = MaterialTheme.typography.titleLarge)
    Row(Modifier.shelf(groups).horizontalScroll(groups), Arrangement.spacedBy(8.dp)) {
      Pill("全部", state.area == null) { onChoose(null) }
      state.areas.forEach { group -> Pill(group.parent.name, state.area?.parentAreaId == group.parent.parentAreaId) { onChoose(group.parent) } }
    }
    val group = state.areas.firstOrNull { it.parent.parentAreaId == state.area?.parentAreaId }
    if (group != null && group.children.isNotEmpty()) LazyRow(Modifier.shelf(children), children, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      item { ChoiceText("不限", state.area?.areaId == 0) { onChoose(group.parent) } }
      items(group.children, key = { it.stableId }) { child -> ChoiceText(child.name, state.area?.areaId == child.areaId) { onChoose(child) } }
    }
  }
}
