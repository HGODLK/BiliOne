package com.biliss.core.design

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurTest {
  private fun blur(source: IntArray, width: Int, height: Int): IntArray {
    val middle = IntArray(source.size)
    val out = IntArray(source.size)
    blurLines(source, middle, width, height, 2)
    blurLines(middle, out, height, width, 2)
    return out
  }

  @Test fun 纯色模糊后不变() {
    val source = IntArray(6 * 4) { 0xFF336699.toInt() }
    assertArrayEquals(source, blur(source, 6, 4))
  }

  @Test fun 亮点向四周均匀散开且方向不颠倒() {
    val source = IntArray(9 * 7) { 0xFF000000.toInt() }
    source[3 * 9 + 6] = 0xFFFFFFFF.toInt()
    val out = blur(source, 9, 7)
    fun red(x: Int, y: Int) = out[y * 9 + x] shr 16 and 255
    assertTrue(red(6, 3) > 0 && red(4, 3) > 0 && red(8, 5) > 0)
    assertTrue(red(1, 3) == 0 && red(6, 0) == 0)
  }
}
