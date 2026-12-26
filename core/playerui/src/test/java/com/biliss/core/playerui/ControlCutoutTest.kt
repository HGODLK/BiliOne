package com.biliss.core.playerui

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlCutoutTest {
  @Test fun 画面旋转时刘海随屏幕方向换边() {
    val safe = PlayerSafeArea(0f, 30f, 0f, 0f, 0f)
    assertEquals(safe, safe.rotated(0))
    assertEquals(30f, safe.rotated(1).left, 0f)
    assertEquals(30f, safe.rotated(-1).right, 0f)
    assertEquals(safe, safe.rotated(-1).rotated(1))
  }

  @Test fun 黑边够用就不缩小画面() {
    val safe = PlayerSafeArea(0f, 34f, 0f, 0f, 48f)
    val tablet = Size(2960f, 1848f)
    assertEquals(1f, safe.pictureScale(tablet, 16f / 9f), .0001f)
    assertEquals(1780f / 1848f, safe.pictureScale(tablet, 4f / 3f), .0001f)
    assertEquals(1f, safe.rotated(1).pictureScale(tablet, 4f / 3f), .0001f)
  }

  @Test fun 贴满屏幕时画面四角落在圆弧内() {
    val safe = PlayerSafeArea(0f, 0f, 0f, 0f, 60f)
    val scale = safe.pictureScale(Size(1440f, 900f), 1.6f)
    assertTrue(scale in .9f..<1f)
    val x = 60f - (1f - scale) * 720f
    val y = 60f - (1f - scale) * 450f
    assertEquals(3600f, x * x + y * y, .2f)
  }

  @Test fun 平板分栏的外边距至少避开侧边刘海() {
    val layout = playerPageLayout(Size(1480f, 924f), 1f, 0f, 0f, sideInset = 44f)
    assertEquals(44f, layout.player.left, 0f)
    assertEquals(1436f, checkNotNull(layout.side).right, 0f)
  }
}
