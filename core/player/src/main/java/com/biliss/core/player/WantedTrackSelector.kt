package com.biliss.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.trackselection.MappingTrackSelector.MappedTrackInfo
import com.biliss.core.bili.PlayUrlData

/**
 * 第一次选轨就选中目标画质和音轨。
 * 只靠 onTracksChanged 之后再写覆盖的话，播放器会先按默认规格开始下载和解码，紧接着又换流：
 * 白下一段数据，解码器也在最开头就被迫切换。
 */
@OptIn(UnstableApi::class)
class WantedTrackSelector(context: Context) : DefaultTrackSelector(context) {
  // 主线程写，播放线程读。
  @Volatile private var video = ""
  @Volatile private var audio = ""

  fun want(data: PlayUrlData) {
    video = BiliDashManifest.videoTrackId(data.currentStreamIndex)
    audio = BiliDashManifest.audioTrackId(data)
  }

  override fun selectAllTracks(
    definitions: Array<ExoTrackSelection.Definition?>,
    mapped: MappedTrackInfo,
    supports: Array<Array<IntArray>>,
    mixedSupports: IntArray,
    params: Parameters,
  ) {
    super.selectAllTracks(definitions, mapped, supports, mixedSupports, params)
    for (renderer in 0 until mapped.rendererCount) {
      val wanted = when (mapped.getRendererType(renderer)) {
        C.TRACK_TYPE_VIDEO -> video
        C.TRACK_TYPE_AUDIO -> audio
        else -> ""
      }
      if (wanted.isNotEmpty()) mapped.find(renderer, wanted)?.let { definitions[renderer] = it }
    }
  }

  /** 设备明说放不了的规格不抢先选，交给默认规则。 */
  private fun MappedTrackInfo.find(renderer: Int, id: String): ExoTrackSelection.Definition? {
    val groups = getTrackGroups(renderer)
    for (group in 0 until groups.length) for (track in 0 until groups[group].length) {
      if (groups[group].getFormat(track).id.isTrack(id) && getTrackSupport(renderer, group, track) == C.FORMAT_HANDLED)
        return ExoTrackSelection.Definition(groups[group], track)
    }
    return null
  }
}

/** 带外挂字幕时几路媒体会合并，轨道编号前面会多出来源序号。 */
internal fun String?.isTrack(id: String): Boolean = this?.substringAfterLast(':') == id
