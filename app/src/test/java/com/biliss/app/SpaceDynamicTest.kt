package com.biliss.app

import com.biliss.core.design.CardPart
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.biliss.core.motion.MotionPhase
import com.biliss.core.navigation.Route
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 个人主页的“动态”里点开一条，要和首页动态一样从卡片长开、返回时收回卡片。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class SpaceDynamicTest : RenderTest() {
  private fun expands(name: String) = shoot("space-dynamic-$name", false, {
    compose.onAllNodes(hasText("动态")).onLast().performClick()
    settle()
    save("space-dynamic-$name-tab")
    compose.onAllNodes(hasText("第1条", substring = true)).onLast().performTouchInput { click() }
    var seen = false
    repeat(30) {
      step(16)
      val frame = pages.frames.last()
      if (frame.route is Route.Dynamic && frame.motion.phase == MotionPhase.MOVING) {
        seen = true
        assertTrue("$name 展开时没有带上卡片", frame.surface != null && frame.hasCardGradient())
        assertTrue("$name 缺少动态正文", frame.shares(CardPart.BODY))
        assertTrue("$name 缺少作者", frame.shares(CardPart.NAME) && frame.shares(CardPart.FACE))
      }
    }
    assertTrue("$name 没有展开", seen)
    settle()
    compose.activityRule.scenario.onActivity { pages.back() }
    repeat(6) { step(16) }
    val closing = checkNotNull(pages.top)
    assertTrue("$name 返回时没有收回卡片", closing.surface != null && closing.shares(CardPart.BODY))
    settle()
    assertTrue(pages.top?.route is Route.Space)
  }) { Root(Route.Space(22, "灯塔里的阿北", "https://i0.hdslb.com/bfs/face/f0.jpg")) }

  @Test @Config(qualifiers = Phone) fun phone() = expands("phone")
  @Test @Config(qualifiers = Tablet) fun tablet() = expands("tablet")
}
