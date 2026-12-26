package com.biliss.core.offline

import android.content.Context
import com.biliss.core.bili.BiliDanmakuApi
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.bili.BiliReportApi
import com.biliss.core.bili.BiliSubtitleApi
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.VideoStream
import com.biliss.core.player.StreamCapabilityFilter
import com.biliss.core.player.withPreferredCdn
import com.biliss.core.settings.SettingsStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_COVER_BYTES = 8 * 1024 * 1024

/** 下载前的准备：取播放地址，并把封面、弹幕、字幕存到本地。都在后台线程调用。 */
internal class OfflineFetcher(context: Context) {
  private val filter = StreamCapabilityFilter(context)
  private val settings = SettingsStore.get(context)

  fun playData(request: OfflineRequest): PlayUrlData {
    val raw = (if (request.kind == OfflineKind.BANGUMI) BiliVideoApi.getBangumiPlayUrl(request.episodeId, request.cid) else BiliVideoApi.getPlayUrl(request.bvid, request.cid))
      ?: error("当前账号拿不到播放地址")
    return filter.filter(raw, settings.state.value).withPreferredCdn(settings.state.value.cdnRegionPreference.preferredHost)
  }

  fun prepare(entry: OfflineEntry, root: File): OfflineEntry {
    val request = entry.request
    val data = playData(request)
    val stream = pickStream(data.streams, entry.choice.qualityId) ?: error("没有可缓存的清晰度")
    val mode = entry.choice.audio?.takeIf(data::supportsPremiumAudio)
    val sound = data.copy(premiumAudioMode = mode)
    val directory = File(root, "metadata/${entry.id}").apply { mkdirs() }
    fun String.saved() = "metadata/${entry.id}/$this"
    return entry.copy(
      prepared = true, error = "", qualityId = stream.id, qualityLabel = stream.quality, audio = mode,
      videoUrl = stream.url, videoMime = stream.mimeType.ifBlank { "video/mp4" },
      audioUrl = sound.selectedAudioUrl().orEmpty(), audioMime = sound.selectedAudio()?.mimeType?.ifBlank { null } ?: "audio/mp4",
      chapters = runCatching { BiliReportApi.getPlayerPageInfo(request.aid, request.cid, request.durationMs, request.episodeId).chapters }.getOrDefault(entry.chapters),
      coverPath = if (runCatching { saveCover(request.coverUrl, File(directory, "cover.jpg")) }.getOrDefault(false)) "cover.jpg".saved() else entry.coverPath,
      danmakuPath = if (!entry.choice.danmaku) "" else runCatching {
        File(directory, "danmaku.json").writeText(encodeDanmaku(BiliDanmakuApi.getDanmaku(request.cid, request.durationMs / 1000)))
        "danmaku.json".saved()
      }.getOrDefault(entry.danmakuPath),
      subtitles = if (!entry.choice.subtitles) emptyList() else runCatching { saveSubtitles(request, directory) { it.saved() } }.getOrDefault(entry.subtitles),
    )
  }

  private fun saveCover(url: String, file: File): Boolean {
    val address = if (url.startsWith("//")) "https:$url" else url.replaceFirst("http://", "https://")
    if (!address.startsWith("https://")) return false
    BiliHttpClient.getPublic(address).use { response ->
      val body = response.body ?: return false
      if (!response.isSuccessful || body.contentLength() > MAX_COVER_BYTES) return false
      val bytes = body.bytes()
      if (bytes.isEmpty() || bytes.size > MAX_COVER_BYTES) return false
      file.writeBytes(bytes)
      return true
    }
  }

  private fun saveSubtitles(request: OfflineRequest, directory: File, saved: (String) -> String): List<OfflineSubtitle> =
    BiliSubtitleApi.getCatalog(request.aid, request.cid, request.bvid).tracks.mapNotNull { track ->
      runCatching {
        val name = "subtitle_${track.id.filter(Char::isLetterOrDigit).take(48).ifBlank { "track" }}.vtt"
        val cues = BiliSubtitleApi.getDocument(track, request.bvid, request.aid, request.cid)
        File(directory, name).writeText(BiliSubtitleApi.toWebVtt(cues))
        OfflineSubtitle(track.id, track.languageLabel, track.language, saved(name))
      }.getOrNull()
    }
}

/** 没有所选清晰度时取低一档里最高的。 */
internal fun pickStream(streams: List<VideoStream>, wanted: Int): VideoStream? =
  streams.firstOrNull { it.id == wanted } ?: streams.filter { it.id < wanted }.maxByOrNull { it.id } ?: streams.minByOrNull { it.id }

/** 同一文件换了签名或线路时路径不变，已下载的部分可以接着用。 */
internal fun sameFile(old: String, new: String): Boolean = old.isNotBlank() && old.substringBefore('?').substringAfterLast('/') == new.substringBefore('?').substringAfterLast('/')

internal fun encodeDanmaku(items: List<DanmakuItem>): String = JSONArray(items.map {
  JSONObject().put("t", it.timeMs).put("m", it.type).put("s", it.fontSize).put("c", it.color).put("x", it.content).put("i", it.sourceId.orEmpty()).put("g", it.colorful)
    .put("b", it.isBidirectional)
}).toString()

internal fun decodeDanmaku(text: String): List<DanmakuItem> {
  val array = JSONArray(text)
  return (0 until array.length()).mapNotNull(array::optJSONObject).map {
    DanmakuItem(it.optLong("t"), it.optInt("m", 1), it.optInt("s", 25), it.optInt("c", 0xFFFFFF), it.optString("x"), sourceId = it.optString("i").ifBlank { null },
      colorful = it.optInt("g"), isBidirectional = it.optBoolean("b"))
  }
}
