package com.biliss.feature.settings

import android.content.Context
import androidx.compose.foundation.layout.size
import coil3.SingletonImageLoader
import com.biliss.core.player.PlaybackCache
import java.io.File
import kotlinx.coroutines.flow.filter

/** 可以重新生成的缓存：播放分片、图片、清单和字幕。登录、设置、离线内容不在其中。 */
internal object AppCache {
  private val directories = listOf("bili_dash", "bili_dash_preview", "bili_dash_music", "bili_subtitles")

  fun sizeBytes(context: Context): Long =
    (runCatching { PlaybackCache.sizeBytes(context) }.getOrDefault(0L)) +
      (runCatching { SingletonImageLoader.get(context).diskCache?.size }.getOrNull() ?: 0L) +
      directories.sumOf { name -> File(context.cacheDir, name).walkTopDown().filter(File::isFile).sumOf(File::length) }

  fun clear(context: Context) {
    // 播放缓存可能正被占用，清不掉不影响其余几项。
    runCatching { PlaybackCache.clear(context) }
    runCatching { SingletonImageLoader.get(context).run { memoryCache?.clear(); diskCache?.clear() } }
    directories.forEach { name -> File(context.cacheDir, name).listFiles()?.forEach(File::deleteRecursively) }
  }
}
