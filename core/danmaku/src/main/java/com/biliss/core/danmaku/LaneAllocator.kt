package com.biliss.core.danmaku

import android.graphics.Bitmap
import androidx.compose.ui.util.lerp
import com.biliss.core.bili.DanmakuItem

internal const val TYPE_BOTTOM = 4
internal const val TYPE_TOP = 5

/** 弹幕字号跟着画面走：以手机全屏为准，竖屏的小窗略小，平板全屏大三分之一。[short] 是画面短边的 dp。 */
internal fun stageScale(short: Float): Float =
  if (short <= 400f) lerp(.86f, 1f, ((short - 220f) / 180f).coerceIn(0f, 1f)) else lerp(1f, 1.33f, ((short - 400f) / 400f).coerceIn(0f, 1f))

/** 横穿画面要多久：平板全屏宽，走得久一点才跟得上。 */
internal fun crossingMs(width: Float): Float = lerp(6_000f, 8_000f, ((width - 900f) / 380f).coerceIn(0f, 1f))

internal const val FIXED_DURATION_MS = 4_000L
private const val MAX_DENSITY = 5

internal class DanmakuSize(val width: Float, val height: Float)

/** 已排好轨道的一条弹幕；位置只由播放时间决定，拖动进度后无需重排。 */
internal class PlacedDanmaku(val item: DanmakuItem, val lane: Int, val size: DanmakuSize, val durationMs: Long) {
  /** 换了尺寸、新贴图还没画好时先用原来那张。 */
  var stale: StaleBitmap? = null

  val fixed: Boolean
    get() = item.type == TYPE_TOP || item.type == TYPE_BOTTOM

  fun activeAt(positionMs: Long) = positionMs - item.timeMs in 0..durationMs

  // 老 BiliOne DanmakuOverlayView.kt 860–868 行。贴图已含基线，直接计算它的上沿。
  fun laneTop(step: Float, bottom: Float, fixedTop: Float): Float = when (item.type) {
    TYPE_TOP -> fixedTop + lane * step
    TYPE_BOTTOM -> bottom - (lane + 1) * step
    else -> lane * step
  }

  fun xAt(positionMs: Double, viewWidth: Float, scale: Float = 1f): Float {
    val width = size.width * scale
    if (fixed) return (viewWidth - width) / 2f
    val travelled = ((positionMs - item.timeMs) / durationMs * (viewWidth + width)).toFloat()
    val reverse = item.isBidirectional && item.content.hashCode() and 1 == 1
    return if (reverse) travelled - width else viewWidth - travelled
  }
}

internal class StaleBitmap(val bitmap: Bitmap, val fontScale: Float)

internal data class LaneLayout(
  val viewWidth: Float,
  val laneHeight: Float,
  val laneCount: Int,
  val density: Int,
  val speed: Float,
  /** 1dp 对应的像素。 */
  val dp: Float,
  /** 排版时画面对应的字号倍数和横穿时间。 */
  val scale: Float = 1f,
  val crossing: Float = 6_000f,
)

internal fun laneLayout(width: Float, height: Float, style: DanmakuStyle, dp: Float): LaneLayout {
  val scale = stageScale(minOf(width, height) / dp)
  val lane = (27f * dp * style.fontScale * scale).coerceAtLeast(1f)
  val count = (height * style.displayArea / lane).toInt().coerceAtLeast(1)
  return LaneLayout(width, lane, count, style.density.coerceIn(1, MAX_DENSITY), style.speed.coerceIn(.25f, 4f), dp, scale, crossingMs(width / dp))
}

/**
 * 按时间顺序逐条分配轨道。结果只取决于已放入的弹幕，因此直播可以一直往后追加，
 * 屏幕上已有的弹幕不会换行。
 */
internal class LaneAllocator(private val layout: LaneLayout) {
  private val scrolling = arrayOfNulls<PlacedDanmaku>(layout.laneCount)
  private val topFreeAt = LongArray(layout.laneCount)
  private val bottomFreeAt = LongArray(layout.laneCount)
  private val scrollDuration = (layout.crossing / layout.speed).toLong()

  /** 没有空轨道时返回 null，表示按密度设置丢弃；自己发的弹幕永远不丢。 */
  fun place(item: DanmakuItem, size: DanmakuSize): PlacedDanmaku? {
    val span = span(size)
    val starts = 0..layout.laneCount - span
    val force = item.isLocal || layout.density == MAX_DENSITY
    val freeAt = when (item.type) {
      TYPE_TOP -> topFreeAt
      TYPE_BOTTOM -> bottomFreeAt
      else -> null
    }
    val lane = if (freeAt != null) {
      starts.firstOrNull { start -> (start until start + span).all { freeAt[it] <= item.timeMs } }
        ?: starts.takeIf { force }?.minBy { start -> (start until start + span).maxOf { freeAt[it] } }
    } else {
      starts.firstOrNull { start -> (start until start + span).all { clear(scrolling[it], item, size) } }
        ?: starts.takeIf { force }?.minBy { start ->
          (start until start + span).maxOf { scrolling[it]?.item?.timeMs ?: Long.MIN_VALUE }
        }
    } ?: return null
    return occupy(PlacedDanmaku(item, lane, size, if (freeAt != null) FIXED_DURATION_MS else scrollDuration), span)
  }

  /** 换尺寸时已经在屏幕上的那些：留在原来那一行，按原来的快慢走完。行数变少放不下了才另找地方。 */
  fun keep(previous: PlacedDanmaku, size: DanmakuSize): PlacedDanmaku? {
    val span = span(size)
    if (previous.lane + span > layout.laneCount) return place(previous.item, size)
    return occupy(PlacedDanmaku(previous.item, previous.lane, size, previous.durationMs), span)
  }

  private fun span(size: DanmakuSize) = kotlin.math.ceil(size.height / layout.laneHeight - .15f).toInt().coerceIn(1, layout.laneCount)

  private fun occupy(placed: PlacedDanmaku, span: Int): PlacedDanmaku {
    val item = placed.item
    for (index in placed.lane until placed.lane + span) when (item.type) {
      TYPE_TOP -> topFreeAt[index] = item.timeMs + FIXED_DURATION_MS
      TYPE_BOTTOM -> bottomFreeAt[index] = item.timeMs + FIXED_DURATION_MS
      else -> scrolling[index] = placed
    }
    return placed
  }

  private fun clear(previous: PlacedDanmaku?, next: DanmakuItem, size: DanmakuSize): Boolean {
    previous ?: return true
    val elapsed = next.timeMs - previous.item.timeMs
    if (elapsed >= scrollDuration) return true
    return elapsed >= maxOf(reservation(previous.size.width), reservation(size.width))
  }

  /** 前一条完全进入画面（再加上密度间隔）所需的时间；后一条更长时速度更快，也要留够。 */
  private fun reservation(width: Float): Long {
    val gap = when (layout.density) {
      1 -> 72f * layout.dp
      2 -> 32f * layout.dp
      3 -> 0f
      4 -> -width * .3f
      else -> -width * .6f
    }
    val occupied = (width + gap).coerceIn(0f, width + layout.viewWidth)
    return (scrollDuration * occupied / (layout.viewWidth + width)).toLong()
  }
}
