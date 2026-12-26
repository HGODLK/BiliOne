package com.biliss.core.playerui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.biliss.core.bili.VideoChapter
import com.biliss.core.design.BiliPink
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.pressable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive

/** 播放器时间与按钮所需的状态；只有控件显示时才轮询位置。 */
@Stable
class PlayerClock(private val player: Player) {
  var positionMs by mutableLongStateOf(0L)
    private set
  var durationMs by mutableLongStateOf(0L)
    private set
  var bufferedMs by mutableLongStateOf(0L)
    private set
  var playing by mutableStateOf(false)
    private set
  var buffering by mutableStateOf(false)
    private set
  /** 拖动预览位置；松手后直到播放器跟上前都以它为准，进度条不会回跳。 */
  var scrubMs by mutableStateOf<Long?>(null)

  val shownMs: Long
    get() = scrubMs ?: positionMs

  fun sync() {
    positionMs = player.currentPosition.coerceAtLeast(0L)
    durationMs = player.duration.coerceAtLeast(0L)
    bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
    playing = player.isPlaying
    buffering = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
  }

  /** 位置按间隔轮询；播放状态变化由监听立即反映。 */
  suspend fun run(intervalMs: Long, onEnded: (Boolean) -> Unit) {
    val listener = object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) = sync()
      override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_ENDED) onEnded(true) else if (state == Player.STATE_READY) onEnded(false)
      }
    }
    player.addListener(listener)
    try {
      while (true) {
        sync()
        delay(intervalMs)
      }
    } finally {
      player.removeListener(listener)
    }
  }
}

@Composable
fun PlayerButton(icon: ImageVector, description: String, size: Dp = 44.dp, onClick: () -> Unit) {
  Box(Modifier.pressable(pressedScale = .86f, onClick = onClick).size(size), contentAlignment = Alignment.Center) {
    SwapIcon(icon, description, Modifier.size(size * .6f), MaterialTheme.colorScheme.onSurface)
  }
}

@Composable
internal fun SeekBar(controller: PlayerController, modifier: Modifier, chapters: List<VideoChapter>) {
  val clock = controller.clock
  val active = clock.scrubMs != null
  val ink = MaterialTheme.colorScheme.onSurface
  val gap = MaterialTheme.colorScheme.surface
  val thickness by animateDpAsState(if (active) 8.dp else 3.dp, motionTween(Pace.TOUCH), label = "seekBar")
  Canvas(
    modifier.height(36.dp).semantics { contentDescription = "播放进度" }.pointerInput(clock) {
      awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { (it * clock.durationMs).toLong() }
        fun follow(change: PointerInputChange) = controller.scrubTo(at(change.position.x), down.position.y - change.position.y > SeekCancelLift.toPx())
        follow(down)
        var completed = false
        while (true) {
          val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
          follow(change)
          change.consume()
          if (!change.pressed) {
            completed = true
            break
          }
        }
        controller.endSeek(completed)
      }
    }
  ) {
    val y = size.height / 2
    val stroke = thickness.toPx()
    val total = clock.durationMs.coerceAtLeast(1L).toFloat()
    fun line(fraction: Float, color: Color) {
      if (fraction > 0f) drawLine(color, Offset(0f, y), Offset(size.width * fraction.coerceAtMost(1f), y), stroke, StrokeCap.Round)
    }
    line(1f, ink.copy(alpha = .24f))
    line(clock.bufferedMs / total, ink.copy(alpha = .28f))
    val played = (clock.shownMs / total).coerceIn(0f, 1f)
    line(played, BiliPink)
    // 章节分界：在进度条上留出小缺口。
    chapters.drop(1).forEach { chapter ->
      val x = size.width * (chapter.startMs / total).coerceIn(0f, 1f)
      drawLine(gap.copy(alpha = .8f), Offset(x, y - stroke), Offset(x, y + stroke), 2.dp.toPx())
    }
  }
}

/** 拖动结束后等播放器真正到达目标附近再放开预览位置。 */
@Composable
internal fun ReleaseScrubWhenSettled(clock: PlayerClock, dragging: Boolean) {
  val scrub = clock.scrubMs
  LaunchedEffect(scrub, dragging) {
    if (scrub == null || dragging) return@LaunchedEffect
    repeat(12) {
      delay(100)
      if (!isActive) return@LaunchedEffect
      if (kotlin.math.abs(clock.positionMs - scrub) < 1_500L) {
        clock.scrubMs = null
        return@LaunchedEffect
      }
    }
    clock.scrubMs = null
  }
}
