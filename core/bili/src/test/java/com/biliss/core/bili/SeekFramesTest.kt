package com.biliss.core.bili

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SeekFramesTest {
  private fun frames(json: String) = BiliVideoApi.parseSeekFrames(JSONObject(json))

  @Test fun 按时间找到对应的小格() {
    val frames = frames("""{"image":["//i0.hdslb.com/a.jpg","//i0.hdslb.com/b.jpg"],"index":[0,0,10,20,30,40,50],"img_x_len":2,"img_y_len":2,"img_x_size":160,"img_y_size":90}""")!!
    assertEquals("https://i0.hdslb.com/a.jpg", frames.sheets.first())
    fun at(ms: Long) = frames.at(ms).let { listOf(it.sheet, it.column, it.row) }
    assertEquals(listOf(0, 0, 0), at(0))
    assertEquals(listOf(0, 0, 0), at(9_000))
    assertEquals(listOf(0, 1, 0), at(12_000))
    assertEquals(listOf(0, 0, 1), at(25_000))
    assertEquals(listOf(1, 0, 0), at(40_000))
    assertEquals(listOf(1, 1, 0), at(999_000))
  }

  @Test fun 没有缩略图就只显示时间() {
    assertNull(frames("""{"image":[],"index":[],"img_x_len":10,"img_y_len":10,"img_x_size":160,"img_y_size":90}"""))
    assertNull(frames("""{"image":["//a.jpg"],"index":[0]}"""))
  }
}
