package com.biliss.core.design

import androidx.compose.foundation.layout.safeDrawing
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.GestureReleaseVelocity
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.Pace
import com.biliss.core.motion.PageGestureDisplacement
import com.biliss.core.motion.PageMotion
import com.biliss.core.motion.Pull
import com.biliss.core.motion.awaitOwnedVerticalGesture
import com.biliss.core.motion.drawerMotion
import com.biliss.core.motion.gestureReleaseTimeNanos
import com.biliss.core.motion.motionSpring
import com.biliss.core.motion.pageGestureSettlingVelocity
import com.biliss.core.motion.pageGestureTarget
import kotlinx.coroutines.CoroutineScope

/** 从底下拉出来的抽屉，搬自 MusicOne 的播放队列：开合、遮罩、下拉收起都是那一套，只换内容。 */
@Stable
class DrawerState internal constructor(scope: CoroutineScope) {
  val motion = PageMotion(scope, false, Pace.DRAWER_OPEN, Pace.DRAWER_CLOSE, enterAnimation = drawerMotion(true), exitAnimation = drawerMotion(false),
    dragAnimation = motionSpring(Pull.DRAWER, .0001f), immediateGestureHandoff = true).apply { waitForTarget = false }
  internal var height by mutableFloatStateOf(1f)
  /** 浮在抽屉内容上面的按钮，例如页内搜索。 */
  internal var above by mutableStateOf<(@Composable BoxScope.() -> Unit)?>(null)
  val visible: Boolean
    get() = motion.mounted

  fun open() {
    if (!motion.wantsOpen) motion.request(true)
  }

  fun dismiss() = motion.request(false)
}

@Composable
fun rememberDrawer(): DrawerState {
  val scope = rememberCoroutineScope()
  return remember(scope) { DrawerState(scope) }
}

/** 最高八成屏，不超过 680dp，也不矮于 320dp。 */
internal fun drawerHeight(available: Float): Float = available.coerceAtLeast(0f).let { (it * .8f).coerceIn(minOf(320f, it), minOf(680f, it)) }

/** 抽屉画在所有页面和悬浮按钮上面。[title] 那一条随时能往下拉，[list] 滚到顶以后也能。 */
@Composable
fun Drawer(state: DrawerState, name: String, list: ScrollableState?, wrap: @Composable (@Composable () -> Unit) -> Unit = { it() }, above: (@Composable BoxScope.() -> Unit)? = null, title: @Composable RowScope.() -> Unit, content: @Composable BoxScope.(PaddingValues) -> Unit) {
  val overlay = LocalOverlay.current
  val head by rememberUpdatedState(title)
  val body by rememberUpdatedState(content)
  val around by rememberUpdatedState(wrap)
  val scrolled by rememberUpdatedState(list)
  SideEffect { state.above = above }
  DisposableEffect(state) {
    val drawer: @Composable () -> Unit = { around { DrawerHost(state, name, { scrolled }, head, body) } }
    overlay.drawers += drawer
    onDispose { overlay.drawers -= drawer }
  }
}

@Composable
private fun DrawerHost(state: DrawerState, name: String, list: () -> ScrollableState?, title: @Composable RowScope.() -> Unit, content: @Composable BoxScope.(PaddingValues) -> Unit) {
  if (!state.visible) return
  val motion = state.motion
  BackHandler { state.dismiss() }
  Box(Modifier.fillMaxSize().graphicsLayer { alpha = motion.value }.background(Color.Black.copy(alpha = .52f)).clickable(remember { MutableInteractionSource() }, null, onClick = state::dismiss))
  BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned { motion.updateHost(it.boundsInRoot()) }) {
    val room = (maxHeight - WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() - 8.dp).coerceAtLeast(1.dp)
    val backdrop = rememberGlassBackdrop()
    val colors = MaterialTheme.colorScheme
    Box(Modifier.align(Alignment.BottomCenter).widthIn(max = DrawerWidth).fillMaxWidth().height(drawerHeight(room.value).dp).onSizeChanged { state.height = it.height.toFloat() }
      .graphicsLayer { translationY = (1f - motion.value) * size.height }.semantics { paneTitle = name; dismiss { state.dismiss(); true } }.clip(RoundedCornerShape(topStart = Corner.Drawer, topEnd = Corner.Drawer))) {
      // 底板自己接住点按，标题的空隙和空列表不会漏给后面的遮罩。
      Column(Modifier.fillMaxSize().glassBackdrop(backdrop).background(colors.surface).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxWidth().drawerDrag(state) { true }.padding(top = 12.dp, bottom = 8.dp)) {
          Box(Modifier.align(Alignment.CenterHorizontally).size(38.dp, 4.dp).background(colors.onSurface.copy(alpha = .28f), CircleShape))
          Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(ControlSize.Small + 8.dp).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, content = title)
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().drawerDrag(state) { list()?.let { !it.canScrollBackward && !it.isScrollInProgress } != false && motion.phase == MotionPhase.SHOWN }) {
          content(PaddingValues(16.dp, 0.dp, 16.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp))
        }
      }
      CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { Box(Modifier.fillMaxSize()) { state.above?.invoke(this) } }
    }
  }
}

/** 起手锁定归属，只按本轮手指位移收起；惯性、回弹和取消不会关掉它。 */
@Composable
private fun Modifier.drawerDrag(state: DrawerState, canStart: () -> Boolean): Modifier {
  val allowed by rememberUpdatedState(canStart)
  return pointerInput(state) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (!allowed()) return@awaitEachGesture
      val motion = state.motion
      val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
      val release = GestureReleaseVelocity(down.uptimeMillis, density, stablePlayerSettlement = true)
      val moved = PageGestureDisplacement(original = true)
      var dragging = false
      val travel = state.height.coerceAtLeast(1f)
      try {
        val end = awaitOwnedVerticalGesture(down, tracker, release,
          begin = { over -> (over > 0f && motion.wantsOpen && motion.beginDrag()).also { dragging = it } },
          move = { motion.dragTo(motion.dragProgress - it / travel) }, observe = { moved.move(-it) })
        if (end != null && dragging) {
          val raw = tracker.calculateVelocity().y
          val open = drawerStaysOpen(motion.dragProgress, -moved.distancePx / density, release.released(end.timeMillis, raw, end.completed) / density, moved.reverseDistancePx / density, end.completed)
          motion.releaseDragWithVelocity(pageGestureSettlingVelocity(open, -release.settlingVelocity(end.timeMillis, raw, end.completed) / travel), 6f, gestureReleaseTimeNanos(end.timeMillis))
          motion.request(open, rebound = open)
          dragging = false
        }
      } finally {
        if (dragging) {
          motion.releaseDragWithVelocity(0f)
          motion.request(true, rebound = true)
        }
      }
    }
  }
}

internal fun drawerStaysOpen(progress: Float, distanceDp: Float, velocityDp: Float, reverseDp: Float, completed: Boolean): Boolean =
  !completed || pageGestureTarget(progress, -velocityDp, -distanceDp, original = true, completed = true, threshold = .7f, commitDistanceDp = 64f, reverseDistanceDp = reverseDp, flingDistanceDp = 24f, flingVelocityDp = 650f)

private val DrawerWidth = 560.dp
