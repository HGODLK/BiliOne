package com.biliss.core.motion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPullGestureTest {
  private val target = Rect(0f, 100f, 1000f, 700f)

  @Test fun 起手时主角和原位重合() = assertEquals(target, pulledPlaylistArtworkBounds(target, Offset.Zero, 1f))

  @Test fun 主角跟着手指走并略微缩小() {
    val dragged = pulledPlaylistArtworkBounds(target, Offset(30f, 200f), .5f)
    assertEquals(target.center + Offset(30f, 200f), dragged.center)
    assertEquals(860f, dragged.width, .01f)
  }

  @Test fun 页面淡掉的程度跟着手指走但留一点给归位() {
    assertEquals(1f, playlistPullProgress(0f, 1000f), 0f)
    assertEquals(.6f, playlistPullProgress(400f, 1000f), .001f)
    assertEquals(.15f, playlistPullProgress(5000f, 1000f), 0f)
  }

  @Test fun 菜单按宿主行程可返回到零而普通封面保留归位空间() {
    assertEquals(650f, playlistPullTravel(200f, 1000f, true), .01f)
    assertEquals(130f, playlistPullTravel(200f, 1000f, false), .01f)
    assertEquals(0f, playlistPullProgress(650f, 650f, 0f), 0f)
    assertEquals(.15f, playlistPullProgress(650f, 650f), 0f)
  }

  @Test fun 双栏只允许从左侧信息区下拉() {
    assertTrue(artistPullRegionAllowed(true, 429f, 1000))
    assertFalse(artistPullRegionAllowed(true, 430f, 1000))
    assertTrue(artistPullRegionAllowed(false, 700f, 1000))
  }

  @Test fun 轻微下拉弹回而明显下拉关闭() {
    assertFalse(playlistPullShouldClose(10f, 0f, 10f))
    assertTrue(playlistPullShouldClose(90f, 0f, 90f))
    assertTrue(playlistPullShouldClose(30f, 900f, 30f))
  }
}
