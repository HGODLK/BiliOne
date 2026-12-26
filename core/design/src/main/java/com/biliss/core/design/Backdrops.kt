package com.biliss.core.design

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations
import coil3.transform.Transformation

/** 用户自选的背景图。模糊图只算一次并进内存缓存，滚动时没有额外开销。 */
@Composable
fun BackgroundPicture(uri: String, blur: Boolean, transparency: Float, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val request = remember(context, uri, blur) {
    ImageRequest.Builder(context).data(uri).allowHardware(false).crossfade(220).apply {
      if (blur) size(240, 240).transformations(SoftBlur) else size(1600, 1600)
    }.build()
  }
  // 模糊后固定压一层底色保证文字清楚；不模糊时由用户自己定透明度。
  AsyncImage(request, null, modifier, contentScale = ContentScale.Crop, alpha = if (blur) .62f else 1f - transparency.coerceIn(0f, 1f))
}

/** 根页面最底层：主题底色，上面可以有一张用户自己的图。 */
@Composable
fun RootBackdrop(modifier: Modifier = Modifier) {
  val settings = LocalAppSettings.current
  Box(modifier.background(MaterialTheme.colorScheme.background)) {
    if (settings.homeBackgroundUri.isNotBlank())
      BackgroundPicture(settings.homeBackgroundUri, settings.homeBackgroundBlur, settings.homeBackgroundTransparency, Modifier.matchParentSize())
  }
}

/** 播放页的强调色，取自封面。 */
@Composable
fun rememberPlayerTone(url: String?): CoverTone = rememberCoverTone(url, LocalAppSettings.current.followPictureColor)

/** 播放页底色：自选图片优先，其次是跟着画面走的那一片颜色，见 [PicturePaper]。 */
@Composable
fun PlayerBackdrop(modifier: Modifier = Modifier) {
  val settings = LocalAppSettings.current
  val base = MaterialTheme.colorScheme.background
  if (settings.videoBackgroundUri.isNotBlank()) Box(modifier.background(base)) {
    BackgroundPicture(settings.videoBackgroundUri, settings.videoBackgroundBlur, settings.videoBackgroundTransparency, Modifier.matchParentSize())
  } else {
    val paper = LocalPicturePaper.current
    // 挨着画面的地方颜色最足，往下慢慢淡。
    Box(modifier.drawBehind {
      val color = paper?.takeIf { it.followed }?.color?.invoke() ?: return@drawBehind drawRect(base)
      drawRect(Brush.verticalGradient(listOf(color, lerp(color, base, .5f))))
      paper.glow.drawPaper(this, paper.playerBounds(), base)
    })
  }
}

/** 三遍盒式模糊，效果接近高斯；在小图上做，所有系统版本都能用。 */
internal object SoftBlur : Transformation() {
  override val cacheKey = "soft-blur-9"

  override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
    val width = input.width
    val height = input.height
    var source = IntArray(width * height)
    input.getPixels(source, 0, width, 0, 0, width, height)
    var target = IntArray(source.size)
    repeat(3) {
      blurLines(source, target, width, height, RADIUS)
      blurLines(target, source, height, width, RADIUS)
    }
    return Bitmap.createBitmap(source, width, height, Bitmap.Config.ARGB_8888)
  }

  private const val RADIUS = 9
}

/** 沿行做滑动平均并转置写出；连做两次就回到原来的方向。 */
internal fun blurLines(source: IntArray, target: IntArray, width: Int, height: Int, radius: Int) {
  val span = radius * 2 + 1
  for (y in 0 until height) {
    val row = y * width
    var r = 0
    var g = 0
    var b = 0
    fun at(x: Int) = source[row + x.coerceIn(0, width - 1)]
    for (x in -radius..radius) at(x).let { r += it shr 16 and 255; g += it shr 8 and 255; b += it and 255 }
    for (x in 0 until width) {
      target[x * height + y] = 0xFF shl 24 or (r / span shl 16) or (g / span shl 8) or b / span
      val add = at(x + radius + 1)
      val drop = at(x - radius)
      r += (add shr 16 and 255) - (drop shr 16 and 255)
      g += (add shr 8 and 255) - (drop shr 8 and 255)
      b += (add and 255) - (drop and 255)
    }
  }
}
