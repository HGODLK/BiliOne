package com.biliss.core.playerui

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.PageMotion
import com.biliss.core.motion.StageEnterAnimation
import com.biliss.core.motion.StageGestureSettlement
import com.biliss.core.motion.StageReturnAnimation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** HDR、杜比的画面自己不会转：先截一帧，由截图替它转，和普通视频走同一条路。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FullscreenControlTest {
  @get:Rule val compose = createComposeRule()
  private lateinit var control: FullscreenControl
  private lateinit var scope: CoroutineScope
  private var host by mutableStateOf(Size(400f, 800f))
  private var grabs = 0
  private var turns = 0

  private fun start(grab: suspend () -> Bitmap?) {
    compose.setContent {
      scope = rememberCoroutineScope()
      control = remember {
        FullscreenControl(scope, PageMotion(scope, false, 480, 360, StageReturnAnimation, StageEnterAnimation, StageGestureSettlement, immediateGestureHandoff = true).apply { waitForTarget = false }) { host }
      }
      control.motion.phase
    }
    compose.waitForIdle()
    control.grab = { grabs++; grab() }
    control.orient = { turns++ }
  }

  private fun picture() = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)

  @Test fun 控件退完才取帧且横屏接管后才允许唤起() {
    start { picture() }
    val faded = CompletableDeferred<Unit>()
    control.hideControls = { faded.await() }
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    control.unlockControls()
    assertTrue(control.controlsBlocked)
    assertEquals(0, grabs)
    compose.runOnIdle { faded.complete(Unit) }
    compose.waitForIdle()
    assertEquals(1, grabs)
    assertFalse(control.controlsCanMove)
    compose.runOnIdle { scope.launch { control.flip() } }
    compose.waitForIdle()
    host = Size(800f, 400f)
    compose.waitForIdle()
    control.unlockControls()
    assertTrue(control.controlsBlocked)
    control.shot = null
    control.unlockControls()
    assertTrue(control.controlsCanMove)
  }

  @Test fun 竖版视频直接放大不截图不旋转() {
    start { picture() }
    control.aspect = .6f
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    assertEquals(0, grabs)
    assertEquals(0, control.turn)
    assertTrue(control.steady)
    compose.runOnIdle { control.request(false) }
    compose.waitForIdle()
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
    assertEquals(0, turns)
  }

  @Test fun 等待取帧期间取消不再进入全屏() {
    start { awaitCancellation() }
    compose.runOnIdle {
      control.request(true)
      control.request(false)
    }
    compose.mainClock.advanceTimeBy(400)
    compose.waitForIdle()
    assertFalse(control.preparing)
    assertFalse(control.motion.wantsOpen)
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
    assertEquals(0, turns)
  }

  @Test fun 连点同一方向只抓一帧() {
    start { picture() }
    compose.runOnIdle { repeat(4) { control.request(true) } }
    compose.waitForIdle()
    assertEquals(1, grabs)
    assertNotNull(control.shot)
    assertFalse(control.steady)
  }

  @Test fun 普通视频落稳后交给真横屏并等竖屏回来再收回() {
    start { picture() }
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    assertEquals(MotionPhase.SHOWN, control.motion.phase)
    compose.runOnIdle { scope.launch { control.flip() } }
    compose.waitForIdle()
    assertEquals(1, turns)
    host = Size(800f, 400f)
    compose.waitForIdle()
    assertEquals(0, control.turn)
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { control.request(false) }
    repeat(8) { compose.mainClock.advanceTimeByFrame() }
    assertTrue(control.returning)
    assertEquals(1f, control.motion.value, .001f)
    host = Size(400f, 800f)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
    assertEquals(2, turns)
    assertEquals(2, grabs)
  }

  @Test fun 小窗里打字不转屏() {
    start { picture() }
    compose.runOnIdle { scope.launch { control.level() } }
    compose.waitForIdle()
    assertEquals(0, turns)
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    compose.runOnIdle { scope.launch { control.level() } }
    compose.waitForIdle()
    assertEquals("全屏里打字才切成真横屏", 1, turns)
  }

  @Test fun 全屏里换一边拿画面自己转过去() {
    start { picture() }
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    val before = control.turn
    compose.runOnIdle { control.face(-before) }
    compose.waitForIdle()
    assertEquals(-before, control.turn)
    assertEquals(-before.toFloat(), control.tilt, .01f)
    assertEquals(0, turns)
  }

  @Test fun 直出的画面先截图再转来回都一样() {
    start { picture() }
    compose.runOnIdle { control.request(true); assertFalse("截图画上去之前不能动", control.motion.wantsOpen) }
    compose.waitForIdle()
    assertEquals(1, grabs)
    assertNotNull(control.shot)
    assertFalse(control.bySystem)
    assertNotEquals("由截图转过去", 0, control.turn)
    // 屏幕真的横过来，真画面接上，截图撤掉。
    compose.runOnIdle { scope.launch { control.flip() }; host = Size(800f, 400f); control.shot = null }
    compose.waitForIdle()
    assertTrue(control.steady)
    compose.runOnIdle { control.request(false) }
    compose.mainClock.autoAdvance = false
    repeat(10) { compose.mainClock.advanceTimeByFrame() }
    assertEquals(2, grabs)
    assertTrue("等屏幕转回竖屏", control.returning)
    host = Size(400f, 800f)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertFalse(control.returning)
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
    assertTrue(turns >= 2)
  }

  @Test fun 截不到就交给系统转() {
    start { awaitCancellation() }
    compose.runOnIdle { control.request(true) }
    compose.mainClock.advanceTimeBy(400)
    compose.waitForIdle()
    assertTrue(control.motion.wantsOpen)
    assertTrue(control.bySystem)
    assertEquals(0, control.turn)
  }

  @Test fun 平板横屏打开竖片并退回原来的横屏() {
    host = Size(2960f, 1848f)
    start { picture() }
    val requests = mutableListOf<Int>()
    control.orient = { requests.add(it) }
    control.aspect = 9f / 16f
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    assertNotEquals(0, control.turn)
    compose.runOnIdle { scope.launch { control.flip() } }
    compose.waitForIdle()
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, requests.single())
    host = Size(1848f, 2960f)
    compose.waitForIdle()
    assertTrue(control.steady)
    control.shot = null
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { control.request(false) }
    repeat(8) { compose.mainClock.advanceTimeByFrame() }
    assertTrue(control.returning)
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, requests.last())
    host = Size(2960f, 1848f)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
    assertEquals(2, grabs)
  }

  @Test fun 平板竖屏横片截不到画面仍等原方向恢复后才缩回() {
    host = Size(1848f, 2960f)
    start { null }
    val requests = mutableListOf<Int>()
    control.orient = { requests.add(it) }
    compose.runOnIdle { control.request(true) }
    compose.waitForIdle()
    assertTrue(control.bySystem)
    host = Size(2960f, 1848f)
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { control.request(false) }
    repeat(8) { compose.mainClock.advanceTimeByFrame() }
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, requests.single())
    assertTrue(control.returning)
    assertEquals(1f, control.motion.value, .001f)
    host = Size(1848f, 2960f)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(MotionPhase.HIDDEN, control.motion.phase)
  }
}
