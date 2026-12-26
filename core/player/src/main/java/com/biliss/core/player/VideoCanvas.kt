package com.biliss.core.player

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import androidx.media3.common.Player
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** 只绑定当前宿主。切换清晰度或 HDR 时保留同一块直出画布。 */
class VideoCanvas internal constructor(private val player: Player) {
  private var lastSample: Bitmap? = null
  private var sampledAt = 0L
  private val copying = kotlinx.coroutines.sync.Mutex()

  private var preview: TextureView? = null
  private var direct: SurfaceView? = null
  private var generation = 0L

  internal fun reset() {
    generation++
    lastSample = null
  }

  /** 下一页抢占播放器时只作底图，定格和转屏仍取全尺寸。 */
  fun recentPicture(): Bitmap? = lastSample?.takeIf { android.os.SystemClock.uptimeMillis() - sampledAt < 300L }

  /** 直接交给系统显示的画面用系统自己的截法，也取不到就给 null。 */
  suspend fun capture(width: Int): Bitmap? {
    if (direct == null) return previewFrame(width)
    // 直出时玻璃和氛围光一起用同一帧，避免两个 PixelCopy 排队。转屏、交接的大图单独取。
    if (width > SAMPLE_WIDTH) {
      val token = generation
      return copySurface(width)?.takeIf { token == generation }
    }
    copying.lock()
    try {
      val token = generation
      val now = android.os.SystemClock.uptimeMillis()
      val image = lastSample?.takeIf { now - sampledAt < SAMPLE_WINDOW } ?: run {
        val next = copySurface(SAMPLE_WIDTH) ?: return null
        if (token != generation) return null
        lastSample = next
        sampledAt = now
        next
      }
      if (width >= image.width) return image
      return Bitmap.createScaledBitmap(image, width, (image.height * width / image.width).coerceAtLeast(1), true)
    } finally {
      copying.unlock()
    }
  }

  /** 页面换手时允许旧宿主已提交的请求完成，只交还调用页，不写入新画面缓存。 */
  suspend fun outgoingPicture(width: Int): Bitmap? = copySurface(width)

  private suspend fun copySurface(width: Int): Bitmap? {
    val view = direct?.takeIf { Build.VERSION.SDK_INT >= 24 && it.holder.surface?.isValid == true && it.width > 0 && it.height > 0 } ?: return null
    val scale = (width / view.width.toFloat()).coerceAtMost(1f)
    val into = Bitmap.createBitmap((view.width * scale).toInt().coerceAtLeast(1), (view.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { wait ->
      runCatching { PixelCopy.request(view, into, { result -> if (wait.isActive) wait.resume(into.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper())) }
        .onFailure { if (wait.isActive) wait.resume(null) }
    }
  }

  /** 系统允许画面比普通内容亮多少倍；0 为不限制，Android 15 以下由系统自己决定。 */
  fun headroom(times: Float) {
    if (Build.VERSION.SDK_INT >= 35) direct?.setDesiredHdrHeadroom(times)
  }

  /** 只有收藏夹预览用纹理，交给播放页前同步保留最后一帧。 */
  fun previewFrame(width: Int): Bitmap? {
    val view = preview?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return null
    val w = minOf(view.width, width)
    return runCatching { view.getBitmap(w, (w * view.height / view.width).coerceAtLeast(1)) }.getOrNull()
  }

  fun attachPreview(view: TextureView) {
    if (preview === view) return
    reset()
    direct = null
    preview = view
    player.setVideoTextureView(view)
  }

  fun detachPreview(view: TextureView) {
    if (preview !== view) return
    reset()
    preview = null
    player.clearVideoTextureView(view)
  }

  fun attach(view: SurfaceView) {
    if (direct === view) return
    reset()
    preview = null
    direct = view
    player.setVideoSurfaceView(view)
  }

  fun detach(view: SurfaceView) {
    if (direct !== view) return
    reset()
    direct = null
    player.clearVideoSurfaceView(view)
  }
}

private const val SAMPLE_WIDTH = 192
private const val SAMPLE_WINDOW = 42L
