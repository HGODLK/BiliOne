package com.biliss.feature.bangumi

import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiExploreCardStyle
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiExploreItem
import com.biliss.core.bili.BangumiExplorePage
import com.biliss.core.bili.BangumiExploreSection
import com.biliss.core.bili.BangumiExploreSectionKind
import com.biliss.core.bili.BangumiIndexQuery
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.BangumiSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BangumiRulesTest {
  private fun episode(id: Long, title: String, long: String = "") = BangumiEpisode(id, id, "BV$id", id, title, long, "", 0L)

  private fun season(episodes: List<BangumiEpisode>, sections: List<BangumiSection> = emptyList(), type: Int = 1) =
    BangumiSeason(1, 1, "作品", "", "", "番剧", emptyList(), emptyList(), "", null, 0, 0, 0, 0, false, episodes, emptyList(), sections, type)

  @Test fun 标题按类型补单位() {
    assertEquals("第3话  重逢", episode(1, "3", "重逢").fullTitle(1))
    assertEquals("第3集", episode(1, "3").fullTitle(5))
    assertEquals("特别篇", episode(1, "特别篇").fullTitle(1))
  }

  @Test fun 上千集也能分段和按集数找() {
    val value = season((1..1205).map { episode(it.toLong(), "$it", if (it == 88) "第 12 封信" else "") })
    assertEquals(13, value.episodes.pages())
    assertEquals(1201L, value.episodes.page(12).first().id)
    assertEquals("输集数，那一集排最前面", 12L, value.matching("12").first().id)
    assertEquals("标题里带的也找得到", true, value.matching("12").any { it.id == 88L })
    assertEquals(emptyList<BangumiEpisode>(), value.matching("灯塔"))
  }

  @Test fun 花絮播完只接同组下一条() {
    val value = season(listOf(episode(1, "1"), episode(2, "2")), listOf(BangumiSection(9, "花絮", listOf(episode(8, "a"), episode(9, "b")))))
    assertEquals(2L, value.next(1)?.id)
    assertNull(value.next(2))
    assertEquals(9L, value.next(8)?.id)
    assertNull(value.next(9))
  }

  @Test fun 进入时依次采用指定集_服务端_本机() {
    val value = season(listOf(episode(1, "1"), episode(2, "2"), episode(3, "3")))
    assertEquals(3L, value.entry(3, 2, 1)?.id)
    assertEquals(2L, value.entry(0, 2, 3)?.id)
    assertEquals(3L, value.entry(0, 77, 3)?.id)
    assertEquals(1L, value.entry(0, 0, 0)?.id)
  }

  @Test fun 影视年份走上映日期_番剧走年份() {
    val movie = IndexFilter.YEAR.options(BangumiExploreCategory.MOVIE, 2026)[1].second
    assertEquals("[2026-01-01 00:00:00,2027-01-01 00:00:00)", movie)
    assertEquals(movie, BangumiIndexQuery().with(IndexFilter.YEAR, BangumiExploreCategory.MOVIE, movie).releaseDate)
    assertEquals("[2026,2027)", IndexFilter.YEAR.options(BangumiExploreCategory.ANIME, 2026)[1].second)
    assertEquals("职场" to "10047", IndexFilter.STYLE.options(BangumiExploreCategory.ANIME, 2026).last())
  }

  private fun work(id: Long, score: Double? = null, update: String = "") = BangumiExploreItem("w$id", "作品$id", "", "c", "u", id, 0, BangumiExploreCardStyle.POSTER, rating = score, update = update)

  @Test fun 头图推过的不在热门里重复_追更频道先排行() {
    val hot = BangumiExploreSection("hot", "热门", listOf(work(1), work(2)), BangumiExploreSectionKind.HOT)
    val rank = BangumiExploreSection("rank", "排行", listOf(work(3)), BangumiExploreSectionKind.RANKING)
    val feed = BangumiExploreSection("feed", "猜你喜欢", listOf(work(4)), BangumiExploreSectionKind.FEED)
    val mine = BangumiExploreSection("mine", "正在追", listOf(work(5)))
    val anime = layoutOf(BangumiExplorePage(BangumiExploreCategory.ANIME, listOf(hot, mine, rank, feed)))
    assertEquals(1L, anime.hero?.seasonId)
    assertEquals(listOf("rank", "hot"), anime.shelves.map { it.stableId })
    assertEquals(listOf(2L), anime.shelves[1].items.map { it.seasonId })
    assertEquals("feed", anime.feed?.stableId)
    val tv = layoutOf(BangumiExplorePage(BangumiExploreCategory.TV, listOf(hot, rank), listOf(work(9))))
    assertEquals(9L, tv.hero?.seasonId)
    assertEquals(listOf("hot", "rank"), tv.shelves.map { it.stableId })
  }

  @Test fun 追更看集数_挑片看评分() {
    val item = work(1, 9.2, "更新至第19话")
    assertEquals("第19话", item.highlight(BangumiExploreCategory.ANIME))
    assertEquals("9.2", item.highlight(BangumiExploreCategory.MOVIE))
    assertEquals("第19话", work(1, null, "更新至第19话").highlight(BangumiExploreCategory.VARIETY))
  }

  @Test fun 封面推过一段才跟手半路松手看方向() {
    org.junit.Assert.assertTrue("起步有阻力", pushed(40f, 80f) < 40f)
    assertEquals("过了那一段一比一跟手", 100f, pushed(300f, 80f) - pushed(200f, 80f), .01f)
    assertEquals(0f, pushed(-30f, 80f), 0f)
    assertEquals(true, caughtTarget(.1f, 9_000f))
    assertEquals(false, caughtTarget(.9f, -9_000f))
    assertEquals(true, caughtTarget(.6f, 0f))
    assertEquals(false, caughtTarget(.4f, 0f))
  }
}
