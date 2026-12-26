package com.biliss.core.danmaku

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.DanmakuMaskTimeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一块弹幕画面的内容与排版结果。点播用 [setTimeline] 整体替换，直播用 [append] 逐条追加。 */
@Stable
class DanmakuState internal constructor(private val context: Context, private val scope: CoroutineScope, internal val dp: Float) {
  internal var placed by mutableStateOf<List<PlacedDanmaku>>(emptyList())
    private set
  internal var layout by mutableStateOf<LaneLayout?>(null)
    private set
  internal var bitmaps by mutableStateOf(newBitmaps(1f))
    private set
  /** 贴图就绪后递增，暂停状态下也能补画。 */
  internal var revision by mutableIntStateOf(0)
    private set
  var style by mutableStateOf(DanmakuStyle())
    private set
  var mask by mutableStateOf<DanmakuMaskTimeline?>(null)

  /** 画面停着时刚发出去的那条，按自己的时间飞。 */
  internal var own by mutableStateOf<OwnFlight?>(null)
    private set

  /** 画面正走到的时间，换尺寸时据此知道哪些还在屏幕上。 */
  internal var now = 0L

  private var width = 0f
  private var height = 0f
  private var source: List<DanmakuItem> = emptyList()
  private var allocator: LaneAllocator? = null
  private var measurer = DanmakuMeasurer(dp, 1f)
  private var job: Job? = null

  fun updateStyle(next: DanmakuStyle) {
    if (next == style) return
    val previous = style
    style = next
    if (next.copy(opacity = previous.opacity, smartBlocking = previous.smartBlocking) != previous) relayout()
  }

  fun setTimeline(items: List<DanmakuItem>) {
    source = items
    relayout()
  }

  /** 直播追加：已在屏幕上的弹幕保持原轨道，过期的顺手清掉。 */
  fun append(items: List<DanmakuItem>) {
    if (items.isEmpty()) return
    val cutoff = items.last().timeMs - 30_000L
    source = source.filter { it.timeMs >= cutoff } + items
    val lanes = allocator ?: return relayout()
    placed = placed.filter { it.item.timeMs >= cutoff } + items.mapNotNull { lanes.place(it, measurer.measure(it)) }
  }

  /** 视频停着也让 [item] 从头飞到尾，飞完才返回。 */
  suspend fun flyAcross(item: DanmakuItem) {
    val lanes = LaneAllocator(layout ?: return)
    val flight = OwnFlight(lanes.place(item, measurer.measure(item)) ?: return)
    own = flight
    try {
      val start = withFrameNanos { it }
      while (flight.elapsedMs <= flight.placed.durationMs) withFrameNanos { flight.elapsedMs = (it - start) / 1e6 }
    } finally {
      if (own === flight) own = null
    }
  }

  fun clear() {
    job?.cancel()
    source = emptyList()
    placed = emptyList()
    allocator = null
    mask = null
  }

  /** 换尺寸之前的那一份，路上和新的交叉渐变，走完就丢。 */
  internal var former by mutableStateOf<DanmakuFrame?>(null)
    private set

  internal fun frame(): DanmakuFrame? = layout?.let { DanmakuFrame(it, placed, bitmaps, width, height, allocator, measurer) }

  /** 画面要变大变小了：先留住眼前这一份，同时按最终尺寸排好新的。 */
  internal fun change(width: Float, height: Float) {
    if (width == this.width && height == this.height) return
    val now = frame()
    val back = former?.takeIf { it.width == width && it.height == height && it.lanes != null }
    if (back == null) setViewport(width, height)
    else {
      // 半路掉头：刚才的旧样子正好是现在要回去的，原封不动地换回来，路上新来的补上。
      job?.cancel()
      this.width = width
      this.height = height
      layout = back.layout
      bitmaps = back.bitmaps
      allocator = back.lanes
      measurer = back.measurer
      val last = back.placed.lastOrNull()?.item?.timeMs ?: Long.MIN_VALUE
      val known = back.placed.mapTo(HashSet()) { it.item }
      placed = back.placed + placed.filter { it.item.timeMs >= last && it.item !in known }.mapNotNull { back.lanes!!.place(it.item, back.measurer.measure(it.item)) }
    }
    former = now
  }

  internal fun settle() { former = null }

  internal fun setViewport(width: Float, height: Float) {
    if (width == this.width && height == this.height || width <= 0f || height <= 0f) return
    this.width = width
    this.height = height
    relayout()
  }

  private fun relayout() {
    if (width <= 0f || height <= 0f) return
    val next = laneLayout(width, height, style, dp)
    val items = source
    val fontScale = style.fontScale * next.scale
    job?.cancel()
    job = scope.launch {
      val lanes = LaneAllocator(next)
      val before = placed.filter { it.activeAt(now) }
      val pictures = bitmaps
      val result = withContext(Dispatchers.Default) {
        val own = DanmakuMeasurer(dp, fontScale)
        val alive = before.associateBy { it.item }
        items.mapNotNull { item -> alive[item]?.let { old -> lanes.keep(old, own.measure(item))?.also { it.stale = pictures.ready(old) } } ?: if (item in alive) null else lanes.place(item, own.measure(item)) }
      }
      if (fontScale != bitmaps.fontScale) {
        measurer = DanmakuMeasurer(dp, fontScale)
        bitmaps = newBitmaps(fontScale)
      }
      allocator = lanes
      layout = next
      placed = result
      // 排版期间直播又来了新弹幕，补上差额。
      if (source !== items) append(source.takeLastWhile { it !== items.lastOrNull() })
    }
  }

  private fun newBitmaps(fontScale: Float) = DanmakuBitmaps(context, scope, dp, fontScale) { revision++ }
}

/** 按某个尺寸排好的一整份。 */
internal class DanmakuFrame(val layout: LaneLayout, val placed: List<PlacedDanmaku>, val bitmaps: DanmakuBitmaps,
  val width: Float, val height: Float, val lanes: LaneAllocator?, val measurer: DanmakuMeasurer)

@Stable
internal class OwnFlight(val placed: PlacedDanmaku) {
  var elapsedMs by mutableDoubleStateOf(0.0)
}

@Composable
fun rememberDanmakuState(): DanmakuState {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current.density
  return remember { DanmakuState(context, scope, density) }
}
