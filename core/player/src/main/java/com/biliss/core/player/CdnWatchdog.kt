package com.biliss.core.player

import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 点播自动换线。连续缓冲 3 秒、10 秒内短卡顿 3 次、准备无响应或就绪后进度停滞 6 秒。
 * 起播和用户拖动后的首次加载不算短卡顿。
 */
internal class CdnWatchdog(
  private val scope: CoroutineScope,
  private val player: () -> Player?,
  private val onSwitch: (reason: String) -> Unit,
) {
  private val detector = CdnShortBufferingDetector()
  private var timer: Job? = null
  private var starting = false

  fun onPrepared() {
    starting = true
    rearm()
  }

  fun onUserSeek() {
    starting = false
    detector.onUserSeek()
    rearm()
  }

  fun onStateChanged(state: Int, playWhenReady: Boolean) {
    when (state) {
      Player.STATE_BUFFERING -> if (!starting &&
        detector.onBuffering(SystemClock.elapsedRealtime(), playWhenReady) == ShortBufferingDecision.SWITCH_CDN) {
        timer?.cancel()
        onSwitch("短时间内多次卡顿")
        return
      }
      Player.STATE_READY -> {
        starting = false
        detector.onReady()
      }
      Player.STATE_ENDED -> return reset()
    }
    rearm()
  }

  // 参考旧 BiliOne PlayerViewModel.kt 1016–1078 行。拖动只豁免短卡顿计数，仍检查持续缓冲。
  // 换源前后可能都是 BUFFERING，暂停再播放也可能没有状态回调，必须按播放器当前状态重新计时。
  fun rearm() {
    timer?.cancel()
    val current = player() ?: return
    val state = current.playbackState
    if (!current.playWhenReady || state == Player.STATE_ENDED || current.playerError != null) return
    timer = scope.launch {
      var position = current.currentPosition
      while (true) {
        delay(if (state == Player.STATE_BUFFERING) SLOW_TIMEOUT_MS else STUCK_TIMEOUT_MS)
        if (player() !== current || !current.playWhenReady || current.playbackState != state || current.playerError != null) return@launch
        if (state == Player.STATE_READY) {
          val next = current.currentPosition
          if (next != position || current.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE ||
            current.duration > 0 && next >= current.duration) {
            position = next
            continue
          }
        }
        onSwitch(when (state) {
          Player.STATE_BUFFERING -> "连续缓冲 $SLOW_TIMEOUT_MS ms"
          Player.STATE_READY -> "播放进度停滞 $STUCK_TIMEOUT_MS ms"
          else -> "准备后 $STUCK_TIMEOUT_MS ms 无响应"
        })
        return@launch
      }
    }
  }

  fun reset() {
    timer?.cancel()
    timer = null
    starting = false
    detector.reset()
  }

  private companion object {
    const val SLOW_TIMEOUT_MS = 3_000L
    const val STUCK_TIMEOUT_MS = 6_000L
  }
}
