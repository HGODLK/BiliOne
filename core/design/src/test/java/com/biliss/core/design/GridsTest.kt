package com.biliss.core.design

import org.junit.Assert.assertEquals
import org.junit.Test

class GridsTest {
  @Test fun 抽屉八成屏高_不过高也不过矮() {
    assertEquals(680f, drawerHeight(932f), 0f)
    assertEquals(480f, drawerHeight(600f), .01f)
    assertEquals(320f, drawerHeight(360f), 0f)
    assertEquals("屏幕比最矮的还矮就占满", 200f, drawerHeight(200f), 0f)
  }

  @Test fun 抽屉往下拉过一段才收() {
    assertEquals(true, drawerStaysOpen(.98f, 12f, 0f, 0f, completed = true))
    assertEquals(false, drawerStaysOpen(.7f, 200f, 0f, 0f, completed = true))
    assertEquals("甩得快就收", false, drawerStaysOpen(.9f, 60f, 1500f, 0f, completed = true))
    assertEquals("手势被打断就留着", true, drawerStaysOpen(.5f, 300f, 0f, 0f, completed = false))
  }

  @Test fun 窄屏固定列数宽屏按最小宽度排() {
    assertEquals(2, fitColumns(380f, 2, 224f))
    assertEquals(3, fitColumns(700f, 2, 224f))
    assertEquals(5, fitColumns(1320f, 2, 224f))
    assertEquals(2, fitColumns(560f, 2, 400f))
  }
}
