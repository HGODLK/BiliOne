package com.biliss.app

import com.biliss.core.design.BundledFonts
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.GifDecoder
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ImageResult
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.bili.DevicePerformancePolicy
import com.biliss.core.offline.OfflineLibrary
import com.biliss.core.player.Offline
import com.biliss.core.settings.SettingsStore
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class BilissApplication : Application(), SingletonImageLoader.Factory {
  override fun onCreate() {
    super.onCreate()
    BundledFonts.initialize(this)
    DevicePerformancePolicy.configure(this)
    BiliHttpClient.init(this)
    AccountCenter.restore()
    Offline.source = OfflineLibrary(this)
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    // 先丢图片缓存，把内存留给播放器。
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) SingletonImageLoader.get(this).memoryCache?.clear()
  }

  override fun newImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context)
      .components {
        add(GifDecoder.Factory())
        add(ImageThrottle(context))
      }
      .apply {
        if (DevicePerformancePolicy.isConstrainedImageMode) {
          memoryCache(MemoryCache.Builder().maxSizeBytes(DevicePerformancePolicy.imageMemoryCacheBytes).build())
        }
      }
      .build()
}

/** 打开“限制图片加载速度”后同时最多解三张图，快速滑动时把主线程和显存让给动画。 */
private class ImageThrottle(context: Context) : Interceptor {
  private val settings = SettingsStore.get(context)
  private val gate = Semaphore(3)

  override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
    if (settings.state.value.limitImageLoadingSpeed) gate.withPermit { chain.proceed() } else chain.proceed()
}
