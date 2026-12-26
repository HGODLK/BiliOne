package com.biliss.core.bili

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BangumiExploreParsingTest {
  @Test
  fun normalizesLandscapeAndPosterModulesWithoutIncludingFilters() {
    val response =
      JSONObject(
        """
        {
          "code": 0,
          "data": {"modules": [
            {"style":"web_index_v3","items":[{"title":"类型"}]},
            {"style":"web_hot_v3","title":"热门推荐","items":[{
              "title":"横封面","cover":"//i0.hdslb.com/hot.png",
              "big_cover":"//i0.hdslb.com/hot-hero.png",
              "hover":{"img":"//i0.hdslb.com/hot-hover.png"},
              "link":"https://www.bilibili.com/bangumi/play/ep101"
            }]},
            {"style":"web_rank_v3","title":"排行榜","items":[{
              "title":"竖封面","cover":"//i0.hdslb.com/rank.png",
              "sub_title":"全站热度","link":"https://www.bilibili.com/bangumi/play/ss202"
            }]}
          ]}
        }
        """
          .trimIndent()
      )

    val page = BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)

    assertEquals(listOf("热门推荐", "排行榜"), page.sections.map { it.title })
    assertEquals(BangumiExploreSectionKind.HOT, page.sections[0].kind)
    assertEquals(BangumiExploreSectionKind.RANKING, page.sections[1].kind)
    assertEquals(BangumiExploreCardStyle.LANDSCAPE, page.sections[0].items.single().style)
    assertEquals("https://i0.hdslb.com/hot-hover.png", page.sections[0].items.single().heroCoverUrl)
    assertEquals(BangumiExploreCardStyle.POSTER, page.sections[1].items.single().style)
    assertEquals(202L, page.sections[1].items.single().seasonId)
  }

  @Test
  fun expandsTimelineEpisodesAndKeepsTheirParentLabel() {
    val response =
      JSONObject(
        """
        {"code":0,"data":{"modules":[{
          "style":"web_timeline_v3","title":"时间表","items":[{
            "text":"今天更新","episodes":[{
              "title":"第 3 集","cover":"//i0.hdslb.com/ep.png",
              "link":"https://www.bilibili.com/bangumi/play/ep303"
            }]
          }]
        }]}}}
        """
          .trimIndent()
      )

    val item =
      BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)
        .sections
        .single()
        .items
        .single()

    assertEquals("第 3 集", item.title)
    assertEquals("今天更新", item.subtitle)
    assertEquals(BangumiExploreCardStyle.POSTER, item.style)
    assertTrue(item.coverUrl.startsWith("https://"))
    assertEquals(
      BangumiExploreSectionKind.TIMELINE,
      BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)
        .sections
        .single()
        .kind,
    )
  }

  @Test
  fun parsesFeedSubItemsAsPosterRecommendationsWithRatings() {
    val response =
      JSONObject(
        """
        {"code":0,"data":{"modules":[{"style":"web_feed_v3","title":"猜你喜欢","items":[{
          "sub_items":[{"title":"推荐番剧","cover":"//i0.hdslb.com/recommend.png",
            "card_style":"v_card","rating":"9.9","rating_count":123,
            "link":"https://www.bilibili.com/bangumi/play/ss404"}]
        }]}]}}
        """
          .trimIndent()
      )

    val item =
      BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)
        .sections
        .single()
        .items
        .single()

    assertEquals(
      BangumiExploreSectionKind.FEED,
      BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)
        .sections
        .single()
        .kind,
    )
    assertEquals(BangumiExploreCardStyle.POSTER, item.style)
    assertEquals("https://i0.hdslb.com/recommend.png", item.coverUrl)
    assertEquals(9.9, item.rating ?: 0.0, 0.001)
    assertEquals(123L, item.ratingCount)
  }

  @Test
  fun keepsAllFeedItemsForIncrementalPresentation() {
    val feedItems = JSONArray()
    repeat(28) { index ->
      feedItems.put(
        JSONObject()
          .put("title", "推荐$index")
          .put("cover", "//i0.hdslb.com/feed-$index.png")
          .put("link", "https://www.bilibili.com/bangumi/play/ss${index + 1}")
      )
    }
    val response =
      JSONObject()
        .put("code", 0)
        .put(
          "data",
          JSONObject()
            .put(
              "modules",
              JSONArray().put(JSONObject().put("style", "web_feed_v3").put("items", feedItems)),
            ),
        )

    assertEquals(
      28,
      BiliBangumiApi.parseBangumiExplorePage(response, BangumiExploreCategory.ANIME)
        .sections
        .single()
        .items
        .size,
    )
  }

  @Test
  fun 头图只收横版大图_更新集数和标签分开() {
    val page = BiliBangumiApi.parseBangumiExplorePage(JSONObject("""{"code":0,"data":{"modules":[
      {"style":"web_banner_v2","title":"banner","items":[
        {"title":"细长横幅","cover":"//a.png","link":"https://www.bilibili.com/bangumi/play/ep1"},
        {"title":"有大图","cover":"//b.png","hover":{"img":"//b-wide.png","text":["动画","喜剧","9.2分"]},"rating":"9.2","link":"https://www.bilibili.com/bangumi/play/ep2"}]},
      {"style":"web_hot_v2","title":"推荐模块","items":[
        {"title":"连载中","cover":"//c.png","hover":{"img":"//c-wide.png","text":["原创","更新至第19话"]},"season_id":3,"link":"https://www.bilibili.com/bangumi/play/ss3"}]}]}}"""), BangumiExploreCategory.MOVIE)
    assertEquals(listOf("有大图"), page.banner.map { it.title })
    assertEquals(listOf("动画", "喜剧"), page.banner.single().tags)
    assertEquals("热门推荐", page.sections.single().title)
    assertEquals("更新至第19话", page.sections.single().items.single().update)
    assertEquals(listOf("原创"), page.sections.single().items.single().tags)
  }

  @Test
  fun 时间表按天分组_没有名字的不要() {
    val days = BiliBangumiApi.parseBangumiTimetable(JSONObject("""{"code":0,"result":[
      {"date":"12-24","day_of_week":4,"is_today":0,"episodes":[]},
      {"date":"12-25","day_of_week":5,"is_today":1,"episodes":[
        {"season_id":7,"episode_id":70,"title":"镇魂街 第五季","ep_cover":"http://i0.hdslb.com/a.jpg","pub_index":"第4话","pub_time":"11:00","published":1},
        {"season_id":8,"episode_id":80,"title":"","pub_index":"第1话"}]}]}"""))
    assertEquals(listOf(false, true), days.map { it.today })
    val episode = days[1].episodes.single()
    assertEquals("第4话", episode.index)
    assertEquals("https://i0.hdslb.com/a.jpg", episode.coverUrl)
    assertTrue(episode.published)
  }
}
