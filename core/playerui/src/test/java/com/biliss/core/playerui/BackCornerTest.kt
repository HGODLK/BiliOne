package com.biliss.core.playerui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** 画面替屏幕转过去时，返回键要跟到画面自己的左上角。 */
class BackCornerTest {
  @Test fun followsTheTurnedPicture() {
    val host = Size(400f, 900f)
    for (turn in listOf(-1f, -.4f, 0f, 1f)) {
      val pose = stagePose(Rect(0f, 0f, 400f, 225f), host, 1f, turn, 0f)
      val local = Offset(30f, 30f) - Offset(pose.rect.width / 2, pose.rect.height / 2)
      val r = Math.toRadians(pose.angle.toDouble())
      val expected = pose.rect.center + Offset((local.x * Math.cos(r) - local.y * Math.sin(r)).toFloat(), (local.x * Math.sin(r) + local.y * Math.cos(r)).toFloat())
      val actual = backCorner(pose, 30f)
      assertEquals(expected.x, actual.x, .01f)
      assertEquals(expected.y, actual.y, .01f)
    }
  }
}
