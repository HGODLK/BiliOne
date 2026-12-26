package com.biliss.core.design

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntRect
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionSmooth
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** 播放页跟着画面走的底色：整片一个颜色，画面两侧的黑边也用它。刚点开时来自封面，放起来以后来自画面本身。 */
@Stable
class PicturePaper internal constructor(private val shown: State<Color>, private val feed: (CoverHue) -> Unit) {
  /** 用户打开了“跟随画面颜色”，也没有自己设背景图。 */
  val glow = PictureGlow()
  var playerBounds: () -> androidx.compose.ui.geometry.Rect = { androidx.compose.ui.geometry.Rect.Zero }
  var followed by mutableStateOf(false)
    internal set

  val color: () -> Color = { shown.value }

  /** 画面右上角的明暗，压在上面的小字据此选深浅。 */
  var corner by mutableFloatStateOf(0f)
    private set

  /** 交来一小张画面，在后台算完颜色。 */
  suspend fun look(picture: Bitmap) {
    val (hue, light) = withContext(Dispatchers.Default) { pictureHue(picture) to cornerLight(picture) }
    if (hue != null) feed(hue)
    corner = light
  }
}

val LocalPicturePaper = staticCompositionLocalOf<PicturePaper?> { null }

@Composable
fun rememberPicturePaper(cover: String?): PicturePaper {
  val settings = LocalAppSettings.current
  val base = MaterialTheme.colorScheme.background
  val first = rememberCoverHue(cover, settings.followPictureColor)
  var seen by remember { mutableStateOf<CoverHue?>(null) }
  val hue = seen ?: first
  // 颜色慢慢换过去，看不出是哪一刻变的。
  val color = animateColorAsState(if (hue == null) base else paperColor(hue, base), motionTween(PaperMillis), label = "paper")
  // 画面整体没怎么变就不动，免得底色一直在微微地闪。
  val paper = remember { PicturePaper(color) { next -> if (seen?.near(next) != true) seen = next } }
  paper.followed = settings.followPictureColor && settings.videoBackgroundUri.isBlank()
  return paper
}

private val PaperMillis = Pace.VIDEO_PAPER

/** 深色主题偏暗、浅色主题浅；接近黑白灰的画面是中性的颜色。 */
internal fun paperColor(hue: CoverHue, base: Color): Color {
  val dark = base.luminance() < .3f
  val strength = motionSmooth(hue.chroma / .55f)
  // 浅色主题下黑白灰的画面也压一点灰，不留一片白。
  return if (dark) lerp(base, Color.hsl(hue.hue, .46f, .15f), strength) else Color.hsl(hue.hue, .56f * strength, motionLerp(.93f, .875f, strength))
}

internal fun CoverHue.near(other: CoverHue): Boolean {
  val turn = abs(hue - other.hue).let { minOf(it, 360f - it) }
  return abs(chroma - other.chroma) < .12f && (turn < 14f || maxOf(chroma, other.chroma) < .08f)
}

private fun light(pixel: Int) = ((pixel shr 16 and 255) * .3f + (pixel shr 8 and 255) * .59f + (pixel and 255) * .11f) / 255f

/** 画面里真正有内容的范围，四周的黑边不算；整张都是黑的给 null。 */
internal fun pictureArea(pixels: IntArray, width: Int, height: Int): IntRect? {
  fun row(y: Int) = (0 until width).any { light(pixels[y * width + it]) > BlackLine }
  fun column(x: Int) = (0 until height).any { light(pixels[it * width + x]) > BlackLine }
  val top = (0 until height).firstOrNull(::row) ?: return null
  return IntRect((0 until width).first(::column), top, (0 until width).last(::column) + 1, (0 until height).last(::row) + 1)
}

/** 全黑的转场画面给 null，底色停在上一刻。 */
internal fun pictureHue(picture: Bitmap): CoverHue? {
  val pixels = picture.pixels()
  val area = pictureArea(pixels, picture.width, picture.height) ?: return null
  return dominantHue(IntArray(area.width * area.height) { pixels[(area.top + it / area.width) * picture.width + area.left + it % area.width] })
}

private fun cornerLight(picture: Bitmap): Float {
  val pixels = picture.pixels()
  var sum = 0f
  var count = 0
  for (y in 0 until (picture.height / 6).coerceAtLeast(1)) for (x in picture.width * 2 / 3 until picture.width) { sum += light(pixels[y * picture.width + x]); count++ }
  return sum / count.coerceAtLeast(1)
}

private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

private const val BlackLine = .07f
