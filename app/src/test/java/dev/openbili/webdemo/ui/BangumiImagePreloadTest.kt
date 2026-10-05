package dev.openbili.webdemo.ui

import dev.openbili.webdemo.api.BangumiRecommendation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BangumiImagePreloadTest {
  @Test
  fun largeCarouselOnlyPreloadsCurrentAndTwoNeighbors() {
    val items = (0 until 100).map(::item)
    assertEquals(listOf("50", "51", "49"), bangumiImagePreloadItems(items, 50).map { it.stableId })
  }

  @Test
  fun preloadWrapsAtBothEndsOfInfiniteCarousel() {
    val items = (0 until 9).map(::item)
    assertEquals(listOf("0", "1", "8"), bangumiImagePreloadItems(items, 0).map { it.stableId })
    assertEquals(listOf("8", "0", "7"), bangumiImagePreloadItems(items, 8).map { it.stableId })
  }

  @Test
  fun shortAndEmptyCarouselsDoNotDuplicateRequests() {
    assertEquals(1, bangumiImagePreloadItems(listOf(item(0)), 0).size)
    assertEquals(2, bangumiImagePreloadItems(listOf(item(0), item(1)), 1).size)
    assertTrue(bangumiImagePreloadItems(emptyList(), 0).isEmpty())
  }

  private fun item(index: Int) =
    BangumiRecommendation(
      stableId = "$index",
      title = "$index",
      bannerUrl = "https://image/banner-$index",
      cardUrl = "https://image/card-$index",
      targetUrl = "https://www.bilibili.com/bangumi/play/ss$index",
      position = index,
    )
}
