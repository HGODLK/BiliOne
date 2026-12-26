package com.biliss.core.bili

import org.junit.Assert.assertEquals
import org.junit.Test

class RichTokensTest {
  @Test fun 混合正文按顺序拆分() {
    val tokens = parseRichText(
      "@小明 看3:05的[doge]https://www.bilibili.com/video/BV1xx411c7mD?p=1，还有cv12345",
      emotes = mapOf("[doge]" to "e"), mentions = listOf(CommentMention(7, "小明")), times = true)
    assertEquals(
      listOf(
        RichToken.Mention("小明", 7), RichToken.Text(" 看"), RichToken.Time("3:05", 185), RichToken.Text("的"),
        RichToken.Emote("[doge]", "e"), RichToken.Video("BV1xx411c7mD", "BV1xx411c7mD"), RichToken.Text("，还有"),
        RichToken.Article(12345, "cv12345"),
      ), tokens)
  }

  @Test fun 标注标题优先于裸编号且搜索词不变成链接() {
    val jumps = listOf(
      CommentJumpLink("BV1xx411c7mD", "某视频"),
      CommentJumpLink("原神", "原神", pcUrl = "https://search.bilibili.com/all?keyword=x"))
    assertEquals(listOf(RichToken.Text("原神"), RichToken.Video("BV1xx411c7mD", "某视频")),
      parseRichText("原神BV1xx411c7mD", jumps = jumps))
  }

  @Test fun 长昵称不会被短昵称截断() {
    val mentions = listOf(CommentMention(1, "小明"), CommentMention(2, "小明同学"))
    assertEquals(listOf(RichToken.Mention("小明同学", 2)), parseRichText("@小明同学", mentions = mentions))
  }

  @Test fun 时间点支持小时且不误判比分和未开启时() {
    assertEquals(listOf(RichToken.Time("1:02:03", 3723)), parseRichText("1:02:03", times = true))
    assertEquals(listOf(RichToken.Text("2:75")), parseRichText("2:75", times = true))
    assertEquals(listOf(RichToken.Text("1:02")), parseRichText("1:02"))
  }

  @Test fun 链接去掉句末标点() {
    assertEquals(listOf(RichToken.Link("https://a.com/x", "网页链接"), RichToken.Text(".")), parseRichText("https://a.com/x."))
  }
}
