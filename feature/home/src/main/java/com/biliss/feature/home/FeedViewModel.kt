package com.biliss.feature.home

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.BiliFeedApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.PagedState
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 推荐流：刷新结果排到最前并保留旧内容，这一点与普通分页不同。 */
class FeedViewModel(
  private val fetch: (page: Int) -> List<FeedCard> = { BiliFeedApi.getPersonalizedFeed(it.toLong()).cards },
  /** 用户说过不想看的 UP 主；已经在列表里的先变暗，刷新时才移走。 */
  private val hidden: () -> Set<Long> = { emptySet() },
) : ViewModel() {
  private val _state = MutableStateFlow(PagedState<FeedCard>())
  val state: StateFlow<PagedState<FeedCard>> = _state.asStateFlow()

  /** 已标记不感兴趣、尚可撤销的视频；刷新时移除。 */
  val dismissed = mutableStateListOf<Long>()
  private var page = 1
  private var job: Job? = null

  init {
    refresh()
  }

  fun refresh() {
    job?.cancel()
    _state.update { it.copy(refreshing = true, loadingMore = false, error = null) }
    job = viewModelScope.launch {
      request { cards ->
        val gone = dismissed.toSet()
        val uploaders = hidden()
        _state.value = PagedState(mergeUnique(cards, _state.value.items).filterNot { it.aid in gone || it.uploaderMid in uploaders })
      }
    }
  }

  fun loadMore() {
    val current = _state.value
    if (job?.isActive == true || current.end || current.items.isEmpty()) return
    _state.update { it.copy(loadingMore = true, error = null) }
    job = viewModelScope.launch {
      request { cards ->
        val merged = mergeUnique(current.items, cards)
        val uploaders = hidden()
        val known = current.items.mapTo(HashSet()) { it.aid }
        _state.value = PagedState(merged.filter { it.aid in known || it.uploaderMid !in uploaders }, end = merged.size == current.items.size)
      }
    }
  }

  private suspend fun request(apply: (List<FeedCard>) -> Unit) {
    try {
      val cards = withContext(Dispatchers.IO) { fetch(page) }
      page++
      apply(cards)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      _state.update { it.copy(refreshing = false, loadingMore = false, error = e.userMessage()) }
    }
  }
}

/** 保持顺序拼接并去重；接口跨页会重复返回同一个视频。 */
internal fun mergeUnique(first: List<FeedCard>, second: List<FeedCard>): List<FeedCard> {
  val seen = HashSet<Long>()
  return (first + second).filter { seen.add(it.aid) }
}
