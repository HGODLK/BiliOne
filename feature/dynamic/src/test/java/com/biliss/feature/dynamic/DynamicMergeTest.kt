package com.biliss.feature.dynamic

import com.biliss.core.bili.SpaceDynamicItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DynamicMergeTest {
  private fun item(id: String, likes: Long = 0) = SpaceDynamicItem(id, "", 0, 1, "", "", commentOid = 1, commentType = 17, likeCount = likes)

  @Test fun 新动态置顶而旧动态只更新计数() {
    val merged = mergeLatest(listOf(item("2"), item("1")), listOf(item("3"), item("2", 9)))
    assertEquals(listOf("3", "2", "1"), merged.map { it.id })
    assertEquals(9L, merged[1].likeCount)
  }

  @Test fun 没有变化时返回原列表避免重组() {
    val list = listOf(item("2"), item("1"))
    assertSame(list, mergeLatest(list, listOf(item("2"))))
  }

  @Test fun 解析展示用数字和时长() {
    assertEquals(123_000L, parseCount("12.3万"))
    assertEquals(856L, parseCount("856弹幕"))
    assertEquals(3723L, parseClock("1:02:03"))
    assertEquals(0L, parseClock("直播"))
  }

  @Test fun 底色视频取封面图文取头像() {
    val plain = item("1").copy(authorFace = "face", images = listOf(com.biliss.core.bili.SpaceDynamicImage("photo", 1, 1)))
    assertEquals("face", plain.colorSource())
    assertEquals("cover", plain.copy(article = com.biliss.core.bili.ArticleItem(1, "", coverUrl = "cover")).colorSource())
  }
}
