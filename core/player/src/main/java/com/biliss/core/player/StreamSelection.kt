package com.biliss.core.player

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import com.biliss.core.bili.AudioStream
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.VideoPage
import com.biliss.core.bili.VideoStream
import com.biliss.core.settings.AdvancedAudioPriority
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.DeviceMediaCapabilities
import com.biliss.core.settings.PreferredResolutionMode

/** 按设备解码能力过滤画质与高级音轨；用户的实验性解锁可以越过设备声明。 */
class StreamCapabilityFilter(context: Context) {
  private val capabilities by lazy { DeviceMediaCapabilities.detect(context) }
  private val supported = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
  private val decoders by lazy {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder }
  }

  fun isSupported(stream: VideoStream, settings: AppSettings): Boolean {
    if (stream.id == QUALITY_DOLBY_VISION) {
      return settings.unlockDolbyVision || capabilities.supportsDolbyVision
    }
    if (stream.id == QUALITY_HDR && !capabilities.supportsHdr10) return false
    val height = effectiveStreamHeight(stream)
    val width = stream.width.takeIf { it > 0 } ?: (height * 16 / 9)
    val mime =
      when (stream.codecId) {
        7 -> MediaFormat.MIMETYPE_VIDEO_AVC
        12 -> MediaFormat.MIMETYPE_VIDEO_HEVC
        13 -> MediaFormat.MIMETYPE_VIDEO_AV1
        else -> return true
      }
    return supported.getOrPut("$mime:${width}x$height@${stream.frameRate}") {
      runCatching { decoders.any { codec -> codec.accepts(mime, width, height, stream.frameRate) } }
        .getOrDefault(true)
    }
  }

  private fun android.media.MediaCodecInfo.accepts(mime: String, w: Int, h: Int, fps: Float) =
    supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
      runCatching {
          val video = getCapabilitiesForType(mime).videoCapabilities ?: return@runCatching false
          if (fps > 0f) video.areSizeAndRateSupported(w, h, fps.toDouble())
          else video.isSizeSupported(w, h)
        }
        .getOrDefault(false)

  fun filter(data: PlayUrlData, settings: AppSettings): PlayUrlData {
    val streams =
      data.streams
        .filter { isSupported(it, settings) }
        .ifEmpty { data.streams.filter { it.id != QUALITY_HDR && it.id != QUALITY_DOLBY_VISION }.takeLast(1) }
        .ifEmpty { data.streams.take(1) }
    val dolby = capabilities.supportsDolbyAtmos || settings.unlockDolbyAtmos
    val hiRes = capabilities.supportsHiRes || settings.unlockHiRes
    return data.copy(
      streams = streams,
      currentStreamIndex = BiliVideoApi.defaultStreamIndex(streams),
      dolbyAudioUrl = data.dolbyAudioUrl.takeIf { dolby },
      dolbyAudio = data.dolbyAudio.takeIf { dolby },
      hiResAudioUrl = data.hiResAudioUrl.takeIf { hiRes },
      hiResAudio = data.hiResAudio.takeIf { hiRes },
    )
  }

}

/** 设置所选地区的主线优先，备用线路优先同运营商。 */
fun PlayUrlData.withPreferredCdn(host: String): PlayUrlData {
  fun video(stream: VideoStream): VideoStream =
    prioritizeCdnUrls(stream.url, stream.backupUrls, host).let {
      stream.copy(url = it.primary, backupUrls = it.backups)
    }
  fun audio(stream: AudioStream?): AudioStream? =
    stream?.let { source ->
      prioritizeCdnUrls(source.url, source.backupUrls, host).let {
        source.copy(url = it.primary, backupUrls = it.backups)
      }
    }
  val standard = audio(dashAudio)
  val dolby = audio(dolbyAudio)
  val hiRes = audio(hiResAudio)
  return copy(
    streams = streams.map(::video),
    dashAudio = standard,
    dolbyAudio = dolby,
    hiResAudio = hiRes,
    dashAudioUrl = standard?.url ?: dashAudioUrl,
    dolbyAudioUrl = dolby?.url ?: dolbyAudioUrl,
    hiResAudioUrl = hiRes?.url ?: hiResAudioUrl,
  )
}

/** 当前画质换到下一条备用线路；没有备用时返回 null。 */
fun PlayUrlData.rotateCdn(): PlayUrlData? = nextAvailableCdn(emptySet())

internal fun PlayUrlData.nextAvailableCdn(failed: Set<String>): PlayUrlData? {
  val stream = streams.getOrNull(currentStreamIndex) ?: return null
  val backups = stream.backupUrls.filter { it.isNotBlank() && it != stream.url }.distinct()
  val next = backups.firstOrNull { it !in failed } ?: return null
  val rotated = stream.copy(url = next, backupUrls = (backups - next) + listOfNotNull(stream.url.takeIf(String::isNotBlank)))
  return copy(streams = streams.toMutableList().also { it[currentStreamIndex] = rotated })
}

fun preferredPremiumAudio(data: PlayUrlData, settings: AppSettings): PremiumAudioMode? {
  if (!settings.advancedAudioEnabled) return null
  val order =
    when (settings.advancedAudioPriority) {
      AdvancedAudioPriority.DOLBY -> listOf(PremiumAudioMode.DOLBY, PremiumAudioMode.HI_RES)
      AdvancedAudioPriority.HI_RES -> listOf(PremiumAudioMode.HI_RES, PremiumAudioMode.DOLBY)
    }
  return order.firstOrNull(data::supportsPremiumAudio)
}

fun resolvePlaybackPage(
  requestedPage: VideoPage?,
  defaultCid: Long,
  pages: List<VideoPage>,
  trustRequestedPage: Boolean = false,
): VideoPage? =
  // PGC 的 getVideoInfo().pages 偶尔不包含已由剧集接口选出的 cid；只有番剧调用方
  // 明确声明信任该页时才绕过普通多 P 页面校验。
  requestedPage?.takeIf { requested ->
    requested.cid > 0L &&
      (trustRequestedPage || pages.any { it.cid == requested.cid })
  }
    ?: pages.firstOrNull { it.cid == defaultCid }

fun resolvePlaybackDurationSeconds(
  selectedPage: VideoPage?,
  totalDurationSeconds: Long,
): Long = selectedPage?.durationSeconds?.takeIf { it > 0L } ?: totalDurationSeconds

fun selectPreferredStreamIndex(
  streams: List<VideoStream>,
  mode: PreferredResolutionMode,
  isSupported: (VideoStream) -> Boolean = { true },
): Int {
  if (streams.isEmpty()) return 0
  val supported =
    streams.indices.filter { isSupported(streams[it]) }.ifEmpty { streams.indices.toList() }

  fun firstAvailable(vararg ids: Int): Int? {
    ids.forEach { id ->
      supported
        .firstOrNull { streams[it].id == id }
        ?.let {
          return it
        }
    }
    return null
  }

  fun highest(indices: List<Int>): Int =
    indices.maxWithOrNull(
      compareBy<Int> { effectiveStreamHeight(streams[it]) }
        .thenBy { streams[it].frameRate }
        .thenBy { streams[it].id }
    ) ?: 0

  fun lowest(indices: List<Int>): Int =
    indices.minWithOrNull(
      compareBy<Int> { effectiveStreamHeight(streams[it]) }
        .thenBy { streams[it].frameRate }
        .thenBy { streams[it].id }
    ) ?: 0

  return when (mode) {
    PreferredResolutionMode.EXTREME -> highest(supported)
    PreferredResolutionMode.ULTRA_HIGH ->
      firstAvailable(116, 112, 80, 74, 64, 32, 16) ?: highest(supported)
    PreferredResolutionMode.HIGH -> firstAvailable(80, 74, 64, 32, 16) ?: lowest(supported)
    PreferredResolutionMode.MEDIUM -> firstAvailable(64, 32, 16) ?: lowest(supported)
    PreferredResolutionMode.LOW -> firstAvailable(32, 16) ?: lowest(supported)
  }
}

fun effectiveStreamHeight(stream: VideoStream): Int =
  stream.height.takeIf { it > 0 }
    ?: when (stream.id) {
      127 -> 4320
      120,
      125,
      126 -> 2160
      80,
      112,
      116 -> 1080
      64,
      74 -> 720
      32 -> 480
      16 -> 360
      else -> 0
    }

private const val QUALITY_HDR = 125
private const val QUALITY_DOLBY_VISION = 126

/** 需要系统合成器直接显示的高动态范围画质。 */
fun isHighRange(qualityId: Int?): Boolean = qualityId == QUALITY_HDR || qualityId == QUALITY_DOLBY_VISION
