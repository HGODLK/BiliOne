package com.biliss.core.playerui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PictureSidesTest {
  @Test fun 画面按比例放在中间() {
    assertEquals(Rect(200f, 0f, 1800f, 900f), fitArea(Rect(0f, 0f, 2000f, 900f), 16f / 9f))
    assertEquals(Rect(0f, 100f, 1600f, 1000f), fitArea(Rect(0f, 0f, 1600f, 1100f), 16f / 9f))
  }

  @Test fun 平时黑边和页面同色全屏才按设置压暗() {
    val paper = Color(0xFF302018)
    assertEquals(paper, sidePaper(paper, 0f, 0f))
    assertEquals(Color.Black, sidePaper(paper, 0f, 1f))
    assertEquals(paper, sidePaper(paper, .3f, 1f))
  }
}
