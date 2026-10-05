package dev.openbili.webdemo.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerSelectionNavigationTest {
  private val collection =
    ControllerPlaybackSelectionGroup(
      "collection:1",
      "合集",
      listOf(
        ControllerPlaybackActionItem("collection:BV1:101", "第一集"),
        ControllerPlaybackActionItem("collection:BV2:201", "第二集"),
      ),
    )
  private val pages =
    ControllerPlaybackSelectionGroup(
      "pages:BV2",
      "分 P",
      listOf(
        ControllerPlaybackActionItem("page:1", "第一 P"),
        ControllerPlaybackActionItem("page:2", "第二 P"),
      ),
    )

  @Test
  fun collectionEntersPagesAndBackRestoresClickedEpisode() {
    val navigation = ControllerSelectionNavigation()
    val groups = listOf(collection, pages)
    navigation.showGroup(groups, collection.key, setOf("collection:BV1:101"))
    navigation.focusedKey = "collection:BV2:201"
    navigation.showGroup(groups, pages.key, setOf("page:2"))
    assertEquals(pages.items, navigation.content(emptyList(), groups).items)
    assertEquals("page:2", navigation.focusedKey)
    assertTrue(navigation.back())
    assertEquals(listOf(collection.key), navigation.path)
    assertEquals("collection:BV2:201", navigation.focusedKey)
    navigation.showGroup(groups, pages.key, setOf("page:2"))
    assertEquals(pages.items, navigation.content(emptyList(), groups).items)
  }

  @Test
  fun updatedGroupUsesFreshItemsInsteadOfRetainedGroupSnapshot() {
    val navigation = ControllerSelectionNavigation()
    navigation.enter(pages)
    val updated = pages.copy(items = listOf(ControllerPlaybackActionItem("page:1", "新标题")))
    assertEquals(updated.items, navigation.content(emptyList(), listOf(updated)).items)
    assertTrue(navigation.content(emptyList(), emptyList()).items.isEmpty())
  }

  @Test
  fun selectedPageInLaterChunkIsFocusedWithoutExtraManualNavigation() {
    val first = pages.copy(key = "pages:BV2:chunk:1")
    val second =
      pages.copy(
        key = "pages:BV2:chunk:2",
        items = listOf(ControllerPlaybackActionItem("page:72", "第 72 P")),
      )
    val chunked = pages.copy(items = emptyList(), children = listOf(first, second))
    val groups = listOf(collection, chunked)
    val navigation = ControllerSelectionNavigation()
    navigation.enter(collection)
    navigation.focusedKey = "collection:BV2:201"
    navigation.showGroup(groups, chunked.key, setOf("page:72"))
    assertEquals(listOf(chunked.key, second.key), navigation.path)
    assertEquals("page:72", navigation.focusedKey)
    assertTrue(navigation.back())
    assertEquals(listOf(collection.key), navigation.path)
  }

  @Test
  fun backTraversesManualGroupsBeforeClosingThePanel() {
    val navigation = ControllerSelectionNavigation()
    val chunk = pages.copy(key = "chunk:1")
    navigation.enter(pages.copy(items = emptyList(), children = listOf(chunk)))
    navigation.enter(chunk)
    assertTrue(navigation.back())
    assertEquals(listOf(pages.key), navigation.path)
    assertEquals("group:chunk:1", navigation.focusedKey)
    assertTrue(navigation.back())
    assertEquals("group:${pages.key}", navigation.focusedKey)
    assertFalse(navigation.back())
  }

  @Test
  fun singlePageStillHasFocusableCurrentItem() {
    val single = pages.copy(items = pages.items.take(1))
    val navigation = ControllerSelectionNavigation()
    navigation.showGroup(listOf(single), single.key, setOf("page:1"))
    assertEquals("page:1", navigation.focusedKey)
    assertTrue(navigation.content(emptyList(), listOf(single)).items.single().enabled)
  }

  @Test
  fun lateCurrentPageUpdateMovesFocusAndKeepsTheCollectionReturnTarget() {
    val navigation = ControllerSelectionNavigation()
    val groups = listOf(collection, pages)
    navigation.enter(collection)
    navigation.focusedKey = "collection:BV2:201"
    navigation.showGroup(groups, pages.key, setOf("page:1"))
    navigation.showGroup(groups, pages.key, setOf("page:2"))
    assertEquals("page:2", navigation.focusedKey)
    assertTrue(navigation.back())
    assertEquals("collection:BV2:201", navigation.focusedKey)
  }

  @Test
  fun holdingDirectionMovesFocusWithinListBounds() {
    assertEquals(5, controllerSelectionMoveIndex(3, 1, 2, 20))
    assertEquals(8, controllerSelectionMoveIndex(3, 1, 8, 20))
    assertEquals(0, controllerSelectionMoveIndex(3, -1, 8, 20))
    assertEquals(19, controllerSelectionMoveIndex(18, 1, 8, 20))
    assertEquals(-1, controllerSelectionMoveIndex(0, 1, 8, 0))
  }
}
