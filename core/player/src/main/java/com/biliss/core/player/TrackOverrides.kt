package com.biliss.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.biliss.core.bili.PlayUrlData

/**
 * 把画质、音轨、字幕三项选择一次写进播放器。
 * 自适应选择会把所有规格都标为已选中，因此只看是否存在精确覆盖，不看 isTrackSelected。
 */
@OptIn(UnstableApi::class)
internal fun applyTrackOverrides(
  player: Player,
  data: PlayUrlData,
  subtitles: List<PreparedSubtitle>,
  selectedSubtitleId: String?,
) {
  val tracks = player.currentTracks
  val before = player.trackSelectionParameters
  val builder = before.buildUpon()
  val stream = data.streams.getOrNull(data.currentStreamIndex)
  tracks.find(C.TRACK_TYPE_VIDEO) { it.id.isTrack(BiliDashManifest.videoTrackId(data.currentStreamIndex)) }
    .orElse {
      tracks.find(C.TRACK_TYPE_VIDEO) { format ->
        stream != null && format.width == stream.width && format.height == stream.height &&
          (stream.codecs.isBlank() || format.codecs.equals(stream.codecs, ignoreCase = true))
      }
    }
    ?.let(builder::setOverrideForType)
  tracks.find(C.TRACK_TYPE_AUDIO) { it.id.isTrack(BiliDashManifest.audioTrackId(data)) }
    ?.let(builder::setOverrideForType)
  builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
  builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, selectedSubtitleId == null)
  subtitles.firstOrNull { it.track.id == selectedSubtitleId }?.let { wanted ->
    val uniqueLanguage = subtitles.count { it.track.language == wanted.track.language } == 1
    tracks.find(C.TRACK_TYPE_TEXT) { it.id?.substringAfterLast(':') == wanted.track.id || it.id == wanted.track.id }
      .orElse { tracks.find(C.TRACK_TYPE_TEXT) { it.label == wanted.track.displayLabel } }
      .orElse {
        if (uniqueLanguage) tracks.find(C.TRACK_TYPE_TEXT) { it.language == wanted.track.language }
        else null
      }
      ?.let(builder::setOverrideForType)
  }
  val after = builder.build()
  if (after != before) player.trackSelectionParameters = after
}

private fun Tracks.find(type: Int, match: (Format) -> Boolean): TrackSelectionOverride? {
  groups.filter { it.type == type }.forEach { group ->
    for (index in 0 until group.length) {
      if (match(group.getTrackFormat(index))) return TrackSelectionOverride(group.mediaTrackGroup, index)
    }
  }
  return null
}

private inline fun <T : Any> T?.orElse(other: () -> T?): T? = this ?: other()

/** 退到后台只留声音，时间线不中断。 */
internal fun audioOnly(parameters: TrackSelectionParameters): TrackSelectionParameters =
  parameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
