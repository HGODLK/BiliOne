package com.biliss.feature.bangumi

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.biliss.core.motion.Pull
import com.biliss.core.motion.motionSpring
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 盖在频道页上面的那层封面，像锁屏一样往上推走、往下拉回来。[lifted] 是它被推上去了几分。 */
@Stable
class CoverCurtain internal constructor(opened: MutableState<Boolean>) {
  /** 停稳后（或正要去）的那一边：真为频道页露出来。切到别的根页面再回来还停在这里。 */
  var open by opened
    private set
  private var place by mutableFloatStateOf(if (opened.value) 1f else 0f)
  val lifted: Float
    get() = place.coerceIn(0f, 1f)
  private var job: Job? = null
  internal var moving by mutableStateOf(false)
    private set
  internal var height = 1f

  internal fun grab() {
    job?.cancel()
    moving = true
  }

  internal fun moveTo(px: Float) {
    place = (px / height).coerceIn(0f, 1f)
  }

  /** [velocity] 往上为正。从眼前的位置接着走，随时能再抓住。 */
  internal fun settle(scope: CoroutineScope, open: Boolean, velocity: Float = 0f) {
    job?.cancel()
    this.open = open
    moving = true
    job = scope.launch {
      animate(place, if (open) 1f else 0f, velocity / height, motionSpring(Pull.STAGE)) { value, _ -> place = value }
      moving = false
    }
  }
}

/** 推过这么远才算要走，之前拖着发沉。 */
internal const val PushThreshold = 112f
internal const val PushResistance = .30f
internal const val PullDamping = .82f
/** 露出这么多，或者甩得够快，就盖回来。 */
internal const val RevealToReturn = .18f
internal const val FlingSpeed = 900f

/** 从封面往上推了 [distance]，封面实际走多远。 */
internal fun pushed(distance: Float, threshold: Float): Float =
  distance.coerceIn(0f, threshold) * PushResistance + (distance - threshold).coerceAtLeast(0f)

/** 半路抓住再松手：甩得快听速度的，否则看离哪边近。 */
internal fun caughtTarget(lifted: Float, velocity: Float): Boolean = if (abs(velocity) > FlingSpeed) velocity > 0f else lifted > .5f

/**
 * 整个番剧页的上下手势：封面上往上推走；频道页拉到顶再往下，把封面拉回来；还在动的时候按住就停在手里。
 * 方向在起手时定下来，左右换片和列表滚动照常交给里面。
 */
internal fun Modifier.curtainGesture(curtain: CoverCurtain, scope: CoroutineScope, atTop: () -> Boolean): Modifier = pointerInput(curtain) {
  val slop = viewConfiguration.touchSlop * 1.2f
  val threshold = PushThreshold * density
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val caught = curtain.moving
    if (caught) {
      curtain.grab()
      down.consume()
    }
    val from = curtain.lifted * curtain.height
    val covered = !curtain.open
    val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    var dragging = caught
    var moved = Offset.Zero
    var rejected = false
    var ended = false
    try {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        speed.addPosition(change.uptimeMillis, change.position)
        // 频道页还能往上滚的那一段归列表，到顶以后才开始算。
        if (!caught && !covered && !dragging && !atTop()) moved = Offset.Zero else moved += change.position - change.previousPosition
        if (!dragging && !rejected) {
          val upright = abs(moved.y) > abs(moved.x) * 1.2f
          if (abs(moved.x) > slop && !upright) rejected = true
          else if (abs(moved.y) > slop && upright) {
            if (covered == (moved.y < 0f)) {
              dragging = true
              moved = Offset.Zero
              curtain.grab()
            } else if (covered) rejected = true
          }
        }
        if (dragging) {
          curtain.moveTo(when {
            caught -> from - moved.y
            covered -> pushed(-moved.y, threshold)
            else -> curtain.height - (moved.y * PullDamping).coerceAtLeast(0f)
          })
          change.consume()
        }
        if (!change.pressed) {
          ended = true
          break
        }
      }
    } finally {
      if (dragging) {
        // 封面走得比手指沉时，松手的速度也按同样的比例算，接得上眼前的快慢。
        val pace = if (caught) 1f else if (!covered) PullDamping else if (-moved.y < threshold) PushResistance else 1f
        val velocity = if (ended) -speed.calculateVelocity().y else 0f
        curtain.settle(scope, when {
          caught -> caughtTarget(curtain.lifted, velocity)
          covered -> -moved.y > threshold || velocity > FlingSpeed
          else -> !(1f - curtain.lifted > RevealToReturn || velocity < -FlingSpeed)
        }, velocity * pace)
      }
    }
  }
}
