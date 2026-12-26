package com.biliss.core.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import com.biliss.core.bili.BiliSubtitleApi
import com.biliss.core.bili.VideoSubtitleTrack
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** 已落盘、可直接侧载给播放器的字幕。离线缓存自带的文件不随播放结束删除。 */
data class PreparedSubtitle(
  val track: VideoSubtitleTrack,
  val file: File,
  val temporary: Boolean = true,
)

data class SubtitleResult(val subtitles: List<PreparedSubtitle>, val message: String? = null)

class SubtitleLoader(context: Context) {
  private val directory = File(context.cacheDir, "bili_subtitles")

  suspend fun load(identity: PlaybackIdentity, generation: Long): SubtitleResult =
    withContext(Dispatchers.IO) {
      try {
        val catalog = BiliSubtitleApi.getCatalog(identity.aid, identity.cid, identity.bvid)
        if (catalog.tracks.isNotEmpty()) directory.mkdirs()
        val prepared = coroutineScope {
          catalog.tracks.take(MAX_TRACKS).mapIndexed { index, track ->
            async { prepare(track, identity, generation, index) }
          }.awaitAll().filterNotNull()
        }
        SubtitleResult(
          prepared,
          when {
            prepared.isNotEmpty() -> null
            catalog.loginRequired -> "登录后可查看字幕"
            catalog.tracks.isNotEmpty() -> "字幕加载失败"
            else -> null
          },
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "字幕目录加载失败 cid=${identity.cid}", e)
        SubtitleResult(emptyList(), "字幕加载失败")
      }
    }

  private fun prepare(
    track: VideoSubtitleTrack,
    identity: PlaybackIdentity,
    generation: Long,
    index: Int,
  ): PreparedSubtitle? =
    try {
      val cues = BiliSubtitleApi.getDocument(track, identity.bvid, identity.aid, identity.cid)
      if (cues.isEmpty()) null
      else {
        val safeId = track.id.replace(Regex("[^0-9A-Za-z_-]"), "_").take(48)
        val file = File(directory, "subtitle_${generation}_${index}_$safeId.vtt")
        file.writeText(BiliSubtitleApi.toWebVtt(cues))
        PreparedSubtitle(track, file)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "字幕下载失败 cid=${identity.cid}", e)
      null
    }

  fun discard(subtitles: List<PreparedSubtitle>) {
    subtitles.filter(PreparedSubtitle::temporary).forEach { it.file.delete() }
  }

  /** 进程被杀会留下孤儿文件，启动时统一清掉。 */
  fun clearStale() {
    directory.listFiles()?.forEach(File::delete)
  }

  private companion object {
    const val MAX_TRACKS = 12
    const val TAG = "SubtitleLoader"
  }
}

fun List<PreparedSubtitle>.toConfigurations(): List<MediaItem.SubtitleConfiguration> = map {
  MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(it.file))
    .setMimeType(MimeTypes.TEXT_VTT)
    .setLanguage(it.track.language)
    .setLabel(it.track.displayLabel)
    .setId(it.track.id)
    .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
    .build()
}
