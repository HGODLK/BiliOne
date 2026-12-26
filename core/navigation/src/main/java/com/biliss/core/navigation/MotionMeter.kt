package com.biliss.core.navigation

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import com.biliss.core.motion.MotionPhase
import kotlinx.coroutines.flow.collectLatest

/** 只在测试包里：每次转场记一行，最慢的一帧花了多久、当时走到哪。不记标题和地址。 */
@Composable
internal fun MotionMeter(frame: PageFrame<Route>) {
  if (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
  LaunchedEffect(frame) {
    snapshotFlow { frame.motion.phase == MotionPhase.MOVING }.collectLatest { moving ->
      if (!moving) return@collectLatest
      val reading = SlowestFrame()
      val way = if (frame.motion.wantsOpen) "展开" else "返回"
      try {
        while (true) withFrameNanos { reading.add(it, frame.motion.value) }
      } finally {
        if (reading.count > 1) Log.d("BilissMotion", "${frame.route::class.simpleName} $way ${reading.count} 帧，最慢 ${reading.millis}ms（第 ${reading.at} 帧，进度 ${(reading.progress * 100).toInt()}%）")
      }
    }
  }
}

internal class SlowestFrame {
  var count = 0
    private set
  var millis = 0L
    private set
  var at = 0
    private set
  var progress = 0f
    private set
  private var last = 0L

  fun add(now: Long, value: Float) {
    if (count++ > 0 && (now - last) / 1_000_000 > millis) {
      millis = (now - last) / 1_000_000
      at = count
      progress = value
    }
    last = now
  }
}
