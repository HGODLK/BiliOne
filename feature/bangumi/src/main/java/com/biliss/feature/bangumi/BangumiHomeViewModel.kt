package com.biliss.feature.bangumi

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiExplorePage
import com.biliss.core.bili.BangumiIndexQuery
import com.biliss.core.bili.BangumiTimetableDay
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.design.movedToFront
import com.biliss.core.design.refreshed
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一个频道的内容；[genres] 只有电影有，滚到那一排才取。 */
data class ChannelState(
  val page: BangumiExplorePage? = null,
  val timetable: List<BangumiTimetableDay> = emptyList(),
  val genres: Map<String, List<IndexEntry>> = emptyMap(),
  val error: String? = null,
  val refreshing: Boolean = false,
)

data class BangumiHomeState(
  val featured: List<CoverItem> = emptyList(),
  /** 番剧和国创放在一起，看过的按时间在前；频道页各取自己的。 */
  val watching: List<SpaceContentCard> = emptyList(),
  /** 每部更新到第几话。 */
  val latest: Map<Long, String> = emptyMap(),
  val channels: Map<BangumiExploreCategory, ChannelState> = emptyMap(),
  val error: String? = null,
) {
  fun watching(category: BangumiExploreCategory): List<SpaceContentCard> =
    BiliBangumiApi.bangumiSeasonType(category)?.let { type -> watching.filter { it.seasonType == type } }.orEmpty()
}

class BangumiHomeViewModel(private val mid: Long, context: Context) : ViewModel() {
  private val _state = MutableStateFlow(BangumiHomeState())
  val state = _state.asStateFlow()
  private val app = context.applicationContext
  private val requested = mutableSetOf<String>()
  private var pinned = emptyList<Any>()

  private var renewed = 0L

  /** 每次进番剧页：换上手里最新的本期推荐。今天的还没有就在背后取好，等下次进来再换。 */
  fun enter() {
    viewModelScope.launch {
      val now = Featured.stored(app)
      if (now != null) _state.update { it.copy(featured = now.items, error = null) }
      try {
        val today = Featured.today(app)
        if (now == null) _state.update { it.copy(featured = today.items, error = null) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (now == null) _state.update { it.copy(error = e.userMessage("加载失败")) }
      }
    }
  }

  /** 打开番剧页、封面盖回来时在背后更新频道，旧内容留着，到了直接换上。刚更新过就不再取。 */
  fun renew(category: BangumiExploreCategory) {
    val now = System.nanoTime() / 1_000_000
    if (renewed != 0L && now - renewed < 30_000) return
    renewed = now
    refreshWatching()
    if (_state.value.channels[category]?.page != null) open(category, force = true)
  }

  /** 从“正在追”点开又收回来的，先挪到最前面，再去取看到第几话。 */
  fun watched(ids: List<String>) {
    pinned = ids
    _state.update { it.copy(watching = movedToFront(it.watching, ids, SpaceContentCard::id)) }
  }

  fun refreshWatching() {
    if (mid <= 0L) return
    viewModelScope.launch {
      val history = quiet { BiliBangumiApi.getBangumiWatchingHistoryPage(BangumiExploreCategory.ANIME) }?.cards.orEmpty()
      val followed = quiet { BiliBangumiApi.getSpaceBangumi(mid, 1, 1) }?.cards.orEmpty()
      if (history.isEmpty() && followed.isEmpty()) return@launch
      _state.update { it.copy(latest = followed.filter { card -> card.seasonId > 0 && (card.subtitle.startsWith("更新") || card.subtitle.startsWith("全")) }.associate { card -> card.seasonId to card.subtitle }) }
      publish(history, followed)
      // 历史里国创常被报成番剧，查清楚再归到自己的频道。
      val doubtful = history.filter { card -> card.seasonType == 1 && card.seasonId > 0 && followed.none { it.seasonId == card.seasonId } }.distinctBy { it.seasonId }.take(12)
      val real = quiet { doubtful.associate { it.seasonId to runCatching { BiliBangumiApi.getAuthoritativePgcSeasonType(it.seasonId) }.getOrDefault(0) } }.orEmpty().filterValues { it == 4 }
      if (real.isNotEmpty()) publish(history.map { if (it.seasonId in real) it.copy(seasonType = 4) else it }, followed)
      pinned = emptyList()
    }
  }

  private fun publish(history: List<SpaceContentCard>, followed: List<SpaceContentCard>) {
    val merged = listOf(1, 4).flatMap { BiliBangumiApi.mergeBangumiWatchingCards(followed, history, it) }.sortedByDescending { it.lastViewedAt }.distinctBy { if (it.seasonId > 0) "${it.seasonId}" else it.id }
    _state.update { it.copy(watching = refreshed(it.watching, merged, pinned, SpaceContentCard::id)) }
  }

  private fun change(category: BangumiExploreCategory, block: (ChannelState) -> ChannelState) =
    _state.update { it.copy(channels = it.channels + (category to block(it.channels[category] ?: ChannelState()))) }

  /** 第一次翻到这个频道才取，之后留着。 */
  fun open(category: BangumiExploreCategory, force: Boolean = false) {
    val now = _state.value.channels[category]
    if (now != null && (now.refreshing || now.page != null) && !force) return
    change(category) { it.copy(refreshing = true, error = null) }
    viewModelScope.launch {
      try {
        val page = withContext(Dispatchers.IO) { BiliBangumiApi.getBangumiExplorePage(category) }
        change(category) { it.copy(page = page, refreshing = false) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        change(category) { it.copy(refreshing = false, error = e.userMessage("加载失败")) }
      }
    }
    if (BiliBangumiApi.bangumiSeasonType(category) != null) viewModelScope.launch {
      quiet { BiliBangumiApi.getBangumiTimetable(category) }?.takeIf { days -> days.any { it.episodes.isNotEmpty() } }?.let { days -> change(category) { it.copy(timetable = days) } }
      if (force) refreshWatching()
    }
  }

  /** 电影按类型的一排，用索引筛出来，按播放量排。 */
  fun genre(category: BangumiExploreCategory, style: String) {
    if (_state.value.channels[category]?.genres?.containsKey(style) == true || !requested.add("$category/$style")) return
    viewModelScope.launch {
      val found = quiet { BiliBangumiApi.getBangumiIndex(BangumiIndexQuery(styleId = style, order = BiliBangumiApi.bangumiIndexDefaultOrder(category)), category, 1) }
      if (found == null) requested -= "$category/$style" else change(category) { it.copy(genres = it.genres + (style to found.items.map { item -> item.entry() })) }
    }
  }
}

internal suspend fun <T> quiet(block: () -> T): T? = try {
  withContext(Dispatchers.IO) { block() }
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
}
