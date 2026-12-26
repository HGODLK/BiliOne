package com.biliss.feature.controller

import com.biliss.core.design.PadKey
import com.biliss.core.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PadRulesTest {
  private fun act(key: PadKey, shown: Boolean = false, board: Boolean = false, bar: Boolean = false, live: Boolean = false, failed: Boolean = false) = stageAct(key, shown, board, bar, live, failed)

  @Test fun barePicture() {
    assertEquals(StageAct.SEEK_BACK, act(PadKey.LEFT))
    assertEquals(StageAct.SEEK_AHEAD, act(PadKey.RIGHT))
    assertEquals(StageAct.HOLD, act(PadKey.OK))
    assertEquals(StageAct.SHOW, act(PadKey.DOWN))
    assertEquals(StageAct.SHOW_MENU, act(PadKey.MENU))
    assertEquals(StageAct.CLOSE, act(PadKey.BACK))
  }

  @Test fun liveHasNoProgressAndNoMenu() {
    assertEquals(StageAct.NONE, act(PadKey.LEFT, live = true))
    assertEquals(StageAct.SHOW, act(PadKey.OK, live = true))
    assertEquals(StageAct.SHOW, act(PadKey.MENU, live = true))
    assertEquals(StageAct.HIDE, act(PadKey.UP, shown = true, live = true))
  }

  @Test fun panelWalksBetweenBarAndButtons() {
    assertEquals(StageAct.TO_BUTTONS, act(PadKey.DOWN, shown = true, bar = true))
    assertEquals(StageAct.TOGGLE, act(PadKey.OK, shown = true, bar = true))
    assertEquals(StageAct.TO_BAR, act(PadKey.UP, shown = true))
    assertEquals(StageAct.PICK, act(PadKey.OK, shown = true, board = true))
    assertEquals(StageAct.BACK, act(PadKey.BACK, shown = true, board = true))
  }

  @Test fun failureRetriesWithOk() {
    assertEquals(StageAct.RETRY, act(PadKey.OK, failed = true))
    assertEquals(StageAct.CLOSE, act(PadKey.BACK, failed = true))
  }

  @Test fun deckGoesBackOneLevelAtATime() {
    val deck = PadDeck()
    assertFalse(deck.back())
    deck.main(true)
    deck.open(PadBoard("q", "") { emptyList() })
    assertTrue(deck.back())
    assertTrue(deck.shown && deck.board == null)
    assertTrue(deck.back())
    assertFalse(deck.shown)
    // 菜单键直接打开的，返回就回到画面。
    deck.open(PadBoard("menu", "") { emptyList() })
    deck.back()
    assertFalse(deck.shown)
  }

  @Test fun keyboardEdges() {
    assertNull(KeySpot(0, 0).moved(PadKey.LEFT))
    assertNull(KeySpot(2, 5).moved(PadKey.RIGHT))
    assertEquals(KeySpot(6, 4), KeySpot(5, 5).moved(PadKey.DOWN))
    assertEquals(2, KeySpot(6, 4).action)
    assertNull(KeySpot(6, 4).moved(PadKey.RIGHT))
    assertEquals(KeySpot(6, 2), KeySpot(6, 0).moved(PadKey.RIGHT))
    assertEquals(36, KeyRows.sumOf { it.size })
  }

  @Test fun shelfKeepsTheChosenOneInTheMiddle() {
    assertEquals(0f, shelfScroll(0, 20, 100f, 10f, 500f), .01f)
    assertEquals(20 * 100f - 10f - 500f, shelfScroll(19, 20, 100f, 10f, 500f), .01f)
    val middle = shelfScroll(10, 20, 100f, 10f, 500f)
    assertEquals(250f, 10 * 100f + 45f - middle, .01f)
    assertEquals(0f, shelfScroll(2, 3, 100f, 10f, 500f), .01f)
  }

  @Test fun cursorRemembersEveryRowAndStopsAtEdges() {
    fun row(id: String, count: Int) = PadShelf(id, id, List(count) { PadItem("$id$it", "$it") {} })
    val cursor = ShelfCursor()
    cursor.shelves = listOf(row("a", 5), row("b", 2))
    assertFalse(cursor.move(PadKey.LEFT))
    repeat(4) { assertTrue(cursor.move(PadKey.RIGHT)) }
    assertFalse(cursor.move(PadKey.RIGHT))
    assertTrue(cursor.move(PadKey.DOWN))
    assertEquals("b0", cursor.item?.id)
    assertFalse(cursor.move(PadKey.DOWN))
    cursor.move(PadKey.UP)
    assertEquals("a4", cursor.item?.id)
    // 上面多出一排，眼前这格不变。
    cursor.shelves = listOf(row("new", 3)) + cursor.shelves
    assertEquals("a4", cursor.item?.id)
  }

  @Test fun justWatchedGoesFirst() {
    fun recent(id: Long) = PadRecent("l:$id", "$id", "", "", Route.Live(id))
    assertEquals(listOf("l:3", "l:1", "l:2"), mergeRecent(listOf(recent(3)), listOf(recent(1), recent(2), recent(3))).map { it.id })
  }

  @Test fun stepsWrapAround() {
    val steps = listOf(.25f, .5f, 1f)
    assertEquals(.5f, nextStep(.3f, steps))
    assertEquals(.25f, nextStep(1f, steps))
  }
}
