package com.biliss.feature.offline

import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.BangumiSection
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.offline.OfflineChoice
import com.biliss.core.offline.OfflineEntry
import com.biliss.core.offline.OfflineItem
import com.biliss.core.offline.OfflineKind
import com.biliss.core.offline.OfflineRequest
import com.biliss.core.offline.OfflineState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheTargetsTest {
  private fun item(bvid: String, number: Int, created: Long, collection: Long = 0L) = OfflineItem(OfflineEntry(
    OfflineRequest(OfflineKind.VIDEO, "t", "p$number", "", bvid, 1L, created, number, 1L, collection), OfflineChoice(80, "", null, true, true), 0L, created, created), OfflineState.COMPLETED)

  @Test fun 没有分P信息时缓存整个视频() {
    val info = VideoInfo("BV1", 1, 9, "标题", "c", "UP", "", 2, 60, 0, 0, 0, 0, 0, 0, 0, 0, "", emptyList())
    assertEquals(listOf(9L), videoTargets(info).map { it.cid })
    assertEquals(listOf(1, 2), videoTargets(info.copy(pages = listOf(VideoPage(1, 9, "a", 1), VideoPage(2, 10, "b", 1)))).map { it.number })
  }

  @Test fun 番剧正片在前且绑定会员() {
    fun episode(id: Long, title: String) = BangumiEpisode(id, id, "", id, title, "", "", 60)
    val season = BangumiSeason(5, 0, "番", "c", "", "", emptyList(), emptyList(), "", null, 0, 0, 0, 0, false, listOf(episode(1, "1")), emptyList(),
      listOf(BangumiSection(1, "花絮", listOf(episode(2, "PV"), episode(1, "1")))), 1)
    val targets = seasonTargets(season)
    assertEquals(listOf("第1话", "PV"), targets.map { it.part })
    assertTrue(targets.all { it.requiresVip })
  }

  @Test fun 同一稿件成组且新的在前() {
    val groups = groupItems(listOf(item("A", 2, 1), item("A", 1, 2), item("B", 1, 5), item("C", 1, 3, 7), item("D", 2, 4, 7)))
    assertEquals(listOf(listOf("p1"), listOf("p1", "p2"), listOf("p1", "p2")), groups.map { g -> g.map { it.entry.request.part } })
  }

  @Test fun 没有码率时不估算() {
    assertEquals(0L, estimateBytes(0, 100, 1000))
    assertEquals(1_000_000L, estimateBytes(7_000_000, 1_000_000, 1_000))
  }
}
