package com.biliss.core.design

import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ControllerModeTest {
  private val got = mutableListOf<PadPress>()
  private var forwarded = 0
  private var backs = 0

  @Before fun clear() = ControllerMode.reset()
  @After fun after() = ControllerMode.reset()

  private fun press(code: Int, down: Boolean = true, repeat: Int = 0, pad: Boolean = true, typing: Boolean = false) =
    ControllerMode.dispatch(code, down, repeat, pad, typing, { forwarded++; false }, { backs++ })

  private fun listen(answer: (PadPress) -> Boolean = { true }) = ControllerMode.Handler { got += it; answer(it) }.also(ControllerMode::add)

  @Test fun askingKeyNeverReachesTheDialog() {
    press(KeyEvent.KEYCODE_BUTTON_A)
    assertEquals(PadQuestion.ENTER, ControllerMode.question)
    listen()
    press(KeyEvent.KEYCODE_BUTTON_A, repeat = 1)
    press(KeyEvent.KEYCODE_BUTTON_A, down = false)
    assertTrue(got.isEmpty())
    press(KeyEvent.KEYCODE_BUTTON_A)
    assertEquals(PadPress(PadKey.OK, true), got.single())
  }

  @Test fun decliningKeepsThePadQuietUntilReconnected() {
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(KeyEvent.KEYCODE_DPAD_UP, down = false)
    ControllerMode.dismiss()
    assertTrue(press(KeyEvent.KEYCODE_DPAD_UP))
    assertNull(ControllerMode.question)
    assertEquals(0, forwarded)
    ControllerMode.devicesChanged(added = true)
    press(KeyEvent.KEYCODE_DPAD_UP)
    assertEquals(PadQuestion.ENTER, ControllerMode.question)
  }

  @Test fun keyboardAndSystemBackStayWithTouchPages() {
    press(KeyEvent.KEYCODE_BACK)
    press(KeyEvent.KEYCODE_ENTER)
    press(KeyEvent.KEYCODE_DPAD_LEFT, pad = false)
    assertNull(ControllerMode.question)
    assertEquals(3, forwarded)
  }

  @Test fun releaseGoesOnlyToWhoTookThePress() {
    ControllerMode.enter()
    val first = listen()
    press(KeyEvent.KEYCODE_BUTTON_A)
    ControllerMode.remove(first)
    listen()
    press(KeyEvent.KEYCODE_BUTTON_A, repeat = 1)
    press(KeyEvent.KEYCODE_BUTTON_A, down = false)
    assertEquals(1, got.size)
  }

  @Test fun topLayerGoesFirstAndUnhandledBackFallsThrough() {
    ControllerMode.enter()
    val lower = mutableListOf<PadPress>()
    ControllerMode.add(ControllerMode.Handler { lower += it; false })
    listen { it.key == PadKey.OK }
    press(KeyEvent.KEYCODE_BUTTON_A)
    assertTrue(lower.isEmpty())
    press(KeyEvent.KEYCODE_BUTTON_B)
    assertEquals(PadKey.BACK, lower.single().key)
    assertEquals(0, backs)
    press(KeyEvent.KEYCODE_BUTTON_B, down = false)
    assertEquals(1, backs)
  }

  @Test fun leavingDoesNotAskAgainRightAway() {
    ControllerMode.enter()
    ControllerMode.leave()
    press(KeyEvent.KEYCODE_BUTTON_A)
    assertNull(ControllerMode.question)
    assertFalse(ControllerMode.active)
  }
}
