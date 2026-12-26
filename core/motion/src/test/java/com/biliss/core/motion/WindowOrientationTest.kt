package com.biliss.core.motion

import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowOrientationTest {
  @Test fun 手机页面锁竖屏只有横版视频全屏时转横() {
    assertEquals(SCREEN_ORIENTATION_PORTRAIT, pageOrientation(398))
    assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, fullscreenOrientation(398, 16f / 9f))
    assertEquals(SCREEN_ORIENTATION_PORTRAIT, fullscreenOrientation(398, 9f / 16f))
  }

  @Test fun 平板仅普通页面和方形视频跟随系统方向() {
    assertEquals(SCREEN_ORIENTATION_UNSPECIFIED, pageOrientation(800))
    assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, fullscreenOrientation(800, 16f / 9f))
    assertEquals(SCREEN_ORIENTATION_PORTRAIT, fullscreenOrientation(800, 9f / 16f))
    assertEquals(SCREEN_ORIENTATION_UNSPECIFIED, fullscreenOrientation(800, 1f))
    assertEquals(SCREEN_ORIENTATION_UNSPECIFIED, fullscreenOrientation(800, 0f))
  }
}
