package com.biliss.core.playerui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StagePoseTest {
  private val phone = Size(400f, 900f)
  private val inline = Rect(0f, 40f, 400f, 265f)

  @Test fun 没进全屏时就在页面里的位置() {
    val pose = stagePose(inline, phone, 0f, 1f, 0f)
    assertEquals(inline, pose.rect)
    assertEquals(0f, pose.angle, 0f)
  }

  @Test fun 竖屏里转好以后正好盖满整个屏幕() = listOf(1f, -1f).forEach { turn ->
    val pose = stagePose(inline, phone, 1f, turn, 0f)
    // 转九十度以后宽高对调，和真横屏的画面一模一样。
    assertEquals(Size(900f, 400f), pose.rect.size)
    assertEquals(Offset(200f, 450f), pose.rect.center)
    assertEquals(90f * turn, pose.angle, 0f)
  }

  @Test fun 不用转的直接放大铺满() {
    val pose = stagePose(inline, Size(900f, 400f), 1f, 0f, 0f)
    assertEquals(Rect(0f, 0f, 900f, 400f), pose.rect)
    assertEquals(0f, pose.angle, 0f)
  }

  @Test fun 手指推动沿着画面自己的上下方向() {
    assertEquals(inline.center.y - 50f, stagePose(inline, phone, 0f, 1f, -50f).rect.center.y, .01f)
    // 画面顺时针转过去以后，它的下方朝向屏幕左边。
    val turned = stagePose(inline, phone, 1f, 1f, 50f).rect.center
    assertEquals(150f, turned.x, .01f)
    assertEquals(450f, turned.y, .01f)
  }

  @Test fun 推得越远越沉但一直在动() {
    assertEquals(0f, pushed(0f, 300f), 0f)
    assertEquals(-9.7f, pushed(-10f, 300f), .1f)
    assertEquals(150f, pushed(300f, 300f), .01f)
  }

  @Test fun 手机和平板都能算对转的方向() {
    // 手机天生竖着：默认横屏是 90 度，画面顺时针转。
    assertEquals(1, landscapeRotation(0, portrait = true, reverse = false))
    assertEquals(1, turnBetween(0, 1))
    assertEquals(-1, turnBetween(0, landscapeRotation(0, portrait = true, reverse = true)))
    // 天生横着的平板竖着拿：转回 0 度。
    assertEquals(0, landscapeRotation(1, portrait = true, reverse = false))
    assertEquals(-1, turnBetween(1, 0))
    assertEquals(1, turnBetween(3, 0))
  }

  @Test fun 横过来才算转斜着和刚打开都不算() {
    val watch = PostureWatch()
    assertNull(watch.moved(270))
    assertNull(watch.moved(300))
    assertEquals(Posture.UPRIGHT, watch.moved(5))
    assertNull(watch.moved(350))
    assertNull(watch.moved(-1))
    assertNull(watch.moved(45))
    assertEquals(Posture.RIGHT, watch.moved(90))
    assertEquals(Posture.LEFT, watch.moved(270))
  }

  @Test fun 拿歪了的角度认得出哪边朝上() {
    assertEquals(0, uprightRotation(5))
    assertEquals(3, uprightRotation(90))
    assertEquals(1, uprightRotation(270))
    assertNull("斜着的不算", uprightRotation(45))
    assertNull(uprightRotation(-1))
  }

  @Test fun 只有一边有的控件贴着自己那个角() {
    val home = Size(900f, 400f)
    val now = Size(400f, 225f)
    assertEquals("左上的不动", Rect(10f, 10f, 50f, 50f), strayPose(Rect(10f, 10f, 50f, 50f), home, now, 1f).rect)
    assertEquals("右下的跟着右下角", Rect(340f, 165f, 390f, 215f), strayPose(Rect(840f, 340f, 890f, 390f), home, now, 1f).rect)
    assertEquals(0f, strayPose(Rect(0f, 0f, 1f, 1f), home, now, 0f).alpha, 0f)
  }

  @Test fun 竖屏视频最多拉到屏幕的六成半() {
    val player = Rect(0f, 40f, 400f, 265f)
    assertEquals("9:16 按宽铺满太高，停在六成半", 900f * .65f - 225f, stretchRoom(phone, player, 9f / 16f, true), .01f)
    assertEquals("方一点的正好铺满宽度", 500f - 225f, stretchRoom(phone, player, .8f, true), .01f)
    assertEquals("横着的不拉", 0f, stretchRoom(phone, player, 16f / 9f, true), 0f)
    assertEquals("平板不拉", 0f, stretchRoom(phone, player, 9f / 16f, false), 0f)
    assertEquals(300f, stretchTarget(200f, 300f, 0f), 0f)
    assertEquals(0f, stretchTarget(100f, 300f, 0f), 0f)
    assertEquals("甩得快听手的", 0f, stretchTarget(280f, 300f, -1500f), 0f)
  }
}
