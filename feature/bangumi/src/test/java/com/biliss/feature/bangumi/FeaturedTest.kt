package com.biliss.feature.bangumi

import androidx.compose.ui.unit.IntSize
import com.biliss.core.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 本期推荐一天只取一次：存下去的读回来要一样，图按屏幕真正用到的大小取。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class FeaturedTest {
  @Test fun 存下来的名单读回来一样() {
    val items = listOf(
      CoverItem("a", "深海来信", "奇幻", "https://a/banner.jpg", "https://a/poster.jpg", Route.Bangumi(7, 8, "深海来信", "https://a/banner.jpg"), "9.6 分", "一座灯塔"),
      CoverItem("b", "灯塔直播", "", "https://b/banner.jpg", "", Route.Live(99, "灯塔直播", "https://b/banner.jpg"), "", ""),
    )
    val back = Featured.read(Featured.write(FeaturedDay("2026-12-26", items)))
    assertEquals("2026-12-26", back.day)
    assertEquals(items.map { it.id to it.summary }, back.items.map { it.id to it.summary })
    assertEquals(items.map { it.poster to it.highlight }, back.items.map { it.poster to it.highlight })
    assertEquals(7L to 8L, (back.items[0].route as Route.Bangumi).let { it.seasonId to it.episodeId })
    assertEquals(99L, (back.items[1].route as Route.Live).roomId)
  }

  @Test fun 图不小于屏幕上那一块() {
    val phone = featuredSize(1290, 2796, tall = true)
    assert(phone.width >= 1290 && phone.height >= 2796 * PosterShare - 2) { "$phone" }
    assertEquals(IntSize(3285, 1847), featuredSize(1848, 2960, tall = false))
  }
}
