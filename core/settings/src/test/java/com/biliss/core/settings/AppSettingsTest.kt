package com.biliss.core.settings

import android.telephony.TelephonyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {
  @Test
  fun `theme offers system light and dark modes`() {
    assertEquals(listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK), ThemeMode.entries)
  }

  @Test
  fun `theme offers all accent presets`() {
    assertEquals(
      listOf(
        ThemeAccent.CYAN,
        ThemeAccent.BILI_PINK,
        ThemeAccent.BLUE,
        ThemeAccent.PURPLE,
        ThemeAccent.GREEN,
      ),
      ThemeAccent.entries,
    )
  }

  @Test
  fun `two finger fullscreen and seek gestures have independent defaults`() {
    val settings = AppSettings()

    assertTrue(settings.twoFingerFullscreenGesture)
    assertTrue(settings.twoFingerSeekGesture)
  }

  @Test
  fun `pausing when leaving the app defaults to enabled`() {
    assertTrue(AppSettings().pauseWhenLeavingApp)
  }

  @Test
  fun `subtitles default to off until the user opts in`() {
    val settings = AppSettings()

    assertFalse(settings.defaultShowSubtitles)
    assertEquals(.5f, settings.subtitleStyle.backgroundOpacity)
    assertEquals(1f, settings.subtitleStyle.textOpacity)
    assertEquals(1f, settings.subtitleStyle.fontScale)
    assertEquals(0xFFFFFF, settings.subtitleStyle.textColor)
    assertEquals(SubtitleHorizontalPosition.CENTER, settings.subtitleStyle.horizontalPosition)
  }

  @Test
  fun `image loading speed is unrestricted by default`() {
    assertFalse(AppSettings().limitImageLoadingSpeed)
  }

  @Test
  fun `cards are colorful and pink by default`() {
    assertFalse(AppSettings().disableColorfulCards)
    assertEquals(ThemeAccent.BILI_PINK, AppSettings().themeAccent)
    assertTrue(AppSettings().followPictureColor)
  }

  @Test
  fun `returning from search clears the query by default`() {
    assertFalse(AppSettings().retainLastSearchQuery)
  }

  @Test
  fun `new layout and page background settings use safe defaults`() {
    val settings = AppSettings()

    assertEquals(4, settings.homeGridColumns)
    assertTrue(settings.showPlaybackDeviceStatus)
    assertTrue(settings.homeBackgroundUri.isEmpty())
    assertTrue(settings.videoBackgroundUri.isEmpty())
    assertTrue(settings.startupMaskUri.isEmpty())
    assertEquals(.6f, settings.homeBackgroundTransparency)
    assertEquals(.6f, settings.videoBackgroundTransparency)
    assertEquals(.3f, settings.fullscreenBackgroundBrightness)
  }

  @Test
  fun `video and live danmaku settings are independent`() {
    val videoChanged =
      AppSettings()
        .copy(
          defaultShowDanmaku = false,
          danmakuDisplayArea = .25f,
          danmakuOpacity = .2f,
          danmakuFontScale = .7f,
          danmakuSpeed = .6f,
        )

    assertFalse(videoChanged.defaultShowDanmaku)
    assertTrue(videoChanged.liveShowDanmaku)
    assertEquals(.3f, videoChanged.liveDanmakuDisplayArea)
    assertEquals(.72f, videoChanged.liveDanmakuOpacity)
    assertEquals(1f, videoChanged.liveDanmakuFontScale)
    assertEquals(1f, videoChanged.liveDanmakuSpeed)

    val liveChanged =
      AppSettings()
        .copy(
          liveShowDanmaku = false,
          liveDanmakuDisplayArea = .25f,
          liveDanmakuOpacity = .2f,
          liveDanmakuFontScale = .7f,
          liveDanmakuSpeed = .6f,
        )

    assertTrue(liveChanged.defaultShowDanmaku)
    assertEquals(.3f, liveChanged.danmakuDisplayArea)
    assertEquals(.72f, liveChanged.danmakuOpacity)
    assertEquals(1f, liveChanged.danmakuFontScale)
    assertEquals(1f, liveChanged.danmakuSpeed)
  }

  @Test
  fun `sim availability hides cellular settings only for confirmed absence`() {
    assertEquals(
      SimAvailability.ABSENT,
      classifySimAvailability(hasTelephony = false, simStates = emptyList()),
    )
    assertEquals(
      SimAvailability.ABSENT,
      classifySimAvailability(
        hasTelephony = true,
        simStates = listOf(TelephonyManager.SIM_STATE_ABSENT),
      ),
    )
    assertEquals(
      SimAvailability.UNKNOWN,
      classifySimAvailability(
        hasTelephony = true,
        simStates = listOf(TelephonyManager.SIM_STATE_UNKNOWN),
      ),
    )
    assertEquals(
      SimAvailability.PRESENT,
      classifySimAvailability(
        hasTelephony = true,
        simStates =
          listOf(
            TelephonyManager.SIM_STATE_ABSENT,
            TelephonyManager.SIM_STATE_READY,
          ),
      ),
    )
  }
}
