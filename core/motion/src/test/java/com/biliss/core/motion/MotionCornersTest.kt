package com.biliss.core.motion

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionCornersTest {
  private val source = MotionCorners(20f, 0f)
  private val target = MotionCorners(0f)

  @Test fun 起点和终点的四角与来源落点完全一致() {
    assertEquals(source, motionCorners(source, target, 0f))
    assertEquals(target, motionCorners(source, target, 1f))
  }

  @Test fun 途中每一帧圆角变化都很小() {
    var last = source
    for (step in 1..60) {
      val now = motionCorners(source, target, step / 60f)
      assertTrue(kotlin.math.abs(now.top - last.top) < 1.1f && kotlin.math.abs(now.bottom - last.bottom) < 1.1f)
      last = now
    }
  }

  @Test fun 圆角跟着进度均匀变() = assertEquals(MotionCorners(10f, 0f), motionCorners(source, target, .5f))

  @Test fun 头像全程都是正圆() {
    val from = MotionAnchor(Rect(0f, 0f, 48f, 48f), 26f)
    val to = MotionAnchor(Rect(200f, 300f, 392f, 492f), 96f)
    for (step in 0..20) {
      val now = motionRect(from.bounds, to.bounds, step / 20f)
      assertEquals(now.minDimension / 2f, flightCorners(from, to, now, step / 20f).top, .01f)
    }
    val card = MotionAnchor(Rect(0f, 0f, 320f, 180f), 16f)
    assertEquals(motionCorners(card.corners, to.corners, .7f), flightCorners(card, to, card.bounds, .7f))
  }

  @Test fun 页面底色始终包住飞行的封面() {
    val card = Rect(660f, 1300f, 1220f, 1610f)
    val full = Rect(0f, 0f, 1290f, 2796f)
    val player = Rect(0f, 120f, 1290f, 846f)
    for (step in 0..100) {
      val surface = motionRect(card, full, step / 100f)
      val cover = motionRect(card, player, step / 100f)
      assertTrue(surface.left <= cover.left + .01f && surface.top <= cover.top + .01f)
      assertTrue(surface.right >= cover.right - .01f && surface.bottom >= cover.bottom - .01f)
    }
  }

  @Test fun 圆角不超过短边一半() {
    val shape = MotionCorners(50f, 10f).outline(Rect(0f, 0f, 200f, 60f))
    assertEquals(30f, shape.topLeftCornerRadius.x, 0f)
    assertEquals(10f, shape.bottomRightCornerRadius.x, 0f)
  }
}
