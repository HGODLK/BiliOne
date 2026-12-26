package com.biliss.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class GridColumnsTest {
  @Test fun 手机固定两列平板按设置且不低于可读宽度() {
    assertEquals(2, gridColumns(398f, 6))
    assertEquals(4, gridColumns(845f, 5))
    assertEquals(5, gridColumns(1352f, 5))
  }
}
