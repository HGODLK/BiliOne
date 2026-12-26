package com.biliss.core.design

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SortedRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var shown by mutableStateOf(List(8) { it })

  private fun row(first: Int): LazyListState {
    val list = LazyListState(first)
    compose.setContent {
      val now = shown
      KeepPlace(list, now)
      LazyRow(Modifier.width(300.dp), list) { items(now, key = { it }) { Box(sortable().size(100.dp).testTag("$it")) } }
    }
    compose.waitForIdle()
    return list
  }

  private fun left(item: Int) = compose.onNodeWithTag("$item").getUnclippedBoundsInRoot().left.value

  @Test fun 点过的那张滑到最前面别的依次让开() {
    val list = row(0)
    compose.mainClock.autoAdvance = false
    shown = movedToFront(shown, listOf(2)) { it }
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(100)
    // 路上：既不在原处，也不是一下跳到头。
    assertTrue("第三张在 ${left(2)}", left(2) in 1f..199f)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(0, list.firstVisibleItemIndex)
    assertEquals(listOf(0f, 100f, 200f), listOf(left(2), left(0), left(1)))
  }

  @Test fun 往后翻过以后不会被拉回开头() {
    val list = row(3)
    shown = movedToFront(shown, listOf(3)) { it }
    compose.waitForIdle()
    assertEquals(4, list.firstVisibleItemIndex)
    assertEquals(0f, left(4), .5f)
  }
}
