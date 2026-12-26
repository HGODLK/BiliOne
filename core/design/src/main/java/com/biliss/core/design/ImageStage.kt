package com.biliss.core.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect as PixelRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.biliss.core.bili.UrlPolicy
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.motionSmooth
import com.biliss.core.motion.motionSpring
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 一张图在查看器里的样子：放多大、拖到哪、有没有被往下拉。
 * 普通图完整放进屏幕；长图铺满宽度（平板上限宽居中）从顶上开始，往下滚着看。
 */
@Stable
internal class ImageStage(val image: ViewerImage, val host: Size, private val density: Float) {
  /** 已经显示着的缩略图，起飞和放大途中都用它，不等网络。 */
  var preview by mutableStateOf<Bitmap?>(null)
  var sharp by mutableStateOf<Bitmap?>(null)
  var source by mutableStateOf<LongImageSource?>(null)
  val tiles = mutableStateMapOf<Tile, Bitmap>()
  var scale by mutableFloatStateOf(1f)
  /** 图的中心离静止位置多远。 */
  var offset by mutableStateOf(Offset.Zero)
  var pull by mutableStateOf(Offset.Zero)
  val pulled: Float
    get() = abs(pull.y)
  private var motion: Job? = null

  /** 没给尺寸的图，等看到图了再定比例。 */
  private val ratio: Float
    get() = if (image.width > 0 && image.height > 0) image.width / image.height.toFloat()
      else (sharp ?: preview)?.let { it.width / it.height.toFloat() } ?: 1f

  /** 没放大时的位置。 */
  val rest: Rect
    get() = restRect(host, ratio, image.long, 720f * density)

  /** 此刻的位置，不含往下拉的那一段。 */
  private val placed: Rect
    get() = zoomed(rest, scale, offset)

  /** 眼前的位置。 */
  val shown: Rect
    get() {
      if (pull == Offset.Zero) return placed
      val shrink = 1f - (pulled / host.height).coerceIn(0f, .3f)
      val pivot = Offset(host.width / 2, host.height / 2)
      return Rect((placed.left - pivot.x) * shrink, (placed.top - pivot.y) * shrink, (placed.right - pivot.x) * shrink, (placed.bottom - pivot.y) * shrink).translate(pivot + pull)
    }

  val atTop: Boolean
    get() = placed.top >= -1f

  /** 横着还能往 [dx] 的方向拖。 */
  fun canPan(dx: Float) = scale > 1f && placed.width > host.width + 1f && if (dx > 0f) placed.left < -1f else placed.right > host.width + 1f

  fun stop() = motion?.cancel()

  fun zoomBy(zoom: Float, pivot: Offset, pan: Offset) {
    val next = (scale * zoom).coerceIn(1f, maxOf(6f, doubleScale(rest, host, image.long)))
    val grown = next / scale
    val center = rest.center + offset
    scale = next
    offset = bounded(center + (pivot - center) * (1f - grown) + pan - rest.center)
  }

  fun panBy(pan: Offset) {
    offset = bounded(offset + pan)
  }

  private fun bounded(want: Offset, by: Float = scale): Offset = boundedOffset(rest, host, by, want)

  /** 双击：放大到看得清的大小，再双击回来。 */
  fun toggle(scope: CoroutineScope, at: Offset) {
    val from = scale
    val start = offset
    val to = if (from > 1.05f) 1f else doubleScale(rest, host, image.long)
    val center = rest.center + start
    val end = if (to == 1f && !image.long) Offset.Zero else bounded(center + (at - center) * (1f - to / from) - rest.center, to)
    animate(scope) { t ->
      scale = motionLerp(from, to, t)
      offset = start + (end - start) * t
    }
  }

  fun release(scope: CoroutineScope) {
    val from = pull
    animate(scope) { pull = from * (1f - it) }
  }

  private fun animate(scope: CoroutineScope, frame: (Float) -> Unit) {
    stop()
    motion = scope.launch { Animatable(0f).animateTo(1f, motionSpring()) { frame(value) } }
  }

  fun fling(scope: CoroutineScope, velocity: Offset) {
    stop()
    motion = scope.launch {
      val run = Animatable(offset, Offset.VectorConverter)
      run.animateDecay(velocity, exponentialDecay(1.1f)) {
        val next = bounded(value)
        offset = next
      }
    }
  }

  /** 长图此刻要用到的几块，和该按多细解码。 */
  fun wanted(): List<Tile> {
    val from = source ?: return emptyList()
    val now = placed
    if (now.height <= 0f) return emptyList()
    val sample = Integer.highestOneBit((from.width / now.width).toInt().coerceAtLeast(1))
    val perPixel = from.height / now.height
    val first = ((-now.top - host.height * .5f) * perPixel / LongImageSource.Slice).toInt().coerceIn(0, from.count - 1)
    val last = ((-now.top + host.height * 1.5f) * perPixel / LongImageSource.Slice).toInt().coerceIn(0, from.count - 1)
    return (first..last).map { Tile(it, sample) }
  }
}

internal data class Tile(val index: Int, val sample: Int)

internal fun restRect(host: Size, ratio: Float, long: Boolean, widest: Float): Rect {
  if (long) {
    val width = minOf(host.width, widest)
    return Rect(Offset((host.width - width) / 2, 0f), Size(width, width / ratio))
  }
  val width = minOf(host.width, host.height * ratio)
  val height = width / ratio
  return Rect(Offset((host.width - width) / 2, (host.height - height) / 2), Size(width, height))
}

internal fun zoomed(rest: Rect, scale: Float, offset: Offset): Rect {
  val center = rest.center + offset
  return Rect(center.x - rest.width * scale / 2, center.y - rest.height * scale / 2, center.x + rest.width * scale / 2, center.y + rest.height * scale / 2)
}

/** 放得下的方向始终居中，放不下的方向不露出边外的空白。 */
internal fun boundedOffset(rest: Rect, host: Size, scale: Float, want: Offset): Offset {
  fun axis(center: Float, length: Float, room: Float, by: Float): Float {
    if (length <= room) return room / 2 - center
    return by.coerceIn(room - length / 2 - center, length / 2 - center)
  }
  return Offset(axis(rest.center.x, rest.width * scale, host.width, want.x), axis(rest.center.y, rest.height * scale, host.height, want.y))
}

/** 双击放到多大：竖图铺满宽度，很宽的横图铺满高度，其余放大到两倍半。 */
internal fun doubleScale(rest: Rect, host: Size, long: Boolean): Float = when {
  long -> 2.5f
  rest.width < host.width * .8f -> host.width / rest.width
  rest.width > rest.height * 2.5f -> host.height / rest.height
  else -> 2.5f
}

/** 整张图按 [thumb] 的裁法摆放时的位置：盖满缩略图，长图对齐顶上。 */
internal fun coverRect(thumb: Rect, ratio: Float, long: Boolean): Rect {
  val width = maxOf(thumb.width, thumb.height * ratio)
  val height = width / ratio
  val top = if (long) thumb.top else thumb.center.y - height / 2
  return Rect(thumb.center.x - width / 2, top, thumb.center.x + width / 2, top + height)
}

@Composable
internal fun ImageStageView(stage: ImageStage, progress: () -> Float, thumb: ThumbLanding?, enabled: Boolean, onClose: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val image = stage.image
  LaunchedEffect(stage) {
    // 没有从缩略图点开的也先要一张小的垫着。
    if (stage.preview == null) stage.preview = load(context, sizedImageUrl(image.url, 480, 2_400, crop = false), 480, 2_400)
    if (!image.long) stage.sharp = load(context, UrlPolicy.normalizeImageUrl(image.url), 4_096, 4_096)
    else stage.source = withContext(Dispatchers.IO) { runCatching { LongImageSource(download(image.url)) }.getOrNull() }
  }
  if (image.long) LaunchedEffect(stage) {
    snapshotFlow { stage.wanted() }.collectLatest { wanted ->
      val from = stage.source ?: return@collectLatest
      wanted.filter { it !in stage.tiles }.forEach { tile ->
        withContext(Dispatchers.IO) { runCatching { from.decode(tile) }.getOrNull() }?.let { stage.tiles[tile] = it }
      }
      // 到齐了才扔旧的，换清晰度时不会露出空的一块。
      stage.tiles.keys.toList().filterNot { it in wanted }.forEach(stage.tiles::remove)
    }
  }
  val touch = if (enabled) Modifier.pointerInput(stage) { detectTapGestures(onTap = { onClose() }, onDoubleTap = { stage.toggle(scope, it) }) }.pointerInput(stage) { stageGestures(stage, scope, onClose) } else Modifier
  Spacer(Modifier.fillMaxSize().then(touch).drawBehind { drawStage(stage, progress(), thumb) })
}

private suspend fun load(context: android.content.Context, url: String?, width: Int, height: Int): Bitmap? {
  val request = ImageRequest.Builder(context).data(url ?: return null).size(width, height).precision(Precision.INEXACT).allowHardware(false).build()
  return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

private suspend fun PointerInputScope.stageGestures(stage: ImageStage, scope: CoroutineScope, onClose: () -> Unit) = awaitEachGesture {
  awaitFirstDown(requireUnconsumed = false)
  stage.stop()
  val speed = VelocityTracker()
  var moved = Offset.Zero
  // 起手定下来：拉下来关闭，还是拖着看图。
  var pulling = false
  var panning = false
  do {
    val event = awaitPointerEvent()
    val pan = event.calculatePan()
    if (event.changes.count { it.pressed } > 1) {
      stage.zoomBy(event.calculateZoom(), event.calculateCentroid().takeIf { it.x.isFinite() } ?: Offset.Zero, pan)
      panning = true
      speed.resetTracking()
      event.changes.forEach { it.consume() }
    } else {
      moved += pan
      event.changes.firstOrNull()?.let { speed.addPosition(it.uptimeMillis, it.position) }
      if (!pulling && !panning && moved.getDistance() > viewConfiguration.touchSlop) {
        val upright = abs(moved.y) > abs(moved.x) * 1.4f
        pulling = upright && stage.scale <= 1.01f && (if (stage.image.long) moved.y > 0f && stage.atTop else true)
        panning = !pulling && (stage.canPan(moved.x) || upright || stage.scale > 1.01f && abs(moved.y) > abs(moved.x))
      }
      if (pulling) stage.pull += pan else if (panning) stage.panBy(pan)
      if (pulling || panning) event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
    }
  } while (event.changes.any { it.pressed })
  if (pulling) { if (stage.pulled > stage.host.height * .12f) onClose() else stage.release(scope) }
  else if (panning) speed.calculateVelocity().let { stage.fling(scope, Offset(it.x, it.y)) }
}

private val clip = Path()

private fun DrawScope.drawStage(stage: ImageStage, progress: Float, thumb: ThumbLanding?) {
  val now = stage.shown
  val bitmap = stage.sharp ?: stage.preview
  if (thumb == null) return stage.draw(this, bitmap, now, motionSmooth(progress))
  if (progress >= 1f) return stage.draw(this, bitmap, now, 1f)
  // 框和图各走各的：框从缩略图的圆角方块长到看得见的范围，图从裁过的样子一点点露全。
  val area = motionRect(thumb.bounds, now.intersect(Rect(Offset.Zero, size)), progress)
  val picture = motionRect(coverRect(thumb.bounds, now.width / now.height, stage.image.long), now, progress)
  clip.rewind()
  clip.addRoundRect(RoundRect(area, CornerRadius(thumb.corner * (1f - progress))))
  clipPath(clip) { stage.draw(this, bitmap, picture, 1f) }
}

/** 先铺整张，再把已经解出来的清楚的那几块盖上去。 */
private fun ImageStage.draw(scope: DrawScope, whole: Bitmap?, at: Rect, alpha: Float) = with(scope) {
  fun put(bitmap: Bitmap, rect: Rect) = drawImage(bitmap.asImageBitmap(), IntOffset.Zero, IntSize(bitmap.width, bitmap.height),
    IntOffset(rect.left.roundToInt(), rect.top.roundToInt()), IntSize(ceil(rect.width).toInt(), ceil(rect.height).toInt()), alpha, filterQuality = FilterQuality.Medium)
  whole?.let { put(it, at) }
  val from = source ?: return@with
  tiles.entries.sortedByDescending { it.key.sample }.forEach { (tile, bitmap) ->
    val region = from.region(tile.index)
    val top = at.top + at.height * region.top / from.height
    val bottom = at.top + at.height * region.bottom / from.height
    if (bottom > 0f && top < size.height) put(bitmap, Rect(at.left, top.roundToInt().toFloat(), at.right, bottom.roundToInt().toFloat()))
  }
}

/** 长图按横条逐块解码，不受单张纹理上限限制。 */
internal class LongImageSource(bytes: ByteArray) {
  @Suppress("DEPRECATION")
  private val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)!!
  val width = decoder.width
  val height = decoder.height
  val count = (height + Slice - 1) / Slice

  fun region(index: Int) = PixelRect(0, index * Slice, width, minOf((index + 1) * Slice, height))

  @Synchronized
  fun decode(tile: Tile): Bitmap = decoder.decodeRegion(region(tile.index), BitmapFactory.Options().apply { inSampleSize = tile.sample })

  companion object {
    const val Slice = 1024
  }
}
