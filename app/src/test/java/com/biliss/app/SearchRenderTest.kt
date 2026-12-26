package com.biliss.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 搜索按钮长成菜单、再长满整屏，然后原路退回去。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class SearchRenderTest : RenderTest() {
  private fun walk(tag: String, tap: () -> Unit) = shoot("$tag-home", false, {
    tap()
    repeat(6) { step(48); save("$tag-menu$it") }
    settle()
    val search = checkNotNull(pages.top)
    val origin = checkNotNull(search.origin).bounds
    val menu = checkNotNull(search.searchBounds).invoke()
    assertTrue(menu.left < origin.left && kotlin.math.abs(menu.right - origin.right) < 1f)
    save("$tag-menu")
    compose.onNode(hasSetTextAction()).performTextInput("灯塔")
    compose.onNode(hasSetTextAction()).performImeAction()
    repeat(6) { step(48); save("$tag-full$it") }
    settle()
    save("$tag-full")
    compose.onNodeWithContentDescription("返回").performClick()
    repeat(6) { step(48); save("$tag-shrink$it") }
    settle()
    save("$tag-shrink")
    assertTrue("结果退回菜单时不该整个关掉", pages.frames.size == 1)
    compose.activityRule.scenario.onActivity { pages.back() }
    repeat(6) { step(48); save("$tag-close$it") }
    settle()
    assertTrue("没有收回按钮", pages.frames.isEmpty())
  }) { Root() }

  @Test @Config(qualifiers = Tablet) fun 结果滚动后搜索输入框随列表移出() = shoot("search-scroll", false, {
    compose.onNodeWithContentDescription("搜索").performClick()
    settle()
    val input = compose.onNode(hasSetTextAction())
    input.performTextInput("灯塔")
    input.performImeAction()
    settle()
    assertTrue(input.fetchSemanticsNode().boundsInRoot.bottom > 0f)
    compose.onRoot().performTouchInput {
      swipe(Offset(width * .45f, height * .8f), Offset(width * .45f, height * .2f), 420)
    }
    settle()
    assertTrue(input.fetchSemanticsNode().boundsInRoot.bottom <= 0f)
  }) { Root() }

  @Test @Config(qualifiers = Tablet) fun tablet() = walk("searchwide") { compose.onNodeWithContentDescription("搜索").performClick() }
  @Test @Config(qualifiers = Phone) fun phone() = walk("searchphone") { compose.onNodeWithContentDescription("搜索").performClick() }
}
