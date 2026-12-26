package com.biliss.core.playerui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.biliss.core.motion.PixelPrecision
import com.biliss.core.motion.Pull
import com.biliss.core.motion.motionSpring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 手机上竖着的视频：列表到顶以后再往下拉，画面跟着手指变高，最多占到屏幕的 65%；往上滑先收回 16:9 再滚内容。 */
@Stable
class PictureStretch internal constructor(private val scope: CoroutineScope) {
  /** 最多能多出多少像素，0 就是不能拉。 */
  internal var room by mutableFloatStateOf(0f)
  /** 此刻多出来的像素。 */
  internal var grown by mutableFloatStateOf(0f)
    private set
  private var job: Job? = null
  /** 正往大的那头去。 */
  internal var goal by mutableStateOf(false)
    private set
  /** 手指带着，或者正滑向两头之一。 */
  internal var moving by mutableStateOf(false)
    private set
  /** 离要去的那头还差多少，1 为到了。 */
  internal val arrived: Float
    get() = (if (room <= 0f) 0f else grown / room).coerceIn(0f, 1f).let { if (goal) it else 1f - it }
  val canGrow: Boolean
    get() = room > 1f && grown < room - 1f

  /** 返回真正用掉的。 */
  internal fun drag(delta: Float): Float {
    job?.cancel()
    val before = grown
    if (!moving) {
      goal = before < room / 2
      moving = true
    }
    grown = (before + delta).coerceIn(0f, room.coerceAtLeast(0f))
    return grown - before
  }

  internal fun settle(velocity: Float = 0f) {
    val target = stretchTarget(grown, room, velocity)
    job?.cancel()
    goal = target > 0f
    if (grown == target) {
      moving = false
      return
    }
    moving = true
    job = scope.launch {
      animate(grown, target, velocity, motionSpring(Pull.STAGE, PixelPrecision)) { value, _ -> grown = value.coerceIn(0f, maxOf(room, grown)) }
      grown = target
      moving = false
    }
  }

  /** 换了视频、转了屏，能拉的高度变了。 */
  internal fun fit(next: Float) {
    if (next == room) return
    val open = goal && grown > 0f && next > 0f
    job?.cancel()
    room = next
    grown = if (open) next else 0f
    goal = open
    moving = false
  }

  internal val connection = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
      if (available.y < 0f && grown > 0f && source == NestedScrollSource.UserInput) Offset(0f, drag(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
      if (available.y > 0f && canGrow && source == NestedScrollSource.UserInput) Offset(0f, drag(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
      if (!moving) return Velocity.Zero
      val between = grown > 0f && grown < room
      settle(available.y)
      return if (between) available else Velocity.Zero
    }
  }
}

/** 松手去近的一头；甩得快就顺着甩的方向。 */
internal fun stretchTarget(grown: Float, room: Float, velocity: Float): Float = when {
  velocity > FlingPixels -> room
  velocity < -FlingPixels -> 0f
  else -> if (grown > room / 2) room else 0f
}

private const val FlingPixels = 900f

/** 能多出多少：按宽铺满需要的高度，最高占屏幕的 65%。横着的视频和平板不拉。 */
internal fun stretchRoom(host: Size, player: Rect, aspect: Float, phone: Boolean): Float =
  if (!phone || host.width >= host.height || aspect >= .95f || aspect <= 0f) 0f
  else (minOf(host.width / aspect, host.height * .65f) - player.height).coerceAtLeast(0f)
