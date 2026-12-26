package com.biliss.feature.bangumi

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiIndexItem
import com.biliss.core.bili.BangumiIndexOrder
import com.biliss.core.bili.BangumiIndexQuery
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.BiliSearchApi
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.InputField
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.PageEdge
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.PosterCells
import com.biliss.core.design.SegmentGrid
import com.biliss.core.design.SegmentRow
import com.biliss.core.design.anchored
import com.biliss.core.design.fullBleed
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.design.shelf
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.PosterCard
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.route
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** 一部作品，逛和搜共用。 */
data class IndexEntry(val id: String, val title: String, val cover: String, val note: String, val corner: String, val route: Route.Bangumi)

internal fun BangumiIndexItem.entry() = IndexEntry(stableId, title, coverUrl, indexShow.ifBlank { subtitle }, score.ifBlank { badge }, Route.Bangumi(seasonId, episodeId, title, coverUrl))

/** 眼前要看的条件：分类、筛选，和输的字。没输字就是逛全部。 */
data class IndexKey(val category: BangumiExploreCategory, val query: BangumiIndexQuery = BangumiIndexQuery(order = BiliBangumiApi.bangumiIndexDefaultOrder(category)), val word: String = "")

class BangumiSearchViewModel(category: BangumiExploreCategory) : ViewModel() {
  private val _wanted = MutableStateFlow(IndexKey(category))
  val wanted = _wanted.asStateFlow()
  private val _totals = MutableStateFlow(emptyMap<IndexKey, Int>())
  val totals = _totals.asStateFlow()

  /** 每种条件各留一份，换回来不用重新等。 */
  private val shelf = LoaderShelf<IndexKey, IndexEntry> { key ->
    PagedLoader(viewModelScope, 1, IndexEntry::id) { page: Int ->
      val found = if (key.word.isBlank()) BiliBangumiApi.getBangumiIndex(key.query, key.category, page).also { _totals.update { old -> old + (key to it.total) } }
        else BiliSearchApi.searchBangumiIndex(key.word, key.category, page)
      PageSlice(found.items.map { it.entry() }, (page + 1).takeIf { found.hasNext })
    }
  }

  fun loader(key: IndexKey) = shelf[key]

  fun change(key: IndexKey) {
    _wanted.value = key
  }

  /** 换分类：筛选各分类不一样，从头来；输的字留着。 */
  fun choose(category: BangumiExploreCategory) {
    if (category != _wanted.value.category) _wanted.value = IndexKey(category, word = _wanted.value.word)
  }
}

private fun side(from: IndexKey, to: IndexKey) = to.category.ordinal - from.category.ordinal

/** 番剧自己的搜索页：上面是返回和输入框，下面是分类、筛选和作品；没输字就是逛全部。 */
@Composable
fun BangumiSearchPage(route: Route.BangumiSearch) {
  val model = viewModel { BangumiSearchViewModel(route.category) }
  val wanted by model.wanted.collectAsStateWithLifecycle()
  val totals by model.totals.collectAsStateWithLifecycle()
  val grid = rememberLazyGridState()
  val keyboard = LocalSoftwareKeyboardController.current
  var text by rememberSaveable { mutableStateOf(wanted.word) }
  fun submit() {
    if (text.trim() != wanted.word) model.change(wanted.copy(word = text.trim()))
  }
  LaunchedEffect(text) {
    if (text.isNotBlank()) delay(SearchWait)
    submit()
  }
  val segment = rememberSegment(wanted, ::side, model::change, model::loader)
  val shown = segment.shown
  PageScaffold("番剧搜索", atTop = { !grid.canScrollBackward }, heading = {
    InputField(text, { text = it }, "搜番剧、电影和电视剧", Modifier.weight(1f).glass(CircleShape, GlassTone.BAR), lens = true, imeAction = ImeAction.Search, onSubmit = { keyboard?.hide(); submit() }, plain = true)
  }) { padding ->
    SegmentGrid(segment, PaddingValues(PageEdge, padding.calculateTopPadding() + Gap.S, PageEdge, padding.calculateBottomPadding()), IndexEntry::id, grid, PosterCells, if (shown.word.isBlank()) "没有符合条件的作品" else "没有找到相关作品", refreshable = false, header = {
      item(key = "categories", span = { GridItemSpan(maxLineSpan) }) {
        SegmentRow(BangumiExploreCategory.entries.map { it.label }, wanted.category.ordinal, { model.choose(BangumiExploreCategory.entries[it]) }, Modifier.segmentHeader(segment.switch).fullBleed(PageEdge), PageEdge)
      }
      // 等新分类的时候还显示旧分类的筛选，和下面的作品一起换。
      item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
        val key = if (shown.category == wanted.category) wanted else shown
        if (key.word.isBlank()) Filters(key, model::change) else Note("搜到的作品")
      }
      if (shown.word.isBlank()) item(key = "total", span = { GridItemSpan(maxLineSpan) }) { Note(totals[shown]?.takeIf { it > 0 }?.let { "共 $it 部" }.orEmpty()) }
    }) { PosterCard(it.title, it.cover, it.note, "index", it.route, corner = it.corner) }
  }
}

@Composable
private fun Note(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)

/** 停笔这么久才搜。 */
private const val SearchWait = 320L

@Composable
private fun Filters(key: IndexKey, change: (IndexKey) -> Unit) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  val year = remember { LocalDate.now().year }
  val query = key.query
  val row = rememberScrollState()
  Row(Modifier.fullBleed(PageEdge).shelf(row).horizontalScroll(row).padding(horizontal = PageEdge), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    @Composable fun Choice(text: String, active: Boolean, title: String, options: () -> List<MenuOption>) = Box(Modifier.anchored { at -> overlay.menu(title, at, options()) }
      .background(colors.onSurface.copy(alpha = if (active) .08f else 0f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp)) {
      Text(text, color = if (active) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
    }
    Choice(query.order.label, true, "排序") {
      BangumiIndexOrder.entries.map { MenuOption(it.label, selected = it == query.order) { change(key.copy(query = query.copy(order = it))) } } +
        MenuOption(if (query.sortDescending) "改为从低到高" else "改为从高到低") { change(key.copy(query = query.copy(sortDescending = !query.sortDescending))) }
    }
    filtersOf(key.category).forEach { filter ->
      val options = filter.options(key.category, year)
      val value = query.value(filter, key.category)
      Choice(if (value == "-1") filter.title else options.firstOrNull { it.second == value }?.first ?: filter.title, value != "-1", filter.title) {
        options.map { (label, choice) -> MenuOption(label, selected = choice == value) { change(key.copy(query = query.with(filter, key.category, choice))) } }
      }
    }
    val plain = IndexKey(key.category)
    if (key != plain) Text("重置", Modifier.pressable { change(plain) }.padding(horizontal = 12.dp, vertical = 8.dp), color = colors.primary, style = MaterialTheme.typography.titleSmall)
  }
}
