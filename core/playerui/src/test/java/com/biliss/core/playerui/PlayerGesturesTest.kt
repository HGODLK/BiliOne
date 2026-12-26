package com.biliss.core.playerui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerGesturesTest {
  @Test fun 双指小幅抖动不触发全屏() {
    assertNull(pinchDirection(400f, 405f, 28f))
    assertEquals(true, pinchDirection(400f, 440f, 28f))
    assertEquals(false, pinchDirection(400f, 360f, 28f))
    // 跨度很大时按比例要求更多位移。
    assertNull(pinchDirection(1200f, 1235f, 28f))
  }

  @Test fun 竖向手势按状态和位置分工() {
    assertEquals(VerticalAction.ENTER_FULLSCREEN, verticalAction(false, .5f, false, true, true))
    assertNull(verticalAction(false, .5f, true, true, true))
    assertEquals(VerticalAction.BRIGHTNESS, verticalAction(true, .1f, true, true, true))
    assertEquals(VerticalAction.VOLUME, verticalAction(true, .9f, false, true, true))
    assertEquals(VerticalAction.EXIT_FULLSCREEN, verticalAction(true, .5f, true, true, true))
    // 没全屏时两侧一样管亮度和音量。
    assertEquals(VerticalAction.BRIGHTNESS, verticalAction(false, .1f, false, true, true))
    assertEquals(VerticalAction.VOLUME, verticalAction(false, .9f, true, true, true))
    // 关掉的那一侧按中间处理。
    assertEquals(VerticalAction.EXIT_FULLSCREEN, verticalAction(true, .1f, true, false, true))
    assertEquals(VerticalAction.ENTER_FULLSCREEN, verticalAction(false, .9f, false, true, false))
  }

  @Test fun 倍速标签去掉多余的零() {
    assertEquals("倍速", speedLabel(1f))
    assertEquals("1.5x", speedLabel(1.5f))
    assertEquals("2x", speedLabel(2f))
  }
}
