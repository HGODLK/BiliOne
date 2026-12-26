package com.biliss.feature.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.biliss.core.design.Gap
import com.biliss.core.design.Unfold
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.BiliFeedApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.PopularPeriod
import com.biliss.core.design.ChoiceText
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.Pill
import com.biliss.core.design.SegmentStage
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.design.shelf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PopularBoard(val label: String) {
  ALL("综合热门"),
  WEEKLY("每周必看"),
  PRECIOUS("入站必刷"),
  RANKING("排行榜"),
  MUSIC("音乐榜"),
}

/** 排行榜分区，编号为接口的 rid。 */
private val RankAreas = listOf("全站" to 0, "国创" to 168, "动画" to 1, "游戏" to 4, "音乐" to 3, "舞蹈" to 129, "影视" to 181, "娱乐" to 5, "知识" to 36)
  .map { (name, rid) -> PopularPeriod(rid, name) }

/** [choices] 里排在最前面的是最新一期，没选过时就看它。 */
data class PopularSelection(val board: PopularBoard = PopularBoard.ALL, val choices: List<PopularPeriod> = emptyList(), val choice: Int = 0) {
  /** 同一份榜单的唯一叫法：期数晚一点才知道，最新一期前后都是它，不会取两遍。 */
  val key: PopularKey
    get() = PopularKey(board, choice.takeIf { it != choices.firstOrNull()?.id } ?: 0)
}

data class PopularKey(val board: PopularBoard, val choice: Int)

class PopularViewModel : ViewModel() {
  private val _selection = MutableStateFlow(PopularSelection())
  val selection = _selection.asStateFlow()
  private val periods = HashMap<PopularBoard, List<PopularPeriod>>()
  /** 每个榜单、每一期各留一份结果，来回切换不用重新等待。 */
  private val shelf = LoaderShelf<PopularKey, FeedCard> { (board, choice) ->
    PagedLoader(viewModelScope, 1, FeedCard::aid) { page: Int ->
      when (board) {
        PopularBoard.ALL -> BiliFeedApi.getPopularFeed(page).cards.let { PageSlice(it, (page + 1).takeIf { _ -> it.isNotEmpty() }) }
        PopularBoard.PRECIOUS -> PageSlice(BiliFeedApi.getPopularPrecious().cards, null)
        PopularBoard.RANKING -> PageSlice(BiliFeedApi.getPopularRanking(choice).cards, null)
        PopularBoard.WEEKLY -> PageSlice(BiliFeedApi.getPopularWeekly(choice.takeIf { it > 0 } ?: load(board).first().id).cards, null)
        PopularBoard.MUSIC -> PageSlice(BiliFeedApi.getPopularMusic(choice.takeIf { it > 0 } ?: load(board).first().id).cards, null)
      }
    }
  }

  fun loader(key: PopularKey): PagedLoader<*, FeedCard> = shelf[key]

  /** 新的在旧的哪一侧：先比榜单，同一个榜单比期数。 */
  fun side(from: PopularKey, to: PopularKey): Int {
    if (from.board != to.board) return to.board.ordinal - from.board.ordinal
    val order = choices(to.board).map { it.id }
    return order.indexOf(to.choice).coerceAtLeast(0) - order.indexOf(from.choice).coerceAtLeast(0)
  }

  fun choices(board: PopularBoard): List<PopularPeriod> = if (board == PopularBoard.RANKING) RankAreas else synchronized(periods) { periods[board] }.orEmpty()

  /** 没取到，退回原来那份。 */
  fun back(key: PopularKey) {
    val known = choices(key.board)
    _selection.value = PopularSelection(key.board, known, key.choice.takeIf { it > 0 } ?: known.firstOrNull()?.id ?: 0)
  }

  fun select(board: PopularBoard) {
    if (board == _selection.value.board) return
    val known = choices(board)
    _selection.value = PopularSelection(board, known, known.firstOrNull()?.id ?: 0)
    if (known.isNotEmpty() || (board != PopularBoard.WEEKLY && board != PopularBoard.MUSIC)) return
    viewModelScope.launch {
      try {
        val loaded = withContext(Dispatchers.IO) { load(board) }
        if (_selection.value.board == board) _selection.value = PopularSelection(board, loaded, loaded.firstOrNull()?.id ?: 0)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // 列表自身会显示同样的错误和重试入口。
      }
    }
  }

  fun choose(id: Int) {
    _selection.value = _selection.value.copy(choice = id)
  }

  private fun load(board: PopularBoard): List<PopularPeriod> = synchronized(periods) {
    periods[board] ?: (if (board == PopularBoard.WEEKLY) BiliFeedApi.getPopularWeeklyPeriods() else BiliFeedApi.getPopularMusicPeriods())
      .ifEmpty { throw IllegalStateException("暂时没有可用的期数") }.also { periods[board] = it }
  }
}

@Composable
internal fun PopularTab(gridState: LazyGridState, padding: PaddingValues) {
  val model = viewModel { PopularViewModel() }
  val selection by model.selection.collectAsStateWithLifecycle()
  val segment = rememberSegment(selection.key, model::side, model::back, model::loader)
  val shown = segment.shown.board
  val periods = if (selection.board == shown) selection.choices else remember(shown) { model.choices(shown) }
  // 收起时保留上一行供 Unfold 裁切。分类行始终是切换参照，不能把参照移到第二行。
  var previous by remember { mutableStateOf(emptyList<PopularPeriod>()) }
  if (periods.isNotEmpty()) SideEffect { previous = periods }
  val visible = periods.ifEmpty { previous }
  val chosen = if (selection.board == shown) selection.choice else segment.shown.choice
  SegmentStage(segment.switch, gridState, Modifier.fillMaxSize()) {
    VideoGrid("popular-$shown", segment.state, gridState, padding, { segment.loader.refresh() }, segment.loader::loadMore, ranked = shown != PopularBoard.WEEKLY,
      header = {
        item(key = "boards", span = { GridItemSpan(maxLineSpan) }) {
          Column(Modifier.fillMaxWidth().segmentHeader(segment.switch)) {
            Boards(selection.board, model, Modifier)
            Unfold(periods.isNotEmpty()) {
              Column(Modifier.fillMaxWidth().padding(top = Gap.S), Arrangement.spacedBy(Gap.S)) {
                val row = key(visible) { rememberLazyListState() }
                LazyRow(Modifier.shelf(row), row, horizontalArrangement = Arrangement.spacedBy(Gap.L)) {
                  items(visible, key = { it.id }) { period ->
                    ChoiceText(period.label, period.id == chosen) { if (periods.isNotEmpty()) model.choose(period.id) }
                  }
                }
                val subject = visible.firstOrNull { it.id == chosen }?.subject.orEmpty()
                if (subject.isNotBlank()) Text(subject, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
      })
  }
}

@Composable
private fun Boards(board: PopularBoard, model: PopularViewModel, modifier: Modifier) {
  val row = rememberScrollState()
  Row(modifier.fillMaxWidth().shelf(row).horizontalScroll(row), Arrangement.spacedBy(8.dp)) {
    PopularBoard.entries.forEach { Pill(it.label, it == board) { model.select(it) } }
  }
}
