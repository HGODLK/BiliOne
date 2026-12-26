package com.biliss.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.biliss.core.bili.PlayUrlData
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 第一次选轨就要落在目标画质上，不能先选别的再切。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WantedTrackSelectorTest {
  private class Video(val support: (Format) -> Int) : RendererCapabilities {
    override fun getName() = "video"
    override fun getTrackType() = C.TRACK_TYPE_VIDEO
    override fun supportsFormat(format: Format) = RendererCapabilities.create(support(format))
    override fun supportsMixedMimeTypeAdaptation() = RendererCapabilities.ADAPTIVE_NOT_SUPPORTED
  }

  private fun picked(index: Int, prefix: String = "", support: (Format) -> Int = { C.FORMAT_HANDLED }): List<String?> {
    val formats = listOf(1080, 720, 480).mapIndexed { i, height ->
      Format.Builder().setId("$prefix${BiliDashManifest.videoTrackId(i)}").setSampleMimeType(MimeTypes.VIDEO_H264)
        .setWidth(height * 16 / 9).setHeight(height).setAverageBitrate(height * 1000).build()
    }
    val selector = WantedTrackSelector(RuntimeEnvironment.getApplication())
    selector.init({}, DefaultBandwidthMeter.Builder(RuntimeEnvironment.getApplication()).build())
    selector.want(PlayUrlData(dashAudioUrl = null, streams = emptyList(), currentStreamIndex = index))
    val result = selector.selectTracks(arrayOf(Video(support)), TrackGroupArray(TrackGroup(*formats.toTypedArray())), MediaPeriodId(Any()), Timeline.EMPTY)
    val selection = result.selections[0]!!
    return List(selection.length()) { selection.getFormat(it).id }
  }

  @Test fun firstSelectionIsTheWantedQuality() = (0..2).forEach { assertEquals(listOf(BiliDashManifest.videoTrackId(it)), picked(it)) }

  @Test fun mergedSourcePrefixStillMatches() = assertEquals(listOf("0:bili_video_1"), picked(1, "0:"))

  @Test fun unsupportedQualityFallsBackToWhatTheDeviceCanPlay() =
    assertEquals(false, "bili_video_0" in picked(0) { if (it.height == 1080) C.FORMAT_EXCEEDS_CAPABILITIES else C.FORMAT_HANDLED })
}
