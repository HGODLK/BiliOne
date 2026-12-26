package com.biliss.core.player

import androidx.media3.common.Player
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class CdnWatchdogTest {
  private var state = Player.STATE_BUFFERING
  private var playing = true
  private var position = 0L
  private val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
    when (method.name) {
      "getPlaybackState" -> state
      "getPlayWhenReady" -> playing
      "getCurrentPosition" -> position
      "getPlayerError" -> null
      "getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
      "getDuration" -> 120000L
      else -> error(method.name)
    }
  } as Player

  @Test fun 拖动后持续缓冲和换线后仍然缓冲都能超时() = runTest {
    var switches = 0
    val guard = CdnWatchdog(this, { player }) { switches++ }
    guard.onUserSeek()
    guard.onStateChanged(state, true)
    advanceTimeBy(2999)
    assertEquals(0, switches)
    advanceTimeBy(2)
    assertEquals(1, switches)
    guard.onPrepared()
    advanceTimeBy(3001)
    assertEquals(2, switches)
  }

  @Test fun 暂停不换线恢复时即使状态未变也重新计时() = runTest {
    var switches = 0
    val guard = CdnWatchdog(this, { player }) { switches++ }
    guard.onPrepared()
    playing = false
    guard.rearm()
    advanceTimeBy(8000)
    assertEquals(0, switches)
    playing = true
    guard.rearm()
    advanceTimeBy(3001)
    assertEquals(1, switches)
  }

  @Test fun 就绪但进度停滞才换线() = runTest {
    state = Player.STATE_READY
    var switches = 0
    val guard = CdnWatchdog(this, { player }) { switches++ }
    guard.onStateChanged(state, true)
    advanceTimeBy(5000)
    position = 5000L
    advanceTimeBy(1001)
    assertEquals(0, switches)
    advanceTimeBy(6000)
    assertEquals(1, switches)
  }
}
