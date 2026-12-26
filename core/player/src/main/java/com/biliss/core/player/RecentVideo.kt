package com.biliss.core.player

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 最近看的一个，供底栏“看到哪”使用。番剧影视带着 [seasonId]：[title] 是剧名，[uploader] 是第几话。
 */
data class RecentVideo(val bvid: String, val aid: Long, val title: String, val coverUrl: String, val uploader: String,
  val positionMs: Long, val durationMs: Long, val page: Int = 1, val cid: Long = 0L, val seasonId: Long = 0L, val episodeId: Long = 0L, val seasonType: Int = 0)

class RecentVideoStore private constructor(context: Context) {
  private val prefs = context.getSharedPreferences("recent_video", Context.MODE_PRIVATE)
  private val _video = MutableStateFlow(read())
  val video: StateFlow<RecentVideo?> = _video.asStateFlow()

  fun remember(video: RecentVideo) {
    if (video.bvid.isBlank() && video.seasonId <= 0L || video == _video.value) return
    _video.value = video
    prefs.edit().putString("bvid", video.bvid).putLong("aid", video.aid).putString("title", video.title)
      .putString("cover", video.coverUrl).putString("uploader", video.uploader).putLong("position", video.positionMs)
      .putLong("duration", video.durationMs).putInt("page", video.page).putLong("cid", video.cid)
      .putLong("season", video.seasonId).putLong("episode", video.episodeId).putInt("seasonType", video.seasonType).apply()
  }

  private fun read(): RecentVideo? {
    val bvid = prefs.getString("bvid", null) ?: return null
    return RecentVideo(bvid, prefs.getLong("aid", 0), prefs.getString("title", "").orEmpty(), prefs.getString("cover", "").orEmpty(),
      prefs.getString("uploader", "").orEmpty(), prefs.getLong("position", 0), prefs.getLong("duration", 0), prefs.getInt("page", 1), prefs.getLong("cid", 0),
      prefs.getLong("season", 0), prefs.getLong("episode", 0), prefs.getInt("seasonType", 0))
  }

  companion object {
    @Volatile private var instance: RecentVideoStore? = null
    fun get(context: Context): RecentVideoStore = instance ?: synchronized(this) {
      instance ?: RecentVideoStore(context.applicationContext).also { instance = it }
    }
  }
}
