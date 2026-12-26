package com.biliss.core.design

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverToneTest {
  @Test fun 互补色不会混成灰褐色而是取占优的一方() {
    val pixels = IntArray(100) { if (it < 60) 0xFFD02020.toInt() else 0xFF20D0D0.toInt() }
    val hue = dominantHue(pixels)
    assertTrue(hue.hue < 15f || hue.hue > 345f)
    assertEquals(1f, hue.chroma, 0f)
  }

  @Test fun 黑白封面退成中性色() {
    val hue = dominantHue(IntArray(100) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() })
    assertEquals(0f, hue.chroma, 0f)
    toneOf(hue, dark = true).glow.let { assertEquals(it.red, it.blue, .01f) }
  }

  @Test fun 任何色相下按钮文字对比度都够() {
    for (dark in listOf(true, false)) for (hue in 0 until 360 step 10) {
      val tone = toneOf(CoverHue(hue.toFloat(), 1f), dark)
      val a = tone.accent.luminance() + .05f
      val b = tone.onAccent.luminance() + .05f
      assertTrue("色相 $hue dark=$dark", maxOf(a, b) / minOf(a, b) >= 4.5f)
    }
  }
}
