package com.biliss.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSheetTest {
  @Test fun 手机窗口保留宽图两侧并按整像素居中() {
    for (width in 120..600) {
      val height = (width * 3 + 2) / 4
      val full = videoSheetWidth(width, height)
      assertEquals(0, (full - width) % 2)
      assertTrue(full >= height * FeedCoverRatio)
      assertTrue(full - height * FeedCoverRatio < 2f)
    }
  }
}
