package com.biliss.core.offline

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.VideoChapter
import org.json.JSONArray
import org.json.JSONObject

/** 缓存清单。常驻内存，每次改动整体写回；只在主线程使用。 */
class OfflineStore(context: Context) {
  private val prefs: SharedPreferences = context.getSharedPreferences("offline_media", Context.MODE_PRIVATE)
  var entries: List<OfflineEntry> = read()
    private set

  fun entry(id: String): OfflineEntry? = entries.firstOrNull { it.id == id }

  fun nextOrder(): Long = (entries.maxOfOrNull(OfflineEntry::order) ?: 0L) + 1L

  fun put(entry: OfflineEntry) = write(if (entry(entry.id) == null) entries + entry else entries.map { if (it.id == entry.id) entry else it })

  /** 只改仍在清单里的条目；异步任务回来时条目可能已被删掉。 */
  fun edit(id: String, change: (OfflineEntry) -> OfflineEntry) {
    entry(id)?.let { put(change(it)) }
  }

  fun remove(ids: Set<String>) = write(entries.filterNot { it.id in ids })

  var wifiOnly: Boolean
    get() = prefs.getBoolean("wifi_only", true)
    set(value) = prefs.edit { putBoolean("wifi_only", value) }

  val placeId: String
    get() = prefs.getString("place", InternalStorage) ?: InternalStorage
  val placeRoot: String
    get() = prefs.getString("root", "").orEmpty()

  /** 迁移的最后一步，必须立即落盘。 */
  fun movedTo(place: StoragePlace) = prefs.edit(commit = true) { putString("place", place.id).putString("root", place.root.absolutePath) }

  private fun write(next: List<OfflineEntry>) {
    entries = next
    prefs.edit { putString("entries", JSONArray(next.map(::encode)).toString()) }
  }

  private fun read(): List<OfflineEntry> = runCatching {
    JSONArray(prefs.getString("entries", "[]")).objects().mapNotNull { runCatching { decode(it) }.getOrNull() }
  }.getOrDefault(emptyList())
}

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

private fun audioMode(name: String) = PremiumAudioMode.entries.firstOrNull { it.name == name }

internal fun encode(entry: OfflineEntry): JSONObject {
  val request = entry.request
  return JSONObject()
    .put("kind", request.kind.name).put("title", request.title).put("part", request.part).put("cover", request.coverUrl).put("bvid", request.bvid)
    .put("aid", request.aid).put("cid", request.cid).put("number", request.number).put("duration", request.durationMs).put("collection", request.collectionId)
    .put("season", request.seasonId).put("seasonType", request.seasonType).put("episode", request.episodeId).put("uploader", request.uploader).put("vip", request.requiresVip)
    .put("wantQuality", entry.choice.qualityId).put("wantQualityLabel", entry.choice.qualityLabel).put("wantAudio", entry.choice.audio?.name.orEmpty())
    .put("wantDanmaku", entry.choice.danmaku).put("wantSubtitles", entry.choice.subtitles)
    .put("mid", entry.accountMid).put("order", entry.order).put("created", entry.createdAt).put("valid", entry.validUntil).put("prepared", entry.prepared)
    .put("paused", entry.paused).put("revoked", entry.revoked).put("error", entry.error).put("quality", entry.qualityId).put("qualityLabel", entry.qualityLabel)
    .put("audio", entry.audio?.name.orEmpty()).put("videoUrl", entry.videoUrl).put("videoMime", entry.videoMime).put("audioUrl", entry.audioUrl).put("audioMime", entry.audioMime)
    .put("coverPath", entry.coverPath).put("danmakuPath", entry.danmakuPath)
    .put("subtitles", JSONArray(entry.subtitles.map { JSONObject().put("id", it.id).put("label", it.label).put("language", it.language).put("path", it.path) }))
    .put("chapters", JSONArray(entry.chapters.map { JSONObject().put("start", it.startMs).put("end", it.endMs).put("title", it.title).put("image", it.imageUrl.orEmpty()) }))
}

internal fun decode(json: JSONObject): OfflineEntry = OfflineEntry(
  request = OfflineRequest(OfflineKind.valueOf(json.getString("kind")), json.getString("title"), json.optString("part"), json.optString("cover"), json.optString("bvid"),
    json.optLong("aid"), json.getLong("cid"), json.optInt("number", 1), json.optLong("duration"), json.optLong("collection"), json.optLong("season"), json.optInt("seasonType"),
    json.optLong("episode"), json.optString("uploader"), json.optBoolean("vip")),
  choice = OfflineChoice(json.optInt("wantQuality"), json.optString("wantQualityLabel"), audioMode(json.optString("wantAudio")), json.optBoolean("wantDanmaku", true),
    json.optBoolean("wantSubtitles", true)),
  accountMid = json.optLong("mid"), order = json.optLong("order"), createdAt = json.optLong("created"), validUntil = json.optLong("valid", Long.MAX_VALUE),
  prepared = json.optBoolean("prepared"), paused = json.optBoolean("paused"), revoked = json.optBoolean("revoked"), error = json.optString("error"),
  qualityId = json.optInt("quality"), qualityLabel = json.optString("qualityLabel"), audio = audioMode(json.optString("audio")),
  videoUrl = json.optString("videoUrl"), videoMime = json.optString("videoMime", "video/mp4"), audioUrl = json.optString("audioUrl"), audioMime = json.optString("audioMime", "audio/mp4"),
  coverPath = json.optString("coverPath"), danmakuPath = json.optString("danmakuPath"),
  subtitles = json.optJSONArray("subtitles").objects().map { OfflineSubtitle(it.optString("id"), it.optString("label"), it.optString("language"), it.optString("path")) },
  chapters = json.optJSONArray("chapters").objects().map { VideoChapter(it.optLong("start"), it.optLong("end"), it.optString("title"), it.optString("image").ifBlank { null }) },
)
