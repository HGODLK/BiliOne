package dev.openbili.webdemo.video

import androidx.compose.ui.unit.dp
import dev.openbili.webdemo.api.VideoCollection
import dev.openbili.webdemo.api.VideoCollectionEpisode
import dev.openbili.webdemo.api.VideoCollectionSection
import dev.openbili.webdemo.api.VideoInfo
import dev.openbili.webdemo.api.VideoPage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSelectionTest {
  @Test
  fun `multi page collection exposes page and collection choices`() {
    val episode = episode("BV1", 101L)
    val collection =
      VideoCollection(
        id = 9L,
        title = "测试合集",
        episodes = listOf(episode),
        sections = listOf(VideoCollectionSection(90L, "第一章", listOf(episode))),
      )

    val groups =
      videoSelectionGroups(
        currentBvid = "BV1",
        pages = listOf(page(1, 101L), page(2, 102L)),
        collection = collection,
      )

    assertEquals(listOf("分P", "合集"), groups.map(VideoSelectionGroup::title))
  }

  @Test
  fun `collection selection keeps cid and distinguishes pages sharing a bvid`() {
    val first = episode("BV1", 101L)
    val second = episode("BV1", 102L)
    val episodes = listOf(first, second)

    assertFalse(collectionEpisodeSelected(first, episodes, "BV1", 102L))
    assertTrue(collectionEpisodeSelected(second, episodes, "BV1", 102L))
    assertEquals(102L, feedItemFromCollectionEpisode(second).playbackPage?.cid)
    assertEquals(
      "(2/2)",
      selectionProgressText(collectionSelectedIndex(episodes, "BV1", 102L), episodes.size),
    )
  }

  @Test
  fun `opening selects current chapter even when the same bvid exists in earlier chapters`() {
    val info = selectionInfo()
    val groups = videoSelectionGroups(info.bvid, info.pages, info.collection)
    assertEquals("collection:9:92", currentVideoSelectionGroup(groups, "BV1", 102L))
    assertEquals("collection:9:93", currentVideoSelectionGroup(groups, "BV2", 201L))
  }

  @Test
  fun `unknown duplicated bvid page does not falsely mark the first episode as playing`() {
    val episodes = listOf(episode("BV1", 101L), episode("BV1", 102L))
    assertEquals(-1, collectionSelectedIndex(episodes, "BV1", 999L))
    assertEquals("(—/2)", selectionProgressText(-1, 2))
    assertEquals(0, collectionSelectedIndex(listOf(episodes.first()), "BV1", 999L))
  }

  @Test
  fun `pure multi page video uses page group`() {
    val groups = videoSelectionGroups("BV1", listOf(page(1, 101L), page(2, 102L)), null)
    assertEquals("pages:BV1", currentVideoSelectionGroup(groups, "BV1", 102L))
  }

  @Test
  fun `switching cid in the same video follows its collection chapter`() {
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", selectionInfo(), 101L)
    state.open()
    assertEquals("collection:9:91", state.selectedGroupKey)
    state.update("BV1", selectionInfo(), 102L)
    assertTrue(state.expanded)
    assertEquals("collection:9:92", state.selectedGroupKey)
  }

  @Test
  fun `selection stays expanded through loading but unrelated navigation closes it`() {
    val initial = selectionInfo()
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", initial, 102L)
    state.open()
    assertEquals("collection:9:92", state.selectedGroupKey)
    state.showEpisodePages("BV2", "BV2:201")
    state.update("BV2:201", null, 201L)
    assertTrue(state.expanded)
    assertTrue(state.loading)
    assertEquals(initial, state.info)
    state.update("BV2:201", initial.copy(bvid = "BV2", pages = listOf(page(1, 201L))), 201L)
    assertTrue(state.expanded)
    assertEquals("pages:BV2", state.selectedGroupKey)
    assertFalse(state.loading)
    state.update("BV3", null, 0L)
    assertFalse(state.visible)
  }

  @Test
  fun `reopening restores current chapter after browsing a different group`() {
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", selectionInfo(), 102L)
    state.open()
    state.selectedGroupKey = "collection:9:91"
    state.close()
    state.open()
    assertEquals("collection:9:92", state.selectedGroupKey)
    state.selectedGroupKey = "pages:BV1"
    state.update("BV1", selectionInfo(), 101L)
    assertEquals("pages:BV1", state.selectedGroupKey)
  }

  @Test
  fun `current episode opens pages without a video or cid change`() {
    val info = selectionInfo()
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", info, 102L)
    state.open()
    state.showEpisodePages("BV1")
    state.update("BV1", info, 102L)
    assertTrue(state.expanded)
    assertEquals("pages:BV1", state.selectedGroupKey)
    state.update("BV1", info, 101L)
    assertEquals("pages:BV1", state.selectedGroupKey)
  }

  @Test
  fun `controller back returns to collection and repeated entry requests focus again`() {
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", selectionInfo(), 102L)
    state.open()
    state.showEpisodePages("BV1")
    val firstRequest = state.pageNavigationId
    assertTrue(state.returnToCollection())
    assertTrue(state.expanded)
    assertEquals("collection:9:92", state.selectedGroupKey)
    assertFalse(state.returnToCollection())
    state.showEpisodePages("BV1")
    assertTrue(state.pageNavigationId > firstRequest)
    state.showEpisodePages("BV1")
    assertEquals(firstRequest + 2, state.pageNavigationId)
    state.update("BV1", selectionInfo(), 999L)
    assertTrue(state.returnToCollection())
    assertEquals("collection:9:91", state.selectedGroupKey)
  }

  @Test
  fun `controller menu keeps page and collection identities including chunked pages`() {
    val info = selectionInfo().copy(pages = (1..72).map { page(it, it.toLong()) })
    val groups = controllerVideoSelectionGroups(info)
    val pages = groups.first { it.key == "pages:BV1" }
    assertEquals(2, pages.children.size)
    assertEquals("page:72", pages.children.last().items.last().key)
    assertEquals(
      "collection:BV1:102",
      groups.first { it.key == "collection:9:92" }.items.single().key,
    )
  }

  @Test
  fun `single page collection video still has a page destination`() {
    val info = selectionInfo()
    val groups = videoSelectionGroups("BV1", listOf(page(1, 101L)), info.collection)
    assertEquals(listOf(page(1, 101L)), groups.first { it.key == "pages:BV1" }.pages)
    val currentCollection = checkNotNull(info.collection)
    val collection =
      currentCollection.copy(
        sections = listOf(VideoCollectionSection(90L, "正片", currentCollection.episodes))
      )
    assertEquals("合集", videoSelectionGroups("BV1", info.pages, collection).last().title)
  }

  @Test
  fun `closing or unrelated navigation cancels a pending page destination`() {
    val info = selectionInfo()
    val state = VideoSelectionPanelState("BV1")
    state.update("BV1", info, 102L)
    state.open()
    state.showEpisodePages("BV2", "BV2:201")
    state.close()
    state.update("BV2:201", info.copy(bvid = "BV2", pages = listOf(page(1, 201L))), 201L)
    assertFalse(state.expanded)
    state.open()
    assertEquals("collection:9:93", state.selectedGroupKey)
    state.showEpisodePages("BV1", "BV1:101")
    state.update("unrelated", info, 101L)
    assertFalse(state.visible)
    assertEquals("collection:9:91", state.selectedGroupKey)
  }

  @Test
  fun `page counts use current info and limit background requests`() = runTest {
    var inFlight = 0
    var maximum = 0
    val requested = mutableListOf<String>()
    val counts = CollectionPageCounts { bvid ->
      requested += bvid
      inFlight++
      maximum = maxOf(maximum, inFlight)
      delay(10)
      inFlight--
      3
    }
    counts.update(selectionInfo())
    counts.load("BV1")
    (2..7).map { async { counts.load("BV$it") } }.awaitAll()
    counts.load("BV2")
    assertEquals(2, counts["BV1"])
    assertEquals(3, counts["BV2"])
    assertEquals(2, maximum)
    assertEquals(6, requested.size)
    assertFalse(requested.contains("BV1"))
  }

  @Test
  fun `missing page count never invents a single page and can be filled by current info`() =
    runTest {
      val counts = CollectionPageCounts { null }
      counts.load("BV1")
      assertEquals(0, counts["BV1"])
      counts.update(selectionInfo())
      assertEquals(2, counts["BV1"])
    }

  @Test
  fun `playback recommendation info never exceeds cover height`() {
    assertEquals(67.5f, recommendationInfoHeight(120.dp).value, .01f)
    assertEquals(89f, recommendationInfoHeight(300.dp).value, .01f)
  }

  private fun page(number: Int, cid: Long) = VideoPage(number, cid, "P$number", 60L)

  private fun selectionInfo(): VideoInfo {
    val episodes = listOf(episode("BV1", 101L), episode("BV1", 102L), episode("BV2", 201L))
    return VideoInfo(
      bvid = "BV1",
      aid = 1,
      cid = 102,
      title = "标题",
      coverUrl = "",
      uploaderName = "UP",
      uploaderFace = "",
      uploaderMid = 1,
      durationSeconds = 60,
      playCount = 1,
      danmakuCount = 0,
      replyCount = 0,
      likeCount = 0,
      coinCount = 0,
      favoriteCount = 0,
      shareCount = 0,
      publishedAt = 0,
      desc = "",
      pages = listOf(page(1, 101L), page(2, 102L)),
      collection =
        VideoCollection(
          id = 9,
          title = "合集",
          episodes = episodes,
          sections =
            episodes.mapIndexed { index, episode ->
              VideoCollectionSection(91L + index, "第${index + 1}章", listOf(episode))
            },
        ),
    )
  }

  private fun episode(bvid: String, cid: Long) =
    VideoCollectionEpisode(
      bvid = bvid,
      cid = cid,
      title = bvid,
      coverUrl = "",
      durationSeconds = 60L,
      uploaderName = "UP",
      uploaderFace = "",
      uploaderMid = 1L,
      playCount = 1L,
      danmakuCount = 1L,
      publishedAt = 1L,
    )
}
