package com.biliss.core.danmaku

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.biliss.core.bili.DanmakuMaskTimeline
import kotlin.math.abs

/**
 * 弹幕画面。[position] 和 [speed] 在主线程按帧读取；播放器时钟只有毫秒级粗略刷新，
 * 这里按帧时间推进视觉时钟，只在明显偏离时才校正，避免抖动。
 */
@Composable
fun DanmakuLayer(
  state: DanmakuState,
  playing: Boolean,
  position: () -> Long,
  speed: () -> Float,
  modifier: Modifier = Modifier,
  /** 视频内容在本层中的位置，防挡蒙版按它映射；null 表示铺满。 */
  videoArea: ((Size) -> Rect)? = null,
  /** 正在进出全屏、拉大拉小：一起步就按最终尺寸 [target] 排好新的，和旧的交叉渐变，停下以后不再变。 */
  moving: Boolean = false,
  target: () -> Size = { Size.Zero },
  /** 离 [target] 还差多少，1 为已经到了。 */
  progress: () -> Float = { 1f },
  /** 当前画布内固定置顶弹幕的安全上沿，单位为像素。 */
  fixedTopInset: () -> Float = { 0f },
) {
  val currentPosition by rememberUpdatedState(position)
  val currentSpeed by rememberUpdatedState(speed)
  var visual by remember { mutableDoubleStateOf(position().toDouble()) }
  LaunchedEffect(playing, state) {
    if (!playing) {
      // 暂停时仍要响应拖动进度。
      while (true) {
        val real = currentPosition().toDouble()
        if (abs(real - visual) > 120) visual = real
        kotlinx.coroutines.delay(100)
      }
    }
    var last = 0L
    while (true) withFrameNanos { now ->
      visual = advanceClock(visual, currentPosition().toDouble(), if (last == 0L) 0.0 else (now - last) / 1e6, currentSpeed())
      last = now
    }
  }
  val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
  val clip = remember { MaskClip() }
  var view by remember { mutableStateOf(IntSize.Zero) }
  val wanted = target()
  LaunchedEffect(view, moving, wanted) {
    if (moving && wanted.width >= 1f) return@LaunchedEffect state.change(wanted.width, wanted.height)
    state.settle()
    val size = if (wanted.width >= 1f) wanted else view.toSize()
    state.setViewport(size.width, size.height)
  }
  Spacer(
    modifier.onSizeChanged { view = it }.clipToBounds().drawBehind {
      val current = state.frame() ?: return@drawBehind
      state.revision
      val now = visual
      state.now = now.toLong()
      drawIntoCanvas { target ->
        val canvas = target.nativeCanvas
        val saved = canvas.save()
        // 原生弹幕贴图只允许画在当前舞台内，键盘和转屏期间也不能伸进状态栏。
        canvas.clipRect(0f, 0f, size.width, size.height)
        if (state.style.smartBlocking) {
          val area = videoArea?.invoke(size) ?: Rect(0f, 0f, size.width, size.height)
          state.mask?.let { clip.apply(canvas, it, now.toLong(), area) }
        }
        val bottom = size.height * state.style.displayArea
        val fixedTop = fixedTopInset()
        fun draw(frame: DanmakuFrame, item: PlacedDanmaku, at: Double) {
          val bitmaps = frame.bitmaps
          val zoom = stageScale(size.minDimension / state.dp) / frame.layout.scale
          val lane = frame.layout.laneHeight * zoom
          val fresh = bitmaps.get(item)
          val bitmap = fresh ?: item.stale?.bitmap
          if (bitmap == null || !item.activeAt(at.toLong())) return
          if (fresh != null) item.stale = null
          val grown = if (fresh != null) zoom else zoom * bitmaps.fontScale / (item.stale?.fontScale ?: bitmaps.fontScale)
          val laneTop = item.laneTop(lane, bottom, fixedTop)
          val left = item.xAt(at, size.width, zoom) - bitmaps.padding * zoom
          if (grown == 1f) canvas.drawBitmap(bitmap, left, laneTop, paint)
          else canvas.drawBitmap(bitmap, null, RectF(left, laneTop, left + bitmap.width * grown, laneTop + bitmap.height * grown), paint)
        }
        fun draw(frame: DanmakuFrame, strength: Float) {
          paint.alpha = (state.style.opacity * strength * 255).toInt().coerceIn(0, 255)
          if (paint.alpha == 0) return
          // 预先备好一秒半后入场的贴图，弹幕出现时不用等。
          var index = firstAtOrAfter(frame.placed, now.toLong() - LONGEST_VISIBLE_MS)
          while (index < frame.placed.size && frame.placed[index].item.timeMs <= now + 1_500) draw(frame, frame.placed[index++], now)
        }
        val former = state.former
        if (former == null) draw(current, 1f)
        else {
          // 新的还没排好时 current 就是旧的那份。
          val arrived = if (current.layout === former.layout) 0f else ((progress() - .2f) / .6f).coerceIn(0f, 1f)
          draw(former, 1f - arrived)
          draw(current, arrived)
        }
        paint.alpha = (state.style.opacity * 255).toInt().coerceIn(0, 255)
        canvas.restoreToCount(saved)
        state.own?.let { draw(current, it.placed, it.placed.item.timeMs + it.elapsedMs) }
      }
    }
  )
}

/** 最慢的滚动速度下，一条弹幕在屏幕上停留的上限。 */
private const val LONGEST_VISIBLE_MS = 17_000L

internal fun firstAtOrAfter(items: List<PlacedDanmaku>, timeMs: Long): Int {
  var low = 0
  var high = items.size
  while (low < high) {
    val middle = (low + high) ushr 1
    if (items[middle].item.timeMs < timeMs) low = middle + 1 else high = middle
  }
  return low
}

/** 小偏差慢慢追，跳转或卡顿后的大偏差直接对齐。 */
internal fun advanceClock(visual: Double, real: Double, elapsedMs: Double, speed: Float): Double {
  val next = visual + elapsedMs.coerceAtMost(100.0) * speed
  val drift = real - next
  return if (abs(drift) > 400) real else next + drift * .04
}

/** 智能防挡：把人物轮廓从画布中裁掉，同一蒙版帧只构造一次路径。 */
private class MaskClip {
  private var timeline: DanmakuMaskTimeline? = null
  private var frame = -1
  private var area = Rect.Zero
  private var path: Path? = null

  fun apply(canvas: Canvas, next: DanmakuMaskTimeline, positionMs: Long, target: Rect) {
    val index = next.renderFrameIndexAt(positionMs)
    if (index < 0) return
    if (index != frame || target != area || next !== timeline) {
      val previous = path.takeIf { target == area && next === timeline }
      timeline = next
      frame = index
      area = target
      path = build(next, index, target, previous)
    }
    val protectedPath = path ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) canvas.clipOutPath(protectedPath)
    else @Suppress("DEPRECATION") canvas.clipPath(protectedPath, Region.Op.DIFFERENCE)
  }

  private fun build(source: DanmakuMaskTimeline, index: Int, area: Rect, previous: Path?): Path? {
    val points = source.allowedContoursAt(index)
    if (points.isEmpty()) return null
    val allowed = Path()
    allowed.fillType = if (source.usesEvenOddFillAt(index)) Path.FillType.EVEN_ODD else Path.FillType.WINDING
    var open = false
    for (i in 0 until points.size - 1 step 2) {
      val x = points[i]
      val y = points[i + 1]
      if (x.isNaN() || y.isNaN()) {
        if (open) allowed.close()
        open = false
        continue
      }
      val px = area.left + x * area.width
      val py = area.top + y * area.height
      if (open) allowed.lineTo(px, py) else allowed.moveTo(px, py)
      open = true
    }
    if (open) allowed.close()
    val result = Path().apply { addRect(RectF(area.left, area.top, area.right, area.bottom), Path.Direction.CW) }
    // 个别自相交轮廓无法运算，沿用上一帧，绝不能把整个画面裁掉。
    return if (result.op(allowed, Path.Op.DIFFERENCE)) result else previous
  }
}
