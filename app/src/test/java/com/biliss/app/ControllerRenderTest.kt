package com.biliss.app

import android.view.KeyEvent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.biliss.core.design.ControllerMode
import com.biliss.core.design.PadQuestion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 用按键从头走一遍控制器模式。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ControllerRenderTest : RenderTest() {
  private fun key(code: Int, times: Int = 1, rest: Long = 120) = repeat(times) {
    listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
      compose.activityRule.scenario.onActivity { ControllerMode.dispatch(KeyEvent(action, code), false, { false }, {}) }
      step(30)
    }
    step(rest)
  }

  @After fun touchAgain() = ControllerMode.leave()

  private fun walk(tag: String, dark: Boolean) = shoot("$tag-home", dark, {
    settle()
    save("$tag-start")
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    key(KeyEvent.KEYCODE_DPAD_RIGHT, 3)
    settle()
    save("$tag-moved")
    key(KeyEvent.KEYCODE_BACK)
    settle()
    save("$tag-rail")
    // 系统的返回手势等于按返回键：已经在左栏，再退就问要不要退出，而不是直接关掉应用。
    compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed(); assertFalse(it.isFinishing) }
    settle()
    save("$tag-quit")
    compose.onNodeWithText("再看看").performClick()
    settle()
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    settle()
    save("$tag-bangumi")
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    key(KeyEvent.KEYCODE_DPAD_DOWN, 2)
    settle()
    save("$tag-posters")
    key(KeyEvent.KEYCODE_BACK)
    key(KeyEvent.KEYCODE_DPAD_DOWN, 3)
    settle()
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    settle()
    save("$tag-search")
    key(KeyEvent.KEYCODE_DPAD_DOWN, 6)
    key(KeyEvent.KEYCODE_DPAD_RIGHT, 2)
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    settle()
    save("$tag-found")
    // 打开视频，看面板。
    key(KeyEvent.KEYCODE_DPAD_CENTER, rest = 0)
    repeat(6) { step(48); save("$tag-open$it") }
    settle()
    key(KeyEvent.KEYCODE_MENU)
    settle()
    save("$tag-menu")
    key(KeyEvent.KEYCODE_BACK)
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    settle()
    save("$tag-panel")
    key(KeyEvent.KEYCODE_BACK, 2)
    settle()
    save("$tag-closed")
    assertTrue(ControllerMode.active)
    // 最下面是返回触屏。
    key(KeyEvent.KEYCODE_BACK, 2)
    key(KeyEvent.KEYCODE_DPAD_DOWN, 5)
    settle()
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    assertEquals(PadQuestion.LEAVE, ControllerMode.question)
    settle()
    save("$tag-leave")
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    settle()
    assertFalse("没有回到触屏", ControllerMode.active)
  }) { ControllerMode.enter(); AppRoot() }

  @Test @Config(qualifiers = Tablet) fun tablet() = walk("padwide", true)
  @Test @Config(qualifiers = "w932dp-h430dp-land-420dpi") fun phone() = walk("padphone", false)

  /** 触屏时按手柄：问一句，默认停在转过去，手指也能点。 */
  @Test @Config(qualifiers = Tablet) fun asking() = shoot("padask", false, {
    ControllerMode.allowKeyboard = true
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    settle()
    save("padask-ask")
    compose.onNodeWithText("继续触屏").performClick()
    settle()
    assertFalse(ControllerMode.active)
    assertEquals(null, ControllerMode.question)
    ControllerMode.ask(PadQuestion.ENTER)
    settle()
    key(KeyEvent.KEYCODE_BUTTON_A)
    settle()
    assertTrue("默认应该停在转为控制器模式", ControllerMode.active)
  }) { AppRoot() }
}
