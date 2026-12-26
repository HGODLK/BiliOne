package com.biliss.core.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class CardFlightTest {
  @Test fun 视频与昵称按原始页面进度交叉淡化() {
    for (p in listOf(0f, .1f, .25f, .5f, .8f, 1f)) {
      val pose = partPose(card, 1f, 12f, 14f, 200f, page, 20f, 22f, p, solid = false, dynamic = false)
      assertEquals(1f - p, pose.fromAlpha, .0001f)
      assertEquals(p, pose.toAlpha, .0001f)
      assertEquals(pose.from.y + pose.fromScale * 12, pose.to.y + pose.toScale * 20, .001f)
    }
  }

  private val card = Rect(100f, 400f, 300f, 440f)
  private val page = Rect(20f, 260f, 420f, 290f)
  private fun title(p: Float) = partPose(card, .97f, 12f, 14f, 200f / .97f, page, 20f, 22f, p, solid = false)

  @Test fun 标题两头和原来的位置大小完全重合() {
    val start = title(0f)
    assertEquals(card.left, start.from.x, .01f)
    assertEquals(card.top, start.from.y, .01f)
    assertEquals(.97f, start.fromScale, .001f)
    assertEquals(1f, start.fromAlpha, 0f)
    val end = title(1f)
    assertEquals(Offset(page.left, page.top), end.to)
    assertEquals(1f, end.toScale, .001f)
    assertEquals(1f, end.toAlpha, 0f)
  }

  @Test fun 两份标题的第一行始终叠在同一条基线上() = listOf(.2f, .4f, .5f, .8f).forEach { p ->
    val pose = title(p)
    assertEquals(pose.from.x, pose.to.x, 0f)
    assertEquals(pose.from.y + 12f * pose.fromScale, pose.to.y + 20f * pose.toScale, .01f)
    assertEquals(14f * pose.fromScale, 22f * pose.toScale, .01f)
    assertEquals(1f, pose.fromAlpha + pose.toAlpha, .001f)
  }

  @Test fun 头像换过去的途中不会变透明() = (0..20).forEach { step ->
    val pose = partPose(Rect(0f, 0f, 30f, 30f), 1f, 0f, 0f, 30f, Rect(50f, 50f, 90f, 90f), 0f, 0f, step / 20f, solid = true)
    assertEquals(1f, maxOf(pose.fromAlpha, pose.toAlpha), .001f)
    assertEquals(30f * pose.fromScale, 40f * pose.toScale, .01f)
  }
}
