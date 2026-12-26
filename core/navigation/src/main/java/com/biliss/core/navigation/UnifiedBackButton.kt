package com.biliss.core.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.design.GlassTone
import com.biliss.core.design.pressable
import com.biliss.core.design.shiftingGlass
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt

/** 这一页把返回键放在哪里、什么样子。按钮本身全应用只有一颗，见 [UnifiedBackButton]。 */
@Stable
class BackSpot {
  /** 没有给位置的页面不显示返回键。 */
  var rect by mutableStateOf(Rect.Zero)
  /** 位置一直在变时（进出全屏、换边拿）按帧问它，不看 [rect]；后一个是转了多少度。 */
  var live: (() -> Pair<Rect, Float>)? = null
  /** 压在视频上，玻璃更厚。 */
  var media by mutableStateOf(false)
  /** 背后采得到画面。 */
  var seen by mutableStateOf(true)
  /** 这一页要不要它；变化时滑进滑出。 */
  var shown by mutableStateOf(true)
  /** 随播放控件一起淡掉、一起回来，和它们同一条进度。 */
  var alpha: () -> Float = { 1f }
  /** 长按回首页的做法；不给就直接清空页面栈。 */
  var home: (() -> Unit)? = null
}

private class BackPose(val rect: Rect, val media: Float, val angle: Float, val alpha: Float) {
  fun toward(next: BackPose, p: Float) = if (p >= 1f) next
    else BackPose(motionRect(rect, next.rect, p), motionLerp(media, next.media, p), motionLerp(angle, next.angle, p), motionLerp(alpha, next.alpha, p))
}

/** 从最底下一页往上叠：上面那页开了多少，按钮就往它那边走多少。 */
private fun PageStack<Route>.backPose(): BackPose? {
  var pose: BackPose? = null
  frames.forEach { frame ->
    val spot = frame.back
    if (spot.rect.width <= 0f) return@forEach
    val now = spot.live?.invoke()
    val own = BackPose(now?.first ?: spot.rect, if (spot.media) 1f else 0f, now?.second ?: 0f, spot.alpha())
    pose = pose?.toward(own, frame.coverage) ?: own
  }
  return pose
}

/**
 * 全应用唯一的返回键，画在取景范围之外、所有页面之上；换页只换点了做什么，不重建按钮。
 * [backdrop] 是底下整个屏幕的画面。
 *
 * 参考 MusicOne UnifiedBackButton.kt 21-62 行。
 * 改动：播放页的返回键在画面角上，页与页之间按开合进度走过去；压在视频上时还乘上播放控件的显隐。
 */
@Composable
fun UnifiedBackButton(stack: PageStack<Route>, backdrop: GlassBackdrop) {
  val visible = stack.frames.lastOrNull { it.motion.wantsOpen && !it.leaving }?.back?.let { it.shown && it.rect.width > 0f } == true
  val progress = animateFloatAsState(if (visible) 1f else 0f, motionTween(), label = "back")
  val held = remember { arrayOf(BackPose(Rect.Zero, 0f, 0f, 1f)) }
  val pose = { stack.backPose()?.also { held[0] = it } ?: held[0] }
  val here by remember(stack) { derivedStateOf { progress.value > 0f && pose().alpha > 0f } }
  val ink = MaterialTheme.colorScheme.onSurface
  Box(Modifier.layout { measurable, constraints ->
    val rect = pose().rect
    val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
    // 看不见的时候不摆放，也就点不到。
    layout(constraints.maxWidth, constraints.maxHeight) { if (here) placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
  }.graphicsLayer {
    translationX = -BackTravel.toPx() * (1f - progress.value)
    alpha = pose().alpha
  }) {
    Box(Modifier.focusProperties { canFocus = false }.pressable(enabled = visible, pressedScale = .9f, onLongClick = { (stack.active?.back?.home ?: stack::clear)() }) { stack.back() }
      .fillMaxSize().then(Modifier.shiftingGlass(backdrop, GlassTone.CONTROL, GlassTone.MEDIA, seen = { stack.top?.back?.seen != false }) { pose().media }), contentAlignment = Alignment.Center) {
      val painter = rememberVectorPainter(Icons.AutoMirrored.Rounded.ArrowBack)
      Box(Modifier.fillMaxSize(.48f).semantics { contentDescription = "返回" }.graphicsLayer { rotationZ = pose().angle }.drawBehind {
        with(painter) { draw(size, colorFilter = ColorFilter.tint(ink)) }
      })
    }
  }
}

private val BackTravel = 76.dp
