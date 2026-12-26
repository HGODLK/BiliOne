package com.biliss.core.design

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpOffset
import androidx.core.graphics.scale
import com.biliss.core.motion.motionTween
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** 一张封面的两个主色；取到之前是中性底色。 */
@Stable
class CardColors internal constructor(internal val key: String, internal val enabled: Boolean) {
  internal var pair by mutableStateOf(if (enabled) paletteCache.get(key) else null)
  internal var bitmap by mutableStateOf<Bitmap?>(null)

  /** 封面的主色，取到之前为 null。 */
  val main: Color?
    get() = pair?.first

  /** 封面显示出来时顺手交过来，不为取色多请求一次。 */
  fun feed(image: Bitmap) {
    if (enabled && pair == null) bitmap = image
  }
}

private val paletteCache = LruCache<String, Pair<Color, Color>>(400)
private val paletteGate = Semaphore(2)

@Composable
fun rememberCardColors(url: String?): CardColors {
  val key = url.orEmpty()
  val enabled = key.isNotBlank() && !LocalAppSettings.current.disableColorfulCards && !isFallbackCover(key)
  val colors = remember(key, enabled) { CardColors(key, enabled) }
  val image = colors.bitmap
  LaunchedEffect(colors, image) {
    if (image == null || colors.pair != null) return@LaunchedEffect
    val found = paletteGate.withPermit { withContext(Dispatchers.Default) { mainColors(image) } }
    if (found != null) paletteCache.put(key, found)
    colors.pair = found
    colors.bitmap = null
  }
  return colors
}

/** 横向渐变的卡片底。颜色变化只重画，不重组；整张卡飞走以后由展开层接着画。 */
fun Modifier.cardSurface(colors: CardColors, shape: Shape, anchors: CardAnchors = NoAnchors): Modifier = composed {
  val base = MaterialTheme.colorScheme.surfaceContainer
  val target = remember(colors.pair, base) { colors.pair?.let { cardGradient(it, base) } ?: (base to base) }
  val start = animateColorAsState(target.first, motionTween(), label = "cardStart")
  val end = animateColorAsState(target.second, motionTween(), label = "cardEnd")
  SideEffect { anchors.surface { start.value to end.value } }
  clip(shape).drawBehind { if (!anchors.lifted()) drawRect(Brush.horizontalGradient(listOf(start.value, end.value))) }
}

/** 从 [center] 处的头像往外晕开的底色，走到一半就回到中性底，长文字下面始终干净。 */
fun Modifier.avatarGlow(colors: CardColors, shape: Shape, center: DpOffset): Modifier = composed {
  val base = MaterialTheme.colorScheme.surfaceContainer
  val glow = animateColorAsState(remember(colors.pair, base) { colors.pair?.let { cardGradient(it, base).first } ?: base }, motionTween(), label = "glow")
  clip(shape).drawBehind {
    drawRect(base)
    drawRect(Brush.radialGradient(listOf(glow.value, glow.value.copy(alpha = 0f)), Offset(center.x.toPx(), center.y.toPx()), (size.width * .6f).coerceAtLeast(1f)))
  }
}

/** 文字压在封面上时垫的底色，取自封面：浅色模式就是封面自己的颜色，配深字；深色模式压暗、色相不变，配白字。 */
@Composable
fun CardColors.sheet(): State<Color> = sheet(pair?.first, "sheet")

/** 同一张封面的第二个颜色，大卡封面以下的部分用它和 [sheet] 做横向渐变。 */
@Composable
fun CardColors.sheetEnd(): State<Color> = sheet(pair?.second, "sheetEnd")

@Composable
private fun sheet(color: Color?, label: String): State<Color> {
  val colors = MaterialTheme.colorScheme
  val dark = colors.background.luminance() < .3f
  return animateColorAsState(color?.let { sheetColor(it, dark) } ?: if (dark) DeepNeutral else colors.surfaceContainer, motionTween(), label = label)
}

private val DeepNeutral = Color(0xFF17191C)

/** 只调明暗，不换色相；浅色模式里本来就够亮的封面颜色原样用。 */
internal fun sheetColor(color: Color, dark: Boolean): Color {
  var result = if (dark) lerp(color, Color.Black, .3f) else color
  if (dark) while (result.luminance() > .08f) result = lerp(result, Color.Black, .12f)
  else while (result.luminance() < .36f) result = lerp(result, Color.White, .1f)
  return result
}

/** 按“占的面积乘以鲜艳程度”挑两个差得够远的颜色。 */
internal fun mainColors(source: Bitmap): Pair<Color, Color>? {
  val bitmap = if (source.width > 48 || source.height > 48) source.scale(48, (48 * source.height / source.width).coerceIn(12, 72)) else source
  val pixels = IntArray(bitmap.width * bitmap.height)
  bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
  return mainColors(pixels)
}

internal fun mainColors(pixels: IntArray): Pair<Color, Color>? {
  class Bucket { var count = 0; var r = 0L; var g = 0L; var b = 0L; var saturation = 0f }
  val buckets = HashMap<Int, Bucket>()
  for (pixel in pixels) {
    if (pixel ushr 24 < 180) continue
    val r = pixel shr 16 and 255
    val g = pixel shr 8 and 255
    val b = pixel and 255
    val max = maxOf(r, g, b)
    if (max / 255f !in .10f..0.94f) continue
    buckets.getOrPut((r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4), ::Bucket).apply {
      count++
      this.r += r
      this.g += g
      this.b += b
      saturation += (max - minOf(r, g, b)) / max.toFloat()
    }
  }
  val ranked = buckets.values.sortedByDescending { it.count * (1f + it.saturation / it.count * .55f) }
    .map { Color((it.r / it.count).toInt(), (it.g / it.count).toInt(), (it.b / it.count).toInt()) }
  val first = ranked.firstOrNull() ?: return null
  return first to (ranked.firstOrNull { distance(it, first) >= 64f } ?: neighbour(first))
}

/**
 * 混进页面底色，保证卡片上的文字任何封面都看得清。
 * 参考 MusicOne MainSourceHomeArtworkGradient.kt 159-168 行，比例和明暗界限都是它的；掺多了底色就发灰。
 */
internal fun cardGradient(pair: Pair<Color, Color>, base: Color): Pair<Color, Color> {
  val dark = base.luminance() < .22f
  fun readable(color: Color): Color {
    var result = lerp(color, base, if (dark) .68f else .44f)
    if (dark) {
      while (result.luminance() > .13f) result = lerp(result, base, .18f)
      while (result.luminance() < .038f) result = lerp(result, Color.White, .05f)
    } else {
      while (result.luminance() < .26f) result = lerp(result, Color.White, .12f)
    }
    return result
  }
  return readable(pair.first) to readable(pair.second)
}

private fun neighbour(color: Color): Color {
  val max = maxOf(color.red, color.green, color.blue)
  val min = minOf(color.red, color.green, color.blue)
  val span = max - min
  val hue = when {
    span < .001f -> 0f
    max == color.red -> 60f * (((color.green - color.blue) / span + 6f) % 6f)
    max == color.green -> 60f * ((color.blue - color.red) / span + 2f)
    else -> 60f * ((color.red - color.green) / span + 4f)
  }
  // 黑白封面没有色相可转，只换明度，不凭空染色。
  val saturation = if (max <= 0f) 0f else span / max
  return Color.hsv((hue + 24f) % 360f, saturation.coerceAtMost(.82f), (max * .82f).coerceIn(.2f, .88f))
}

private fun distance(a: Color, b: Color): Float {
  val r = (a.red - b.red) * 255f
  val g = (a.green - b.green) * 255f
  val bl = (a.blue - b.blue) * 255f
  return sqrt(r * r + g * g + bl * bl)
}

/** 用实际底色判断黑白字，避免自定义背景与系统深浅模式相反。 */
fun sheetInk(sheet: Color): Color = if (sheet.luminance() > .179f) Color.Black else Color.White

@Composable
internal fun CardColors.cardInk(): Color {
  val base = MaterialTheme.colorScheme.surfaceContainer
  return sheetInk(pair?.let { cardGradient(it, base).first } ?: base)
}

/** 文字压在图片上时，按居中裁切后的文字区选墨色。普通卡片的渐变底不参与这里的判断。 */
class CoverTextTone internal constructor(private val colors: CardColors) {
  private var area by mutableStateOf(IntSize.Zero)
  private var label by mutableStateOf(IntSize.Zero)
  private var sample by mutableStateOf<Bitmap?>(null)
  val bounds = Modifier.onSizeChanged { area = it }
  val words = Modifier.onSizeChanged { label = it }

  fun feed(image: Bitmap) {
    colors.feed(image)
    if (sample == null && !image.isRecycled) sample = image.scale(48, (48 * image.height / image.width).coerceIn(1, 96))
  }

  /** 复用原来的底部渐变。只在取色底与原图明暗相反时校正，避免深色封面被浅色主题洗白。 */
  @Composable
  fun background(base: Color): Color {
    val image = sample
    val local = remember(image, area, label) {
      if (image == null || area.width <= 0 || area.height <= 0 || label.width <= 0 || label.height <= 0) null
      else {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        textRegionColor(pixels, image.width, image.height, area, label)
      }
    } ?: return base
    return if (sheetInk(local) == sheetInk(base)) base else local
  }
}

@Composable
fun rememberCoverTextTone(colors: CardColors) = remember(colors) { CoverTextTone(colors) }

internal fun textRegionColor(pixels: IntArray, width: Int, height: Int, area: IntSize, label: IntSize): Color {
  val scale = maxOf(area.width / width.toFloat(), area.height / height.toFloat())
  val left = (width - area.width / scale) / 2
  val bottom = (height + area.height / scale) / 2
  var red = 0L
  var green = 0L
  var blue = 0L
  var count = 0
  // 跳过内边距，按实际文字框取样。上半部分是标题，优先保证标题可读。
  for (y in 0 until 10) for (x in 0 until 18) {
    val px = (left + label.width * (.1f + .8f * x / 17) / scale).toInt().coerceIn(0, width - 1)
    val py = (bottom - label.height * (.2f + .6f * y / 9) / scale).toInt().coerceIn(0, height - 1)
    val pixel = pixels[py * width + px]
    val weight = if (y >= 5) 2 else 1
    red += (pixel shr 16 and 255) * weight
    green += (pixel shr 8 and 255) * weight
    blue += (pixel and 255) * weight
    count += weight
  }
  return Color((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}
