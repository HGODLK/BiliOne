package com.biliss.core.offline

import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.UserInfo
import com.biliss.core.bili.VideoChapter
import java.io.File

enum class OfflineKind { VIDEO, BANGUMI }

data class OfflineSubtitle(val id: String, val label: String, val language: String, val path: String)

/** 用户选好的一个缓存目标。 */
data class OfflineRequest(
  val kind: OfflineKind,
  val title: String,
  val part: String,
  val coverUrl: String,
  val bvid: String,
  val aid: Long,
  val cid: Long,
  val number: Int,
  val durationMs: Long,
  val collectionId: Long = 0L,
  val seasonId: Long = 0L,
  val seasonType: Int = 0,
  val episodeId: Long = 0L,
  val uploader: String = "",
  val requiresVip: Boolean = false,
) {
  val id: String
    get() = if (kind == OfflineKind.BANGUMI) "bangumi_${episodeId}_$cid" else "video_${bvid.filter(Char::isLetterOrDigit)}_$cid"
}

data class OfflineChoice(val qualityId: Int, val qualityLabel: String, val audio: PremiumAudioMode?, val danmaku: Boolean, val subtitles: Boolean)

/** 一个分 P 或一集的完整记录；路径都相对缓存根目录，迁移后不用改。 */
data class OfflineEntry(
  val request: OfflineRequest,
  val choice: OfflineChoice,
  val accountMid: Long,
  /** 入队顺序，越小越早。 */
  val order: Long,
  val createdAt: Long = System.currentTimeMillis(),
  val validUntil: Long = Long.MAX_VALUE,
  /** 播放地址已取到，音视频轨已交给下载器。 */
  val prepared: Boolean = false,
  val paused: Boolean = false,
  val revoked: Boolean = false,
  val error: String = "",
  val qualityId: Int = 0,
  val qualityLabel: String = "",
  val audio: PremiumAudioMode? = null,
  val videoUrl: String = "",
  val videoMime: String = "video/mp4",
  val audioUrl: String = "",
  val audioMime: String = "audio/mp4",
  val coverPath: String = "",
  val danmakuPath: String = "",
  val subtitles: List<OfflineSubtitle> = emptyList(),
  val chapters: List<VideoChapter> = emptyList(),
) {
  val id: String
    get() = request.id
  val requiresVip: Boolean
    get() = request.requiresVip || choice.audio != null
  val videoTrack: String
    get() = "$id:video"
  val audioTrack: String
    get() = "$id:audio"
  val tracks: List<String>
    get() = listOfNotNull(videoTrack, audioTrack.takeIf { audioUrl.isNotBlank() })

  fun cover(root: File): String = coverPath.takeIf(String::isNotBlank)?.let { File(root, it) }?.takeIf(File::isFile)?.let { "file://${it.absolutePath}" } ?: request.coverUrl
}

enum class OfflineAccess { OPEN, LOCKED, REVOKED }

/** 会员内容只对缓存它的账号开放；确认过会员后 72 小时内断网也能看。 */
fun OfflineEntry.access(user: UserInfo, now: Long = System.currentTimeMillis()): OfflineAccess = when {
  revoked -> OfflineAccess.REVOKED
  !requiresVip -> OfflineAccess.OPEN
  user.mid != accountMid || !user.vipActive || validUntil < now -> OfflineAccess.LOCKED
  else -> OfflineAccess.OPEN
}

enum class OfflineState { PREPARING, QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, UNAVAILABLE }

data class OfflineItem(
  val entry: OfflineEntry,
  val state: OfflineState,
  /** 0–100；还算不准时为 null，界面显示不定进度。 */
  val percent: Float? = null,
  val bytes: Long = 0L,
  val total: Long = 0L,
  val note: String = "",
)

data class StoragePlace(val id: String, val label: String, val root: File, val freeBytes: Long, val selected: Boolean)

const val InternalStorage = "internal"
