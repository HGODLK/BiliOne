package com.biliss.core.offline

import android.content.Context
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.VideoCollection
import com.biliss.core.bili.VideoCollectionEpisode
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.bili.VideoStream
import com.biliss.core.bili.VideoSubtitleTrack
import com.biliss.core.player.LoadedMedia
import com.biliss.core.player.OfflineMedia
import com.biliss.core.player.OfflineSource
import com.biliss.core.player.PlaybackIdentity
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.PreparedSubtitle
import com.biliss.core.player.resumePosition
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 播放器和页面看到的离线内容：有缓存就用本地的，断网时还能给出标题和选集。 */
class OfflineLibrary(private val context: Context) : OfflineSource {
  private val manager by lazy { OfflineManager.get(context) }

  override suspend fun resolve(request: PlaybackRequest): LoadedMedia? {
    if (request.online) return null
    val entry = findEntry(manager.entries(), request.videoUrl, request.page?.cid) ?: return null
    manager.awaitReady()
    if (!manager.playable(entry)) return null
    val target = entry.request
    val identity = PlaybackIdentity(target.aid, target.bvid, target.cid, target.episodeId, target.seasonId, target.seasonType)
    return LoadedMedia(
      identity = identity,
      playData = PlayUrlData(dashAudioUrl = null, premiumAudioMode = entry.audio, streams = listOf(VideoStream(entry.qualityId, entry.qualityLabel, "", 0, "")), currentStreamIndex = 0,
        durationMs = target.durationMs, chapters = entry.chapters),
      positionMs = resumePosition(context, request, identity, target.durationMs, 0L),
      subtitles = entry.subtitles.mapNotNull { subtitle ->
        val file = File(manager.root, subtitle.path).takeIf(File::isFile) ?: return@mapNotNull null
        PreparedSubtitle(VideoSubtitleTrack(subtitle.id, subtitle.language, subtitle.label, "", 0, 0, 0, target.aid, target.cid, target.bvid), file, temporary = false)
      },
      offline = OfflineMedia(entry.videoUrl, entry.videoMime, manager.cacheKey(entry.videoTrack), entry.audioUrl, entry.audioMime, manager.cacheKey(entry.audioTrack), manager.readOnlySource()),
    )
  }

  override suspend fun danmaku(identity: PlaybackIdentity): List<DanmakuItem>? {
    val path = manager.entries().firstOrNull { it.request.cid == identity.cid }?.danmakuPath?.ifBlank { null } ?: return null
    val file = File(manager.root, path)
    return withContext(Dispatchers.IO) { runCatching { decodeDanmaku(file.readText()) }.getOrNull() }
  }

  override fun video(bvid: String, aid: Long): VideoInfo? = offlineVideo(manager.entries(), bvid, aid) { it.cover(manager.root) }

  override fun season(seasonId: Long, episodeId: Long): BangumiSeason? = offlineSeason(manager.entries(), seasonId, episodeId) { it.cover(manager.root) }
}

/** 没指明分 P 时取最靠前的一个。 */
internal fun findEntry(entries: List<OfflineEntry>, url: String, cid: Long?): OfflineEntry? {
  val episode = BiliVideoApi.bangumiEpisodeId(url)
  val id = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
  return entries.filter { entry ->
    val request = entry.request
    if (episode != null) request.kind == OfflineKind.BANGUMI && request.episodeId == episode
    else request.kind == OfflineKind.VIDEO && (request.bvid == id || id == "av${request.aid}") && (cid == null || request.cid == cid)
  }.minByOrNull { it.request.number }
}

internal fun offlineVideo(entries: List<OfflineEntry>, bvid: String, aid: Long, cover: (OfflineEntry) -> String): VideoInfo? {
  val videos = entries.filter { it.request.kind == OfflineKind.VIDEO }
  val parts = videos.filter { it.request.bvid == bvid && bvid.isNotBlank() || it.request.aid == aid && aid > 0 }.sortedBy { it.request.number }
  val first = parts.firstOrNull() ?: return null
  val request = first.request
  val collection = request.collectionId.takeIf { it > 0 }?.let { id ->
    VideoCollection(id, request.title, videos.filter { it.request.collectionId == id }.sortedBy { it.request.number }.map {
      val item = it.request
      VideoCollectionEpisode(item.aid, item.bvid, item.cid, item.part, cover(it), item.durationMs / 1000, item.uploader, "", 0L, 0L, 0L, 0L)
    })
  }
  return VideoInfo(request.bvid, request.aid, request.cid, if (collection != null) request.part else request.title, cover(first), request.uploader, "", 0L, request.durationMs / 1000,
    0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, "", if (collection != null) listOf(VideoPage(1, request.cid, request.part, request.durationMs / 1000))
      else parts.map { VideoPage(it.request.number, it.request.cid, it.request.part, it.request.durationMs / 1000) }, collection)
}

internal fun offlineSeason(entries: List<OfflineEntry>, seasonId: Long, episodeId: Long, cover: (OfflineEntry) -> String): BangumiSeason? {
  val all = entries.filter { it.request.kind == OfflineKind.BANGUMI }
  val id = seasonId.takeIf { it > 0 } ?: all.firstOrNull { it.request.episodeId == episodeId }?.request?.seasonId ?: return null
  val episodes = all.filter { it.request.seasonId == id }.sortedBy { it.request.number }
  val first = episodes.firstOrNull() ?: return null
  return BangumiSeason(id, 0L, first.request.title, cover(first), "", "", emptyList(), emptyList(), "", null, 0L, 0L, 0L, 0L, false,
    episodes.map { val item = it.request; BangumiEpisode(item.episodeId, item.aid, item.bvid, item.cid, "", item.part, cover(it), item.durationMs / 1000) },
    emptyList(), emptyList(), first.request.seasonType)
}
