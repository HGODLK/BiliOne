package com.biliss.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.VideoInfo

/** 离线模块交给播放器的媒体描述；播放器不关心缓存如何下载和存放。 */
@OptIn(UnstableApi::class)
data class OfflineMedia(
  val videoUrl: String,
  val videoMimeType: String,
  val videoCacheKey: String,
  val audioUrl: String,
  val audioMimeType: String,
  val audioCacheKey: String,
  val dataSourceFactory: DataSource.Factory,
)

/** 本地已缓存的内容。离线模块启动时放进 [Offline]，播放器和页面不反向依赖它。 */
interface OfflineSource {
  /** 没有可用缓存时返回 null，改走在线播放。 */
  suspend fun resolve(request: PlaybackRequest): LoadedMedia?

  suspend fun danmaku(identity: PlaybackIdentity): List<DanmakuItem>?

  /** 断网时用缓存清单拼出的视频资料，只含缓存过的分 P 或合集视频。 */
  fun video(bvid: String, aid: Long): VideoInfo?

  fun season(seasonId: Long, episodeId: Long): BangumiSeason?
}

object Offline {
  var source: OfflineSource? = null
}
