package com.biliss.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturePaperTest {
  private val dark = Color(0xFF121212)
  private val light = Color(0xFFFAFAFA)

  @Test fun 上下黑条不算画面() {
    val pixels = IntArray(16 * 9) { if (it / 16 in 2..6) 0xFF2040C0.toInt() else 0xFF000000.toInt() }
    assertEquals(IntRect(0, 2, 16, 7), pictureArea(pixels, 16, 9))
  }

  @Test fun 全黑的转场画面不算数() = assertNull(pictureArea(IntArray(16 * 9) { 0xFF000000.toInt() }, 16, 9))

  @Test fun 深色主题偏暗浅色主题很浅() = (0 until 360 step 15).forEach { hue ->
    assertTrue(paperColor(CoverHue(hue.toFloat(), 1f), dark).luminance() < .06f)
    assertTrue(paperColor(CoverHue(hue.toFloat(), 1f), light).luminance() > .6f)
  }

  @Test fun 黑白灰的画面用中性底色() {
    assertEquals(dark, paperColor(CoverHue(200f, 0f), dark))
    val gray = paperColor(CoverHue(200f, 0f), light)
    assertEquals(gray.red, gray.blue, .01f)
    assertTrue("不留一片白", gray.red < light.red)
  }

  @Test fun 差不多的颜色不换免得一直飘() {
    assertTrue(CoverHue(358f, .5f).near(CoverHue(4f, .52f)))
    assertFalse(CoverHue(10f, .5f).near(CoverHue(60f, .5f)))
    assertTrue("没有颜色时色相不算数", CoverHue(10f, .02f).near(CoverHue(200f, .03f)))
  }

}
