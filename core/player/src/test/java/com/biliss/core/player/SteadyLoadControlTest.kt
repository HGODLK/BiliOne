package com.biliss.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(UnstableApi::class)
class SteadyLoadControlTest {
  /** 播放清单写在本地，地址是 file 开头。 */
  private val timeline: Timeline = SinglePeriodTimeline(600_000_000L, true, false, false, null, MediaItem.fromUri("file:///data/manifest.mpd"))

  private fun keepsLoading(control: LoadControl, bufferedSeconds: Int): Boolean {
    val id = PlayerId("test")
    control.onPrepared(id)
    return control.shouldContinueLoading(LoadControl.Parameters(id, timeline, MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)), 0L,
      bufferedSeconds * 1_000_000L, 1f, true, false, C.TIME_UNSET, C.TIME_UNSET))
  }

  @Test fun 本地清单也攒够五十秒() {
    assertTrue(keepsLoading(steadyLoadControl(), 10))
    assertTrue(keepsLoading(steadyLoadControl(), 40))
    assertFalse(keepsLoading(steadyLoadControl(), 55))
  }

  /** 之前卡顿的原因：默认把它当本地视频，攒一秒就歇了。播放器库哪天改了这个行为，上面那层就可以去掉。 */
  @Test fun 默认的只攒一秒() = assertFalse(keepsLoading(DefaultLoadControl.Builder().build(), 10))
}
