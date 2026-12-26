package com.biliss.core.danmaku

import com.biliss.core.bili.BiliDanmakuApi
import com.biliss.core.bili.DanmakuItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private const val SEGMENT_MS = 6 * 60 * 1000L

/** 点播弹幕按 6 分钟分段，只常驻当前段和前后各一段；跳转时先取当前段。 */
class DanmakuWindow(
  private val cid: Long,
  private val durationMs: Long,
  private val load: (cid: Long, segment: Int) -> List<DanmakuItem> = BiliDanmakuApi::getDanmakuSegment,
) {
  private val remote = MutableStateFlow<Map<Int, List<DanmakuItem>>>(emptyMap())
  private val local = MutableStateFlow<List<DanmakuItem>>(emptyList())
  private val _items = MutableStateFlow<List<DanmakuItem>>(emptyList())
  val items: StateFlow<List<DanmakuItem>> = _items.asStateFlow()

  /** 自己刚发送的弹幕立即显示，不受屏蔽等级影响。 */
  fun addLocal(item: DanmakuItem) {
    local.value += item
  }

  suspend fun run(blockLevel: Int, position: () -> Long): Unit = coroutineScope {
    val merge = async {
      combine(remote, local) { segments, own ->
        val kept = segments.toSortedMap().values.flatMap { filterByBlockLevel(it, blockLevel) }
        (kept + own).distinctBy(DanmakuItem::identity).sortedBy(DanmakuItem::timeMs)
      }.collect { _items.value = it }
    }
    flow {
      while (true) {
        emit(danmakuSegmentAt(position(), durationMs))
        delay(250)
      }
    }.distinctUntilChanged().collectLatest { center ->
      val window = danmakuSegmentsAround(center, durationMs)
      remote.value = remote.value.filterKeys(window::contains)
      fetch(center)
      window.filter { it != center }.map { async { fetch(it) } }.awaitAll()
    }
    merge.cancel()
  }

  private suspend fun fetch(segment: Int) {
    if (segment in remote.value) return
    val loaded = try {
      withContext(Dispatchers.IO) { load(cid, segment) }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // 弹幕失败不影响播放；重新进入这一段时会再试。
      return
    }
    remote.value += segment to loaded
  }
}

fun danmakuSegmentAt(positionMs: Long, durationMs: Long): Int {
  val last = if (durationMs > 0L) ((durationMs + SEGMENT_MS - 1) / SEGMENT_MS).toInt().coerceAtLeast(1) else 120
  return (positionMs.coerceAtLeast(0L) / SEGMENT_MS + 1).coerceAtMost(last.toLong()).toInt()
}

internal fun danmakuSegmentsAround(center: Int, durationMs: Long): IntRange {
  val last = if (durationMs > 0L) ((durationMs + SEGMENT_MS - 1) / SEGMENT_MS).toInt().coerceAtLeast(1) else center + 1
  return (center - 1).coerceAtLeast(1)..(center + 1).coerceAtMost(last)
}

/** 屏蔽等级 1–5：稳定排序后每五条保留 5/4/3/2/1 条，不读服务端权重。 */
internal fun filterByBlockLevel(segment: List<DanmakuItem>, level: Int): List<DanmakuItem> {
  val keep = 6 - level.coerceIn(1, 5)
  if (keep == 5) return segment
  return segment.sortedWith(compareBy<DanmakuItem> { it.timeMs }.thenBy { it.sourceId.orEmpty() })
    .filterIndexed { index, item -> item.isLocal || index % 5 < keep }
}

private fun DanmakuItem.identity(): String =
  sourceId?.takeIf(String::isNotBlank) ?: "$timeMs|$type|$fontSize|$color|$content|$isLocal"
