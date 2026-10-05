package dev.openbili.webdemo.bangumi

import dev.openbili.webdemo.BiliDashManifest
import dev.openbili.webdemo.api.AudioStream
import dev.openbili.webdemo.api.PlayUrlData
import dev.openbili.webdemo.api.PremiumAudioMode
import dev.openbili.webdemo.api.VideoStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BangumiPreviewPolicyTest {
  @Test
  fun dashPreviewCannotAdaptToHigherQualityOrPremiumAudio() {
    val data =
      PlayUrlData(
        dashAudioUrl = "https://media/default.m4s",
        dashAudio =
          AudioStream(
            1,
            "https://media/default.m4s",
            initializationRange = "0-99",
            indexRange = "100-199",
          ),
        hiResAudio =
          AudioStream(
            2,
            "https://media/hires.m4s",
            initializationRange = "0-99",
            indexRange = "100-199",
          ),
        hiResAudioUrl = "https://media/hires.m4s",
        premiumAudioMode = PremiumAudioMode.HI_RES,
        streams = listOf(stream(120, 2160), stream(80, 1080), stream(64, 720), stream(32, 480)),
        currentStreamIndex = 0,
        durationMs = 60_000,
      )
    val preview = bangumiPreviewPlayData(data)
    val manifest = requireNotNull(BiliDashManifest.build(preview))
    assertEquals(listOf(64), preview.streams.map { it.id })
    assertEquals(0, preview.currentStreamIndex)
    assertTrue(manifest.contains("https://media/64.m4s"))
    assertTrue(manifest.contains("https://media/default.m4s"))
    assertFalse(manifest.contains("https://media/120.m4s"))
    assertFalse(manifest.contains("https://media/80.m4s"))
    assertFalse(manifest.contains("https://media/hires.m4s"))
    assertEquals(4, data.streams.size)
  }

  @Test
  fun lowerQualityFallbackStillWorksWhen720pIsUnavailable() {
    val preview =
      bangumiPreviewPlayData(
        PlayUrlData(
          dashAudioUrl = null,
          streams = listOf(stream(80, 1080), stream(32, 480), stream(16, 360)),
          currentStreamIndex = 0,
        )
      )
    assertEquals(listOf(32), preview.streams.map { it.id })
  }

  private fun stream(id: Int, height: Int) =
    VideoStream(
      id = id,
      quality = "$height",
      url = "https://media/$id.m4s",
      codecId = 7,
      codecs = "avc1.640028",
      width = height * 16 / 9,
      height = height,
      initializationRange = "0-99",
      indexRange = "100-199",
    )
}
