package com.biliss.core.design

import androidx.compose.foundation.layout.size
import com.biliss.core.bili.RiskControlManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PagedState<T>(
  val items: List<T> = emptyList(),
  val refreshing: Boolean = false,
  val loadingMore: Boolean = false,
  val end: Boolean = false,
  val error: String? = null,
) {
  /** 首次加载还没有任何结果。 */
  val blank: Boolean
    get() = items.isEmpty() && !end && error == null
}

/** 有东西可看了：有内容、确定为空、或者出错了。左右换一份时等它为真再换。 */
val PagedState<*>.settled: Boolean
  get() = items.isNotEmpty() || end || error != null

/** 每种条件各留一份结果：换条件时旧的还在，看过的切回来不用重新等。太久没看的丢掉。 */
class LoaderShelf<C : Any, T>(private val make: (C) -> PagedLoader<*, T>) {
  private val kept = object : LinkedHashMap<C, PagedLoader<*, T>>(16, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<C, PagedLoader<*, T>>) = size > MostKept
  }

  operator fun get(condition: C): PagedLoader<*, T> = kept.getOrPut(condition) { make(condition).also { it.refresh() } }

  /** 同一份内容的另一个叫法。 */
  fun alias(from: C, to: C) {
    kept[from]?.let { kept[to] = it }
  }

  /** 除了 [but] 全部作废，下次用到再取。 */
  fun forget(but: C? = null) {
    kept.keys.retainAll { it == but }
  }

  val all: Collection<PagedLoader<*, T>>
    get() = kept.values.distinct()

  private companion object {
    const val MostKept = 16
  }
}

/** 一页结果；[next] 为 null 表示没有更多。 */
data class PageSlice<K, T>(val items: List<T>, val next: K?)

/**
 * 通用分页：刷新与续页互斥，新的刷新会取消旧请求，按 [id] 去重。
 * [load] 在 IO 线程执行。
 */
class PagedLoader<K, T>(
  private val scope: CoroutineScope,
  private val first: K,
  private val id: (T) -> Any,
  private val load: suspend (K) -> PageSlice<K, T>,
) {
  private val _state = MutableStateFlow(PagedState<T>())
  val state: StateFlow<PagedState<T>> = _state.asStateFlow()
  private var next: K? = first
  private var job: Job? = null

  init {
    scope.launch {
      RiskControlManager.passes.drop(1).collect { if (_state.value.error != null) { if (_state.value.items.isEmpty()) refresh() else loadMore() } }
    }
  }

  /** 看过的又切回来：先显示旧的，后台取一次新的；还没取过的不用管，本来就在取。 */
  fun renew() {
    if (state.value.items.isNotEmpty() && !state.value.refreshing) refresh()
  }

  /** 旧的一直留到新的取到为止；换条件用 [LoaderShelf] 各留一份，不清空。 */
  fun refresh() {
    job?.cancel()
    _state.update { PagedState(it.items, refreshing = true) }
    job = scope.launch {
      request(first) { slice ->
        next = slice.next
        _state.value = PagedState(slice.items.distinctBy(id), end = slice.next == null)
      }
    }
  }

  fun loadMore() {
    val key = next
    if (job?.isActive == true || key == null || _state.value.items.isEmpty()) return
    _state.update { it.copy(loadingMore = true, error = null) }
    job = scope.launch {
      request(key) { slice ->
        val merged = (_state.value.items + slice.items).distinctBy(id)
        // 接口说还有但整页都是重复内容时停止，防止无限请求。
        val stuck = slice.items.isNotEmpty() && merged.size == _state.value.items.size
        next = slice.next.takeUnless { stuck }
        _state.value = PagedState(merged, end = next == null)
      }
    }
  }

  fun edit(change: (List<T>) -> List<T>) = _state.update { it.copy(items = change(it.items)) }

  private suspend fun request(key: K, apply: (PageSlice<K, T>) -> Unit) {
    try {
      apply(withContext(Dispatchers.IO) { load(key) })
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      _state.update { it.copy(refreshing = false, loadingMore = false, error = e.userMessage()) }
    }
  }
}

/** 给用户看的错误说明；网络异常不暴露英文堆栈信息。 */
fun Throwable.userMessage(fallback: String = "加载失败，请稍后重试"): String =
  when (this) {
    is java.io.IOException -> "网络连接失败，请检查网络"
    else -> message?.takeIf { text -> text.any { it.code > 0x2E80 } } ?: fallback
  }
