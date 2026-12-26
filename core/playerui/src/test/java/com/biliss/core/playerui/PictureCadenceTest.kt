package com.biliss.core.playerui

import org.junit.Assert.assertEquals
import org.junit.Test

class PictureCadenceTest {
  @Test fun 取图超时后能回到原来的频率() {
    val cadence = PictureCadence()
    assertEquals(45L, cadence.waitAfter(5))
    assertEquals(55L, cadence.waitAfter(45))
    repeat(5) { assertEquals(155L, cadence.waitAfter(45)) }
    repeat(3) { assertEquals(195L, cadence.waitAfter(5)) }
    repeat(4) { assertEquals(95L, cadence.waitAfter(5)) }
    assertEquals(45L, cadence.waitAfter(5))
  }
}
