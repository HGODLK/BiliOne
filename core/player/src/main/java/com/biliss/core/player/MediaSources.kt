package com.biliss.core.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.UrlPolicy
import com.biliss.core.bili.live.LiveStreamFormat
import com.biliss.core.bili.live.LiveStreamSource
import java.io.File

/** 点播、离线、直播三类媒体源的构造；签名地址只留在播放条目里，不写日志。 */
@OptIn(UnstableApi::class)
class MediaSources(private val context: Context, private val manifestFolder: String = "bili_dash") {
  private val http =
    DefaultHttpDataSource.Factory()
      .setUserAgent(USER_AGENT)
      .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/"))

  private val upstream = DefaultDataSource.Factory(context, http).let { plain ->
    DataSource.Factory { plain.createDataSource().let { if (DecoderDebug.trace) InputTraceSource(it, "网络") else it } }
  }

  private val cached: DataSource.Factory by lazy {
    CacheDataSource.Factory()
      .setCache(PlaybackCache.get(context))
      .setUpstreamDataSourceFactory(upstream)
      // 同一文件在不同线路和签名下路径一致，按路径缓存才能换线后继续命中。
      .setCacheKeyFactory { spec ->
        spec.key ?: spec.uri.encodedPath?.takeIf(String::isNotBlank)?.let { "bili:$it" }
          ?: spec.uri.toString()
      }
      .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
  }
  private var manifest: File? = null

  fun vod(
    request: PlaybackRequest,
    data: PlayUrlData,
    subtitles: List<PreparedSubtitle>,
  ): MediaSource? {
    val stream = data.streams.getOrNull(data.currentStreamIndex) ?: return null
    val factory = DefaultMediaSourceFactory(cached)
    val file = writeManifest(data)
    if (file != null) {
      return factory.createMediaSource(
        item(request).setUri(Uri.fromFile(file)).setMimeType(MimeTypes.APPLICATION_MPD)
          .setSubtitleConfigurations(subtitles.toConfigurations()).build()
      )
    }
    // 接口没给分段信息时退回渐进式播放。
    val video =
      factory.createMediaSource(
        item(request).setUri(stream.url).setSubtitleConfigurations(subtitles.toConfigurations()).build()
      )
    val audio = data.selectedAudioUrl() ?: return video
    return MergingMediaSource(
      video,
      ProgressiveMediaSource.Factory(cached).createMediaSource(MediaItem.fromUri(audio)),
    )
  }

  fun offline(
    request: PlaybackRequest,
    media: OfflineMedia,
    subtitles: List<PreparedSubtitle>,
  ): MediaSource {
    // 字幕走本地文件，音视频只经过只读缓存，断网时也不会尝试联网。
    val source = DefaultDataSource.Factory(context, media.dataSourceFactory)
    val video =
      DefaultMediaSourceFactory(source).createMediaSource(
        item(request).setUri(media.videoUrl).setMimeType(media.videoMimeType)
          .setCustomCacheKey(media.videoCacheKey)
          .setSubtitleConfigurations(subtitles.toConfigurations()).build()
      )
    if (media.audioUrl.isBlank()) return video
    val audio =
      ProgressiveMediaSource.Factory(source).createMediaSource(
        MediaItem.Builder().setUri(media.audioUrl).setMimeType(media.audioMimeType)
          .setCustomCacheKey(media.audioCacheKey).build()
      )
    return MergingMediaSource(video, audio)
  }

  fun live(key: String, roomId: Long, stream: LiveStreamSource, title: String, artist: String): MediaSource {
    val liveHttp =
      DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT)
        .setDefaultRequestProperties(
          mapOf(
            "Referer" to "https://live.bilibili.com/$roomId",
            "Origin" to "https://live.bilibili.com",
          )
        )
    val factory = DefaultDataSource.Factory(context, liveHttp)
    val item =
      MediaItem.Builder().setMediaId(key).setUri(stream.url)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).build())
        .setLiveConfiguration(
          MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(LIVE_OFFSET_MS).build()
        )
        .build()
    return when (stream.format) {
      LiveStreamFormat.HLS_FMP4,
      LiveStreamFormat.HLS_TS -> HlsMediaSource.Factory(factory).createMediaSource(item)
      LiveStreamFormat.HTTP_FLV -> ProgressiveMediaSource.Factory(factory).createMediaSource(item)
    }
  }

  fun clearManifest() {
    manifest?.delete()
    manifest = null
  }

  private fun writeManifest(data: PlayUrlData): File? =
    runCatching {
        val content = BiliDashManifest.build(data) ?: return null
        val directory = File(context.cacheDir, manifestFolder).apply { mkdirs() }
        File(directory, "play_${System.nanoTime()}.mpd").apply { writeText(content) }
      }
      .onFailure { Log.w(TAG, "DASH 清单写入失败，改用渐进式播放", it) }
      .getOrNull()
      ?.also { next ->
        clearManifest()
        manifest = next
      }

  private fun item(request: PlaybackRequest): MediaItem.Builder =
    MediaItem.Builder().setMediaId(request.key).setMediaMetadata(
      MediaMetadata.Builder()
        .setTitle(request.title)
        .setArtist(request.artist.ifBlank { null })
        .setArtworkUri(UrlPolicy.normalizeImageUrl(request.coverUrl)?.ifBlank { null }?.let(Uri::parse))
        .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
        .build()
    )

  private companion object {
    const val TAG = "MediaSources"
    const val LIVE_OFFSET_MS = 3_000L
    const val USER_AGENT =
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130.0.0.0 Safari/537.36"
  }
}
