package com.biliss.core.playerui

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPageLayoutTest {
  @Test fun 分栏列表伸到播放器圆角后面但首项位置不变() {
    val layout = playerPageLayout(Size(2960f, 1848f), 2f, 28f, 0f)
    val list = layout.listBounds(32f)
    assertEquals(layout.player.bottom - 32f, list.top, .01f)
    assertEquals(layout.details.top + 36f, list.top + 32f + 36f, .01f)
    assertEquals(layout.details.bottom, list.bottom, .01f)
    assertEquals(layout.player.right, list.right, .01f)
  }

  @Test fun 横屏平板左右分栏且互不重叠() {
    val layout = playerPageLayout(Size(2960f, 1848f), 2.1875f, 0f, 40f)
    val side = layout.side!!
    assertTrue(layout.player.right < side.left)
    assertTrue(side.right <= 2960f)
    assertEquals(16f / 9f, layout.player.width / layout.player.height, .01f)
    assertTrue(1848f - layout.player.bottom >= 150f * 2.1875f)
  }

  @Test fun 竖屏平板与手机播放器贴满宽度() {
    listOf(Size(1848f, 2960f) to 2.1875f, Size(1290f, 2796f) to 3.2375f).forEach { (size, density) ->
      val layout = playerPageLayout(size, density, 100f, 40f)
      assertNull(layout.side)
      assertEquals(size.width, layout.player.width, 0f)
      assertEquals(100f, layout.player.top, 0f)
    }
  }

  @Test fun 横屏手机高度不足时仍能放下播放器() {
    val layout = playerPageLayout(Size(2796f, 1290f), 3.2375f, 0f, 0f)
    assertNotNull(layout.side)
    assertTrue(layout.player.height > 0f && layout.player.bottom < 1290f)
  }

  @Test fun 视频等比放进容器() {
    assertEquals(Size(900f, 1600f), fitSize(Size(2560f, 1600f), 9f / 16f))
    assertEquals(Size(1600f, 900f), fitSize(Size(1600f, 1000f), 16f / 9f))
  }

  @Test
  fun phoneStaysSingleColumnWhenTurnedForFullscreen() {
    org.junit.Assert.assertNull(playerPageLayout(Size(2796f, 1290f), 3.2375f, 0f, 0f, phone = true).side)
  }

  @Test
  fun canvasKeepsItsSizeAcrossRotation() {
    for (aspect in listOf(16f / 9f, 4f / 3f, 9f / 16f)) {
      org.junit.Assert.assertEquals(canvasSize(Size(1080f, 2340f), aspect), canvasSize(Size(2340f, 1080f), aspect))
    }
  }
}
