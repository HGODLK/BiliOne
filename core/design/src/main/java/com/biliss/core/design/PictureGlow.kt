package com.biliss.core.design

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect as PixelRect
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 画面两边（或上下）的光：把画面自己的边缘糊开、往外铺，离画面越远越暗，始终比画面暗。
 * 新画面来时从正在显示的混合色继续，采样频率高于过渡频率也不会跳到上一帧目标。
 */
@Stable
class PictureGlow {
  private var from by mutableStateOf<ImageBitmap?>(null)
  private var to by mutableStateOf<ImageBitmap?>(null)
  private val mix = Animatable(1f)
  val ready: Boolean
    get() = to != null

  private var fade: Job? = null

  suspend fun look(picture: Bitmap, scope: CoroutineScope) {
    if (from == null && fade?.isActive == true) return
    val next = withContext(Dispatchers.Default) { soften(picture) } ?: return
    fade?.cancel()
    val last = to
    if (last == null) {
      mix.snapTo(0f)
      to = next
      fade = scope.launch { mix.animateTo(1f, motionTween(Pace.VIDEO_GLOW)) }
      return
    }
    // 仅混合已经缩小的边缘图，取当前显示色作下一次的起点。
    val previous = from
    from = if (mix.value >= 1f || previous == null) last else {
      val image = Bitmap.createBitmap(last.width, last.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(image)
      canvas.drawBitmap(previous.asAndroidBitmap(), null, PixelRect(0, 0, last.width, last.height), null)
      canvas.drawBitmap(last.asAndroidBitmap(), 0f, 0f, Paint().apply { alpha = (mix.value * 255).roundToInt() })
      image.asImageBitmap()
    }
    mix.snapTo(0f)
    to = next
    fade = scope.launch { mix.animateTo(1f, motionTween(Pace.VIDEO_GLOW)) }
  }

  /** [picture] 是画面占的范围，[strength] 是显出几分，[brightness] 是最暗处留多亮。 */
  fun draw(scope: DrawScope, picture: Rect, strength: Float, brightness: Float) = with(scope) {
    if (to == null || strength <= 0f || brightness <= 0f) return@with
    val near = (brightness * 2f).coerceAtMost(.92f)
    for (bar in bars(size, picture)) {
      from?.takeIf { mix.value < 1f }?.let { edge(it, bar, strength) }
      to?.let { edge(it, bar, strength * mix.value) }
      // 第一张也是慢慢显出来的。
      val lit = strength * if (from == null) mix.value else 1f
      val dark = listOf(Color.Black.copy(alpha = (1f - near) * lit), Color.Black.copy(alpha = (1f - brightness.coerceAtMost(.8f)) * lit))
      drawRect(if (bar.sideways) Brush.horizontalGradient(if (bar.before) dark.reversed() else dark, bar.area.left, bar.area.right)
        else Brush.verticalGradient(if (bar.before) dark.reversed() else dark, bar.area.top, bar.area.bottom), bar.area.topLeft, bar.area.size)
    }
  }

  /** 与横屏黑边共用模糊小图和混合进度。按画面原位延展四边，四角自然取最近的像素。 */
  fun drawPaper(scope: DrawScope, picture: Rect, base: Color) = with(scope) {
    val next = to ?: return@with
    if (picture.isEmpty || size.isEmpty()) return@with
    val t = mix.value.coerceIn(0f, 1f)
    drawIntoCanvas { canvas ->
      fun spread(image: ImageBitmap, opacity: Float) {
        if (opacity <= 0f) return
        val tile = BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        tile.setLocalMatrix(Matrix().apply {
          setScale(picture.width / image.width, picture.height / image.height)
          postTranslate(picture.left, picture.top)
        })
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
          shader = tile
          alpha = (opacity * 255).roundToInt()
        }
        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
      }
      // 两次源覆盖合成后保持总强度不变。
      val strength = .32f
      from?.let { spread(it, strength * (1f - t) / (1f - strength * t)) }
      spread(next, strength * t)
    }
    val radius = maxOf(picture.center.x, size.width - picture.center.x, picture.center.y, size.height - picture.center.y)
    if (radius > 0f) drawRect(Brush.radialGradient(listOf(base.copy(alpha = 0f), base.copy(alpha = 0f), base), picture.center, radius))
  }

  /** 画面最靠边的一条，左右（上下）翻过来往外拉开：贴着画面的地方颜色正好接得上。 */
  private fun DrawScope.edge(image: ImageBitmap, bar: Bar, alpha: Float) {
    val strip = if (bar.sideways) IntSize((image.width / 7).coerceAtLeast(1), image.height) else IntSize(image.width, (image.height / 5).coerceAtLeast(1))
    val at = if (bar.before) IntOffset.Zero else IntOffset(image.width - strip.width, image.height - strip.height)
    scale(if (bar.sideways) -1f else 1f, if (bar.sideways) 1f else -1f, bar.area.center) {
      drawImage(image, at, strip, IntOffset(bar.area.left.roundToInt(), bar.area.top.roundToInt()), IntSize(bar.area.width.roundToInt(), bar.area.height.roundToInt()),
        alpha = alpha.coerceIn(0f, 1f), filterQuality = FilterQuality.High)
    }
  }
}

internal class Bar(val area: Rect, val sideways: Boolean, val before: Boolean)

/** 画面没占到的那几块。 */
internal fun bars(room: Size, picture: Rect): List<Bar> = listOf(
  Bar(Rect(0f, 0f, picture.left, room.height), true, true),
  Bar(Rect(picture.right, 0f, room.width, room.height), true, false),
  Bar(Rect(0f, 0f, room.width, picture.top), false, true),
  Bar(Rect(0f, picture.bottom, room.width, room.height), false, false),
).filter { it.area.width > 1f && it.area.height > 1f }

/** 画面自带的黑边裁掉再糊开；整张都是黑的给 null，光停在上一刻。 */
private fun soften(picture: Bitmap): ImageBitmap? {
  val width = picture.width
  val pixels = IntArray(width * picture.height).also { picture.getPixels(it, 0, width, 0, 0, width, picture.height) }
  val area = pictureArea(pixels, width, picture.height)?.takeIf { it.width >= 8 && it.height >= 6 } ?: return null
  var source = IntArray(area.width * area.height) { pixels[(area.top + it / area.width) * width + area.left + it % area.width] }
  var target = IntArray(source.size)
  repeat(2) {
    blurLines(source, target, area.width, area.height, 2)
    blurLines(target, source, area.height, area.width, 2)
  }
  return Bitmap.createBitmap(source, area.width, area.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}
