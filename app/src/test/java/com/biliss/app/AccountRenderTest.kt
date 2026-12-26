package com.biliss.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.biliss.core.navigation.Route
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 私信、回复和登录。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class AccountRenderTest : RenderTest() {
  private fun chat(tag: String, dark: Boolean) = shoot("chat-$tag", dark, {
    compose.onAllNodesWithText("官方小助手").onFirst().performClick()
    repeat(6) { step(48); save("chat-$tag-open$it") }
    settle()
    compose.onNodeWithText("从窗户，拆了三扇").assertExists("聊天内容没有出来")
  }) { Root(Route.Messages) }

  @Test @Config(qualifiers = Tablet) fun chatTablet() {
    chat("tablet", false)
    assertTrue("平板点人只换右栏，不开新页", pages.frames.size == 1)
  }

  @Test @Config(qualifiers = Phone) fun chatPhone() {
    chat("phone", false)
    assertTrue("手机点人要打开整页聊天", pages.frames.size == 2)
  }

  private fun replies(tag: String) = shoot("replies-$tag", false, {
    compose.onAllNodesWithText("回复和@").onFirst().performClick()
    settle()
    compose.onAllNodes(hasText("我也觉得，那一段看了三遍")).onFirst().assertExists("回复没有出来")
  }) { Root(Route.Messages) }

  @Test @Config(qualifiers = Tablet) fun repliesTablet() = replies("tablet")
  @Test @Config(qualifiers = Phone) fun repliesPhone() = replies("phone")

  private fun login(tag: String, dark: Boolean) = shoot("login-$tag-sms", dark, {
    save("login-$tag-scan")
    compose.onAllNodesWithText("短信登录").onLast().performClick()
    settle()
    compose.onNodeWithText("手机号").assertExists("短信登录没有出来")
  }) { Root(Route.Login) }

  @Test @Config(qualifiers = Tablet) fun loginTablet() = login("tablet", false)
  @Test @Config(qualifiers = Phone) fun loginPhone() = login("phone", true)

  @Test @Config(qualifiers = Tablet) fun spaceSearch() = shoot("space-search", false, {
    compose.onNodeWithContentDescription("搜投稿").performClick()
    repeat(6) { step(48); save("space-search$it") }
  }) { Root(space) }

  @Test @Config(qualifiers = Phone) fun spaceSearchPhone() = shoot("spacephone-search", false, {
    compose.onNodeWithContentDescription("搜投稿").performClick()
    repeat(6) { step(48); save("spacephone-search$it") }
  }) { Root(space) }

  /** “我的”里的小卡片长成历史、齿轮打开设置，逐帧看；回来以后和点开前一模一样。 */
  private fun entries(tag: String, dark: Boolean) = shoot("mine-$tag-end", dark, {
    signIn()
    compose.onNodeWithContentDescription("我的").performClick()
    val before = calm()
    save("mine-$tag")
    for ((name, open) in listOf<Pair<String, () -> Unit>>("history" to { compose.onAllNodesWithText("历史").onFirst().performClick() }, "settings" to { compose.onAllNodesWithContentDescription("设置").onLast().performClick() })) {
      open()
      repeat(8) { step(48); save("mine-$tag-$name-open$it") }
      var landed = glance()
      while (pages.frames.last().motion.phase == com.biliss.core.motion.MotionPhase.MOVING) { landed = glance(); step(16) }
      settle()
      save("mine-$tag-$name-shown")
      // 停稳前最后一帧和停稳以后，页名、标签都不许再挪；手机上历史里的内容这时才出来，只比最上面那一段。
      if (name == "settings") landed.differs(glance()).let { assertTrue("停稳时跳了一下 ${it * 100}%", it < .004f) }
      assertTrue("没有打开", pages.frames.size == 1)
      compose.activityRule.scenario.onActivity { pages.back() }
      repeat(8) { step(48); save("mine-$tag-$name-close$it") }
      val off = before.differs(calm())
      save("mine-$tag-$name-back")
      assertTrue("$name 回来以后和原来不一样 ${off * 100}%", off < .004f)
    }
  }) { Root() }

  @Test @Config(qualifiers = Tablet) fun entriesTablet() = entries("tablet", false)
  @Test @Config(qualifiers = Phone) fun entriesPhone() = entries("phone", true)
}
