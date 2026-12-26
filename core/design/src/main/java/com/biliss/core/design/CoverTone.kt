package com.biliss.core.design

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 可选的“跟着封面取色”：只有播放页和个人空间的底色与小面积强调色会用到。
 * 色相来自封面，明度和饱和度由我们控制；关掉时全部退回中性色。
 */
@Immutable
data class CoverTone(
  /** 封面照亮的页面底色。 */
  val glow: Color,
  /** 按钮、选中标签等可点元素。 */
  val accent: Color,
  val onAccent: Color,
)

/** 主色相（0–360）和彩度（0–1）；接近黑白灰的封面彩度趋近 0，自然退成中性色。 */
@Immutable
data class CoverHue(val hue: Float, val chroma: Float)

private val hueCache = android.util.LruCache<String, CoverHue>(800)
private val hueGate = Semaphore(3)

@Composable
fun rememberCoverTone(url: String?, colorful: Boolean = !LocalAppSettings.current.disableColorfulCards): CoverTone {
  val scheme = MaterialTheme.colorScheme
  val dark = scheme.background.luminance() < .3f
  val hue = rememberCoverHue(url, colorful)
  val target = hue?.let { toneOf(it, dark) }
    ?: CoverTone(scheme.background, scheme.primary, scheme.onPrimary)
  val glow by animateColorAsState(target.glow, motionTween(Pace.PAGE), label = "glow")
  val accent by animateColorAsState(target.accent, motionTween(), label = "accent")
  return CoverTone(glow, accent, target.onAccent)
}

/** 封面的主色相；没有封面、关掉取色或还没算出来时为 null。 */
@Composable
internal fun rememberCoverHue(url: String?, colorful: Boolean): CoverHue? {
  val key = url.orEmpty()
  val enabled = key.isNotBlank() && colorful && !isFallbackCover(key)
  var hue by remember(key) { mutableStateOf(hueCache.get(key)) }
  val context = LocalContext.current
  if (enabled) LaunchedEffect(key) {
    if (hue != null) return@LaunchedEffect
    hue = hueGate.withPermit {
      try {
        val request = ImageRequest.Builder(context).data(sizedImageUrl(key, 64, 36)).allowHardware(false).build()
        (context.imageLoader.execute(request).image as? BitmapImage)?.bitmap?.let { withContext(Dispatchers.Default) { coverHue(it) } }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      }
    }?.also { hueCache.put(key, it) }
  }
  return hue?.takeIf { enabled }
}

internal fun toneOf(cover: CoverHue, dark: Boolean): CoverTone {
  val (hue, c) = cover
  return if (dark) CoverTone(
    glow = Color.hsl(hue, .46f * c, .20f),
    accent = Color.hsl(hue, .78f * c, .76f), onAccent = Color.hsl(hue, .5f * c, .12f))
  else CoverTone(
    glow = Color.hsl(hue, .50f * c, .885f),
    accent = readableOnWhite(hue, .58f * c), onAccent = Color.White)
}

/** 黄绿色相天生偏亮，同样的明度下白字会看不清，逐级压暗到对比度足够。 */
private fun readableOnWhite(hue: Float, saturation: Float): Color {
  var lightness = .36f
  while (lightness > .12f) {
    val color = Color.hsl(hue, saturation, lightness)
    if (1.05f / (color.luminance() + .05f) >= 5f) return color
    lightness -= .02f
  }
  return Color.hsl(hue, saturation, lightness)
}

internal fun coverHue(source: Bitmap): CoverHue {
  val bitmap = if (source.width > 40 || source.height > 24) source.scale(32, 18) else source
  val pixels = IntArray(bitmap.width * bitmap.height)
  bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
  return dominantHue(pixels)
}

/** 按“又浓又亮”的程度投票选色相，而不是求平均：互补色平均只会得到发褐的灰。 */
internal fun dominantHue(pixels: IntArray): CoverHue {
  val votes = FloatArray(BINS)
  var strength = 0f
  for (pixel in pixels) {
    if (pixel ushr 24 < 128) continue
    val r = (pixel shr 16 and 255) / 255f
    val g = (pixel shr 8 and 255) / 255f
    val b = (pixel and 255) / 255f
    val max = maxOf(r, g, b)
    val span = max - minOf(r, g, b)
    if (span < .06f) continue
    val hue = when (max) {
      r -> ((g - b) / span + 6f) % 6f
      g -> (b - r) / span + 2f
      else -> (r - g) / span + 4f
    } / 6f
    votes[(hue * BINS).toInt().coerceIn(0, BINS - 1)] += span
    strength += span
  }
  if (strength <= 0f) return CoverHue(210f, 0f)
  // 相邻色相一起计票，避免连续的渐变色被拆散。
  val best = votes.indices.maxBy { i -> votes[i] + .7f * (votes[(i + 1) % BINS] + votes[(i + BINS - 1) % BINS]) }
  var shift = 0f
  var weight = 0f
  for (offset in -1..1) votes[(best + offset + BINS) % BINS].let { shift += it * offset; weight += it }
  val hue = ((best + .5f + shift / weight.coerceAtLeast(.0001f)) / BINS * 360f + 360f) % 360f
  return CoverHue(hue, (strength / pixels.size.coerceAtLeast(1) / .16f).coerceIn(0f, 1f))
}

private const val BINS = 30

/** 封面照亮的底色，铺在页面底色上。 */
@Composable
fun CoverTone.top(): Color = glow.compositeOver(MaterialTheme.colorScheme.background)

/** 在这一块内容里，主题色换成封面的颜色。 */
@Composable
fun ToneTheme(tone: CoverTone, content: @Composable () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  MaterialTheme(scheme.copy(primary = tone.accent, onPrimary = tone.onAccent), content = content)
}

/** 半透明的柔和底板，能透出底下的色调；代替不透明的灰块。 */
@Composable
fun Modifier.soft(shape: Shape, strength: Float = .06f): Modifier =
  background(MaterialTheme.colorScheme.onSurface.copy(alpha = strength), shape)
