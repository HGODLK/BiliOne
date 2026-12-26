package com.biliss.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.biliss.core.settings.AppSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OverlayTest {
  @get:Rule val compose = createComposeRule()
  private val area = Rect(12f, 12f, 1268f, 788f)

  @Test fun menuNeverCoversItsButton() {
    val size = Size(300f, 260f)
    for (x in listOf(20f, 600f, 1200f)) for (y in listOf(20f, 300f, 500f, 730f)) {
      val button = Rect(Offset(x, y), Size(48f, 48f))
      val region = menuRegion(area, button, 8f)
      val panel = Rect(menuOffset(area, region, button, size), size)
      assertFalse("$button $panel", panel.overlaps(button))
      assertTrue("$panel", panel.left >= area.left && panel.right <= area.right && panel.top >= area.top && panel.bottom <= area.bottom)
    }
  }

  @Test fun menuOpensTowardTheWiderSide() {
    val size = Size(300f, 200f)
    val left = Rect(Offset(40f, 40f), Size(48f, 48f))
    val right = Rect(Offset(1200f, 40f), Size(48f, 48f))
    assertEquals(left.left, menuOffset(area, menuRegion(area, left, 8f), left, size).x, 0f)
    assertEquals(right.right, menuOffset(area, menuRegion(area, right, 8f), right, size).x + size.width, 0f)
  }

  @Test fun menuGrowsTowardsItsButton() {
    val panel = Rect(848f, 96f, 1148f, 396f)
    val pivot = panelPivot(Rect(Offset(1100f, 40f), Size(48f, 48f)), panel)
    assertEquals(0f, pivot.pivotFractionY, 0f)
    assertTrue(pivot.pivotFractionX > .85f)
    assertEquals(androidx.compose.ui.graphics.TransformOrigin.Center, panelPivot(null, panel))
  }

  @Test fun menuAnimatesInInsteadOfPoppingUp() {
    lateinit var overlay: OverlayState
    compose.setContent { BilissTheme(AppSettings()) { OverlayHost { overlay = LocalOverlay.current } } }
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { overlay.menu(null, Rect(20f, 20f, 68f, 68f), listOf(MenuOption("第一项") {})) }
    val widths = List(60) {
      compose.mainClock.advanceTimeByFrame()
      compose.onAllNodesWithText("第一项").fetchSemanticsNodes(false).firstOrNull()?.boundsInRoot?.width
    }.filterNotNull()
    // 从八成多长到原样，中间没有一步跳到底。
    assertTrue("$widths", widths.first() < widths.last() * .9f && widths.zipWithNext().all { (a, b) -> b >= a - .5f && b - a < widths.last() * .08f })
    compose.onNodeWithText("第一项").assertIsDisplayed()
  }

  @Test fun nextLevelStaysOnTheSameGlass() {
    lateinit var overlay: OverlayState
    compose.setContent { BilissTheme(AppSettings()) { OverlayHost { overlay = LocalOverlay.current } } }
    compose.runOnIdle { overlay.menu(null, Rect(20f, 20f, 68f, 68f), listOf(MenuOption("删除") {})) }
    val first = compose.onNodeWithText("删除").getUnclippedBoundsInRoot()
    compose.runOnIdle { overlay.dismiss(); overlay.confirm("真的删除？", "不能恢复", "确定") {} }
    val title = compose.onNodeWithText("真的删除？").getUnclippedBoundsInRoot()
    assertTrue("$first $title", kotlin.math.abs((title.top - first.top).value) < 24f)
  }

  @Test fun firstPageStartsAtTheTop() {
    val gate = CompletableDeferred<Unit>()
    val loader = PagedLoader<Int, Int>(CoroutineScope(Dispatchers.Unconfined), 0, { it }) { gate.await(); PageSlice(List(60) { it }, null) }
    val grid = LazyGridState()
    val shown = mutableStateOf(true)
    compose.setContent { BilissTheme(AppSettings()) { if (shown.value) PagedGrid(loader, PaddingValues(), { it }, grid = grid, refreshable = false) { Box(Modifier.height(120.dp)) { Text("第 $it 个") } } else Box(Modifier.fillMaxSize()) } }
    compose.waitForIdle()
    gate.complete(Unit)
    compose.waitUntil(5_000) { grid.layoutInfo.totalItemsCount > 1 }
    compose.waitForIdle()
    assertEquals(0, grid.firstVisibleItemIndex)
    // 离开再回来仍在原处，不会又被拉回顶上。
    compose.runOnIdle { grid.requestScrollToItem(20) }
    compose.runOnIdle { shown.value = false }
    compose.runOnIdle { shown.value = true }
    compose.waitForIdle()
    assertTrue(grid.firstVisibleItemIndex > 10)
  }
}
