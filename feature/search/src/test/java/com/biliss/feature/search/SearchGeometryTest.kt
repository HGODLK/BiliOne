package com.biliss.feature.search

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchGeometryTest {
  private val button = Rect(362f, 50f, 410f, 98f)
  private val screen = Size(430f, 932f)
  private val menu = Size(390f, 400f)

  private fun at(open: Float, full: Float) = searchFrame(button, menu, screen, 26f, open, full).rect

  @Test fun 从按钮半径连续过渡到菜单和全屏() {
    assertEquals(24f, searchFrame(button, menu, screen, 26f, 0f, 0f).corner, .01f)
    assertEquals(25f, searchFrame(button, menu, screen, 26f, .5f, 0f).corner, .01f)
    assertEquals(26f, searchFrame(button, menu, screen, 26f, 1f, 0f).corner, .01f)
    assertEquals(0f, searchFrame(button, menu, screen, 26f, 1f, 1f).corner, .01f)
  }

  @Test fun 起点是按钮终点是整屏() {
    assertEquals(button, at(0f, 0f))
    assertEquals(Rect(0f, 0f, 430f, 932f), at(1f, 1f))
  }

  @Test fun 放大镜原位不动框往左长() = (0..10).forEach { step ->
    val now = at(step / 10f, 0f)
    assertEquals(button.right, now.right, .01f)
    assertEquals(button.top, now.top, .01f)
    assertTrue(now.left <= button.left)
  }

  @Test fun 菜单最高半屏也不伸到键盘底下() {
    assertEquals(466f, searchMenuHeight(932f, 0f, 50f, 900f), .01f)
    assertEquals(932f - 500f - 62f, searchMenuHeight(932f, 500f, 50f, 900f), .01f)
    assertEquals(204f, searchMenuHeight(932f, 300f, 50f, 204f), .01f)
  }
}
