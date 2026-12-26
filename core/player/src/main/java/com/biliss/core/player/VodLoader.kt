package com.biliss.core.player

import android.content.Context
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.BiliReportApi
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.PlayerPageInfo
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.preferredResolutionModeFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** 播放前需要准备好的全部数据。 */
data class LoadedMedia(
  val identity: PlaybackIdentity,
  val playData: PlayUrlData,
  val positionMs: Long,
  val subtitles: List<PreparedSubtitle> = emptyList(),
  val subtitleMessage: String? = null,
  /** 非空表示离线媒体，由离线模块给出只读缓存的数据源。 */
  val offline: OfflineMedia? = null,
)

class VodLoader(
  private val context: Context,
  private val filter: StreamCapabilityFilter,
  private val subtitles: SubtitleLoader,
) {
  suspend fun load(request: PlaybackRequest, settings: AppSettings, generation: Long): LoadedMedia =
    withContext(Dispatchers.IO) { coroutineScope {
      val bvid = BiliBangumiApi.resolveVideoBvid(request.videoUrl)
      val episodeId = BiliVideoApi.bangumiEpisodeId(request.videoUrl)
      val info = BiliVideoApi.getVideoInfo(bvid) ?: error("获取视频信息失败")
      val page = resolvePlaybackPage(request.page, info.cid, info.pages, episodeId != null)
      val cid = page?.cid ?: info.cid
      val durationMs = resolvePlaybackDurationSeconds(page, info.durationSeconds) * 1000L
      val identity = PlaybackIdentity(info.aid, info.bvid.ifBlank { bvid }, cid, episodeId ?: 0L, request.seasonId, request.seasonType)
      // 字幕、章节与播放地址互不依赖，并行请求。
      val subtitleTask = async { subtitles.load(identity, generation) }
      val pageInfoTask = async {
        runCatching { BiliReportApi.getPlayerPageInfo(info.aid, cid, durationMs, episodeId ?: 0L) }
          .getOrDefault(PlayerPageInfo())
      }
      val raw =
        (if (episodeId != null) BiliVideoApi.getBangumiPlayUrl(episodeId, cid)
        else BiliVideoApi.getPlayUrl(bvid, cid)) ?: error("获取播放地址失败，可能需要登录、会员或地区权限")
      val pageInfo = pageInfoTask.await()
      val filtered =
        filter.filter(raw.copy(durationMs = durationMs, chapters = pageInfo.chapters), settings)
          .withPreferredCdn(settings.cdnRegionPreference.preferredHost)
      val index =
        request.qualityId?.let { id -> filtered.streams.indexOfFirst { it.id == id } }
          ?.takeIf { it >= 0 }
          ?: selectPreferredStreamIndex(
            filtered.streams,
            settings.preferredResolutionModeFor(context),
          ) { filter.isSupported(it, settings) }
      val loadedSubtitles = subtitleTask.await()
      LoadedMedia(
        identity = identity,
        playData =
          filtered.copy(
            currentStreamIndex = index,
            premiumAudioMode = preferredPremiumAudio(filtered, settings),
          ),
        positionMs = resumePosition(context, request, identity, durationMs, pageInfo.lastPlayTimeMs),
        subtitles = loadedSubtitles?.subtitles.orEmpty(),
        subtitleMessage = loadedSubtitles?.message,
      )
    } }
}

/** 明确指定的位置优先，其次本地记录，最后才用服务端记录。 */
fun resumePosition(context: Context, request: PlaybackRequest, identity: PlaybackIdentity, durationMs: Long, serverPositionMs: Long): Long {
  if (request.startPositionMs > 0L || !request.restoreSavedProgress) return PlaybackProgressStore.normalize(request.startPositionMs, durationMs)
  return PlaybackProgressStore.read(context, identity.aid, identity.cid, durationMs).takeIf { it > 0L } ?: PlaybackProgressStore.normalize(serverPositionMs, durationMs)
}
