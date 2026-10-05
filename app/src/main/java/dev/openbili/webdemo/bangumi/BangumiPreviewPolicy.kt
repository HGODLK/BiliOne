package dev.openbili.webdemo.bangumi

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import dev.openbili.webdemo.api.PlayUrlData
import dev.openbili.webdemo.selectPreferredStreamIndex
import dev.openbili.webdemo.settings.PreferredResolutionMode

/** 预览只暴露选中的中等画质，避免 DASH 默认选轨重新升级到高码率。 */
internal fun bangumiPreviewPlayData(data: PlayUrlData): PlayUrlData {
  val index = selectPreferredStreamIndex(data.streams, PreferredResolutionMode.MEDIUM)
  return data.copy(
    streams = data.streams.getOrNull(index)?.let(::listOf).orEmpty(),
    currentStreamIndex = 0,
    dolbyAudioUrl = null,
    hiResAudioUrl = null,
    dolbyAudio = null,
    hiResAudio = null,
    premiumAudioMode = null,
  )
}

/** 头图无需长时间预缓冲；本地 MPD 与网络回退源使用相同的内存预算。 */
@OptIn(UnstableApi::class)
internal fun bangumiPreviewLoadControl(constrained: Boolean): DefaultLoadControl =
  DefaultLoadControl.Builder()
    .setBufferDurationsMs(1_500, if (constrained) 5_000 else 10_000, 500, 1_000)
    .setTargetBufferBytes((if (constrained) 8 else 16) * 1024 * 1024)
    .setPrioritizeTimeOverSizeThresholds(false)
    .setBackBuffer(0, false)
    .build()
