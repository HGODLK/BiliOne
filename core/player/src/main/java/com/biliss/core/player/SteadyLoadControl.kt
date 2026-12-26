package com.biliss.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl

/**
 * 提前攒够 50 秒再歇。播放清单是写在本地的文件，播放器会当成本地视频，默认只攒一秒，网络一抖就卡；
 * 这里把本地和网络的门槛设成一样，两边都不会误判。
 */
@OptIn(UnstableApi::class)
internal fun steadyLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
  .setBufferDurationsMs(BUFFER_MS, BUFFER_MS, 1_000, 2_000)
  .setTargetBufferBytes(BUFFER_BYTES)
  .setPrioritizeTimeOverSizeThresholds(false)
  .build()

internal const val BUFFER_MS = 50_000
/** 高码率视频先到这个数，不占太多内存。 */
private const val BUFFER_BYTES = 64 * 1024 * 1024
