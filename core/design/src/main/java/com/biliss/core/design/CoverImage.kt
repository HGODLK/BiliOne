package com.biliss.core.design

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.biliss.core.bili.DevicePerformancePolicy
import com.biliss.core.bili.UrlPolicy

/** 视频失效后 B 站给的那张固定兜底图：照常显示，只是不拿它取色。 */
fun isFallbackCover(url: String): Boolean = MissingCover in url

private const val MissingCover = "be27fd62c99036dce67efface486fb0a88ffed06"

/** 请求服务端裁好的小图；始终从原始路径重建后缀，避免在已缩小的图上再放大。 */
fun sizedImageUrl(rawUrl: String?, width: Int, height: Int, crop: Boolean = true): String? {
  // 已缓存视频的封面在本机。
  if (rawUrl?.startsWith("file://") == true) return rawUrl
  val url = rawUrl?.let(UrlPolicy::normalizeImageUrl) ?: return null
  if (!url.contains("hdslb.com/")) return url
  val base = url.substringBefore('?').substringBefore('@')
  return base + if (crop) "@${width}w_${height}h_1c.webp" else "@${width}w.webp"
}

private fun coverRequest(context: Context, url: String?, width: Int, height: Int, crop: Boolean): ImageRequest {
  val size = DevicePerformancePolicy.imageRequestSize(width, height)
  return ImageRequest.Builder(context)
    .data(sizedImageUrl(url, size.width, size.height, crop))
    .size(size.width, size.height)
    .precision(Precision.INEXACT)
    // 封面会进入毛玻璃和转场图层，软件位图可避免录制时回读显存。
    .allowHardware(false)
    .crossfade(160)
    .build()
}

/** 先把这张图下到本机，不占内存；以后用同样的尺寸请求就直接读。 */
suspend fun prefetchCover(context: Context, url: String, width: Int, height: Int, crop: Boolean = true) {
  SingletonImageLoader.get(context).execute(coverRequest(context, url, width, height, crop).newBuilder().memoryCachePolicy(CachePolicy.DISABLED).build())
}

/** 卡片和播放器封面必须用同一尺寸请求，转场时才能直接命中内存缓存。 */
@Composable
fun CoverImage(
  url: String?,
  modifier: Modifier = Modifier,
  width: Int = 672,
  height: Int = 378,
  crop: Boolean = true,
  contentScale: ContentScale = ContentScale.Crop,
  /** 叠在另一张图上时关闭占位底色。 */
  background: Boolean = true,
  alignment: Alignment = Alignment.Center,
  /** 图片显示出来后交出位图，卡片用它取色。 */
  onImage: ((Bitmap) -> Unit)? = null,
) {
  val context = LocalContext.current
  val request =
    remember(context, url, width, height, crop) {
      coverRequest(context, url, width, height, crop)
    }
  AsyncImage(
    model = request,
    contentDescription = null,
    modifier = if (background) modifier.background(MaterialTheme.colorScheme.surfaceVariant) else modifier,
    contentScale = contentScale,
    alignment = alignment,
    onSuccess = onImage?.let { take -> { shown -> (shown.result.image as? BitmapImage)?.bitmap?.let(take) } },
  )
}

@Composable
fun Avatar(url: String?, size: Dp, modifier: Modifier = Modifier, onImage: ((Bitmap) -> Unit)? = null) {
  Box(modifier.size(size).clip(CircleShape)) {
    CoverImage(url, Modifier.size(size), width = 160, height = 160, onImage = onImage)
  }
}
