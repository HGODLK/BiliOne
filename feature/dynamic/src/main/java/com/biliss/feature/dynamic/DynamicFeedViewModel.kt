package com.biliss.feature.dynamic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.BiliSpaceApi
import com.biliss.core.bili.HomeDynamicUploader
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** [mid] 为 0 表示全部关注。 */
data class DynamicFilter(val mid: Long = 0L, val videoOnly: Boolean = false)

private const val POLL_INTERVAL_MS = 5_000L

class DynamicFeedViewModel : ViewModel() {
  private val _filter = MutableStateFlow(DynamicFilter())
  val filter = _filter.asStateFlow()
  /** 每个 UP 主、每种类型各留一份，切回来就是刚才那份。 */
  private val shelf = LoaderShelf<DynamicFilter, SpaceDynamicItem> { filter ->
    PagedLoader(viewModelScope, "", SpaceDynamicItem::id) { offset: String ->
      // 筛选后整页可能为空，继续往后找几页，否则列表会停在这里。
      var page = fetch(filter, offset)
      repeat(5) { if (page.items.isEmpty() && page.hasMore && page.offset.isNotBlank()) page = fetch(filter, page.offset) }
      PageSlice(page.items, page.offset.takeIf { page.hasMore && it.isNotBlank() })
    }
  }
  fun feed(filter: DynamicFilter): PagedLoader<*, SpaceDynamicItem> = shelf[filter]

  /** 按头像排的先后；同一个人时“仅视频”在右边。 */
  fun side(from: DynamicFilter, to: DynamicFilter): Int {
    if (from.mid == to.mid) return if (to.videoOnly) 1 else -1
    fun place(mid: Long) = if (mid == 0L) -1 else uploaders.state.value.items.indexOfFirst { it.mid == mid }.let { if (it < 0) Int.MAX_VALUE / 2 else it }
    return place(to.mid) - place(from.mid)
  }

  fun back(filter: DynamicFilter) {
    _filter.value = filter
  }

  val uploaders = PagedLoader(viewModelScope, "", HomeDynamicUploader::mid) { offset: String ->
    BiliSpaceApi.getHomeDynamicUploaders(offset).let { PageSlice(it.items, it.offset.takeIf { next -> it.hasMore && next.isNotBlank() }) }
  }

  /** 已读的 UP 在本次停留期间保持原位，离开动态页后才采用服务端的新顺序。 */
  private var pendingOrder: List<HomeDynamicUploader>? = null

  init {
    uploaders.refresh()
  }

  fun refresh() {
    shelf[_filter.value].refresh()
    uploaders.refresh()
  }

  fun filterUploader(mid: Long) {
    if (_filter.value.mid == mid) return
    _filter.value = _filter.value.copy(mid = mid)
    uploaders.edit { list -> list.map { if (it.mid == mid) it.copy(hasUpdate = false) else it } }
  }

  fun filterVideo(videoOnly: Boolean) {
    if (_filter.value.videoOnly == videoOnly) return
    _filter.value = _filter.value.copy(videoOnly = videoOnly)
  }

  suspend fun poll() {
    while (true) {
      delay(POLL_INTERVAL_MS)
      val asked = _filter.value
      try {
        val (latest, order) = withContext(Dispatchers.IO) { fetch(asked, "").items to BiliSpaceApi.getHomeDynamicUploaders().items }
        if (asked != _filter.value || shelf[asked].state.value.refreshing) continue
        shelf[asked].edit { mergeLatest(it, latest) }
        pendingOrder = order
        val fresh = order.associateBy { it.mid }
        uploaders.edit { list ->
          val known = list.mapTo(HashSet()) { it.mid }
          order.filter { it.mid !in known } + list.map { old -> fresh[old.mid]?.copy(hasUpdate = fresh.getValue(old.mid).hasUpdate && old.mid != asked.mid) ?: old }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // 轮询失败不打扰用户，下一轮再试。
      }
    }
  }

  fun applyUploaderOrder() {
    val order = pendingOrder ?: return
    pendingOrder = null
    val listed = order.mapTo(HashSet()) { it.mid }
    uploaders.edit { list -> order + list.filter { it.mid !in listed } }
  }

  /** 单个 UP 的接口没有类型参数，在本地筛出视频。 */
  private fun fetch(filter: DynamicFilter, offset: String) =
    if (filter.mid == 0L) BiliSpaceApi.getHomeDynamics(offset, filter.videoOnly)
    else BiliSpaceApi.getHomeUploaderDynamics(filter.mid, offset).let { page ->
      if (filter.videoOnly) page.copy(items = page.items.filter { it.video != null }) else page
    }
}

/** 新动态插到最前，已有的只更新计数，顺序和位置不变。 */
internal fun mergeLatest(current: List<SpaceDynamicItem>, latest: List<SpaceDynamicItem>): List<SpaceDynamicItem> {
  if (current.isEmpty()) return latest
  val updates = latest.associateBy { it.id }
  val known = current.mapTo(HashSet()) { it.id }
  val merged = latest.filter { it.id !in known } + current.map { updates[it.id] ?: it }
  return if (merged == current) current else merged
}
