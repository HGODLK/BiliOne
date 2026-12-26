package com.biliss.core.player

import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.VideoPage
import com.biliss.core.bili.VideoSubtitleTrack

/**
 * 一次播放请求。[key] 是页面栈里那一层的身份：同一个视频在栈中出现两次也要能区分，
 * 返回父页时才不会误播子页的媒体。
 */
data class PlaybackRequest(
  val key: String,
  val videoUrl: String,
  val title: String = "",
  val artist: String = "",
  val coverUrl: String = "",
  val page: VideoPage? = null,
  val startPositionMs: Long = 0L,
  val restoreSavedProgress: Boolean = true,
  val playWhenReady: Boolean = true,
  /** 用户为这个视频手动选过的清晰度，切分 P 时沿用。 */
  val qualityId: Int? = null,
  /** 番剧影视的季度和类型，上报观看进度时要带上。 */
  val seasonId: Long = 0L,
  val seasonType: Int = 0,
  /** 即使有缓存也在线播放。 */
  val online: Boolean = false,
)

data class PlaybackIdentity(val aid: Long, val bvid: String, val cid: Long, val episodeId: Long = 0L, val seasonId: Long = 0L, val seasonType: Int = 0)

sealed interface PlaybackStatus {
  data object Idle : PlaybackStatus

  data object Loading : PlaybackStatus

  data object Ready : PlaybackStatus

  data class Failed(val message: String) : PlaybackStatus
}

data class SubtitleState(
  val tracks: List<VideoSubtitleTrack> = emptyList(),
  val selectedId: String? = null,
  val message: String? = null,
)

/** 播放器对外的完整快照；[key] 不等于自己时，页面应显示封面而不是画面。 */
data class PlaybackSnapshot(
  val key: String? = null,
  val status: PlaybackStatus = PlaybackStatus.Idle,
  val identity: PlaybackIdentity? = null,
  val playData: PlayUrlData? = null,
  val subtitles: SubtitleState = SubtitleState(),
  val firstFrameRendered: Boolean = false,
  val live: Boolean = false,
  val offline: Boolean = false,
)
