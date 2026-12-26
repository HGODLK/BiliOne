package com.biliss.feature.video

import com.biliss.core.bili.VideoCollection
import com.biliss.core.bili.VideoCollectionEpisode
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextEpisodeTest {
  private val pages = listOf(VideoPage(1, 11, "上", 60), VideoPage(2, 12, "下", 60))

  private fun episode(id: String) = VideoCollectionEpisode(0, id, 0, id, "", 0, "", "", 0, 0, 0, 0)

  private fun info(pages: List<VideoPage>, collection: VideoCollection?) =
    VideoInfo("BV2", 2, 11, "", "", "", "", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, "", pages, collection)

  @Test fun 先播完分P再进入合集下一集() {
    val value = info(pages, VideoCollection(1, "合集", listOf(episode("BV1"), episode("BV2"), episode("BV3"))))
    assertEquals(NextEpisode.Page(pages[1]), nextEpisode(value, pages[0]))
    assertEquals("BV3", (nextEpisode(value, pages[1]) as NextEpisode.Episode).episode.bvid)
  }

  @Test fun 最后一集没有下一集() {
    assertNull(nextEpisode(info(pages.take(1), null), pages[0]))
    assertNull(nextEpisode(info(pages.take(1), VideoCollection(1, "合集", listOf(episode("BV1"), episode("BV2")))), pages[0]))
  }

  @Test fun 只有多P或合集才显示选集标签() {
    assertEquals(2, videoTabs(info(pages.take(1), null)).size)
    assertEquals(3, videoTabs(info(pages, null)).size)
  }
}
