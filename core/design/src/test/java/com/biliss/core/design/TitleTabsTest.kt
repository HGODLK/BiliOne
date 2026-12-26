package com.biliss.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class TitleTabsTest {
  @get:Rule val compose = createComposeRule()
  private val chosen = mutableListOf<Int>()

  private fun show(labels: List<String>) = compose.setContent {
    // 页面一直不跟来，看大字自己动没动。
    Box(Modifier.fillMaxSize()) { TitleTabs(labels, { 0f }, { chosen += it }, Modifier.height(64.dp), edge = 20.dp) }
  }

  @Test fun 整条高度和字之间的空隙都点得到() {
    show(listOf("推荐", "动态", "热门"))
    val word = compose.onNodeWithText("动态").getBoundsInRoot()
    compose.onRoot().performTouchInput { click(Offset(word.left.value + 4f, 3f)) }
    compose.onRoot().performTouchInput { click(Offset(word.left.value - 3f, 61f)) }
    compose.waitForIdle()
    assertEquals(listOf(1, 1), chosen)
  }

  @Test fun 点下去大字立刻换不等页面() {
    show(listOf("推荐", "动态", "热门"))
    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("热门").performTouchInput { click() }
    compose.mainClock.advanceTimeBy(250)
    compose.onNodeWithText("热门").assertIsSelected()
  }

  @Test fun 放得下就滑不动() {
    show(listOf("推荐", "动态", "热门"))
    val before = compose.onNodeWithText("推荐").getBoundsInRoot()
    compose.onRoot().performTouchInput { swipeLeft(startX = 300f, endX = 20f, durationMillis = 80) }
    compose.waitForIdle()
    assertEquals(before, compose.onNodeWithText("推荐").getBoundsInRoot())
  }
}
