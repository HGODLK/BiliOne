package com.biliss.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 键盘升到这里时跟着往上让，刚好不被盖住；离键盘远的不动。 */
@Composable
fun Modifier.aboveKeyboard(): Modifier {
  val ime = WindowInsets.ime
  val density = LocalDensity.current
  return layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    layout(child.width, child.height) {
      val keyboard = ime.getBottom(density)
      val here = coordinates
      val over = if (keyboard == 0 || here == null) 0f else {
        val root = here.findRootCoordinates()
        root.localPositionOf(here, Offset(0f, child.height.toFloat())).y - (root.size.height - keyboard)
      }
      child.place(0, -over.coerceAtLeast(0f).roundToInt())
    }
  }
}

/**
 * 输入框底下和键盘共用的一块地方：表情这类面板占键盘的位置，来回切换时输入框一动不动。
 * 外层用 [keyboardDock] 跟着键盘升降，面板放进 [KeyboardPanel]。
 */
@Stable
class KeyboardSlot internal constructor(private val scope: CoroutineScope) {
  var open by mutableStateOf(false)
    private set
  internal val grown = Animatable(0f)
  /** 输入框底边到屏幕底边原本的距离。 */
  internal var gap by mutableIntStateOf(0)
  internal var height by mutableIntStateOf(0)
  internal var ime: () -> Int = { 0 }
  internal var hideKeyboard: () -> Unit = {}
  private var job: Job? = null

  internal val lift: Int
    get() = ime().let { if (it == 0) 0 else (it - gap).coerceAtLeast(0) }

  /** 键盘或面板此刻把输入框抬高了多少。 */
  internal val raised: Int
    get() = maxOf(lift, (height * grown.value).roundToInt())

  fun show() {
    open = true
    job?.cancel()
    // 键盘正开着就直接占住它的高度，键盘退下去时露出来的就是面板。
    val covered = lift >= height * .6f
    if (covered) height = lift
    job = scope.launch { if (covered) grown.snapTo(1f) else grown.animateTo(1f, motionTween()) }
    hideKeyboard()
  }

  fun hide() {
    open = false
    job?.cancel()
    job = scope.launch { grown.animateTo(0f, motionTween()) }
  }

  /** 键盘重新升起，等它盖住面板再撤。 */
  internal fun yield() {
    if (!open) return
    open = false
    job?.cancel()
    job = scope.launch {
      delay(320)
      grown.animateTo(0f, motionTween())
    }
  }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberKeyboardSlot(): KeyboardSlot {
  val scope = rememberCoroutineScope()
  val slot = remember { KeyboardSlot(scope) }
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val keyboard = LocalSoftwareKeyboardController.current
  val shown = WindowInsets.isImeVisible
  slot.ime = { ime.getBottom(density) }
  slot.hideKeyboard = { keyboard?.hide() }
  remember(density) { if (slot.height == 0) slot.height = with(density) { 280.dp.roundToPx() } }
  LaunchedEffect(shown) { if (shown) slot.yield() }
  return slot
}

/**
 * 键盘一开始往下走就叫 [onClose]，输入框和它同时收，不等它完全落下；还没落稳又弹回来，就叫 [onReturn]。
 * [held] 期间（开着表情面板、样式面板、正在选图）落下去的不算。
 */
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun FollowKeyboard(held: () -> Boolean, onReturn: () -> Unit = {}, onClose: () -> Unit) {
  // 目标高度在动画起步那一刻就变，比实际高度早知道；有的键盘不报高度、也不报目标，只能看它还在不在。
  val density = LocalDensity.current
  val up = WindowInsets.isImeVisible && !(WindowInsets.imeAnimationTarget.getBottom(density) == 0 && WindowInsets.ime.getBottom(density) > 0)
  val close by rememberUpdatedState(onClose)
  val back by rememberUpdatedState(onReturn)
  val state = remember { KeyboardWatch() }
  LaunchedEffect(up) { when (state.moved(up, held())) { true -> back(); false -> close(); null -> Unit } }
}

/** 键盘升过再落才算收起；真为弹回来了，假为该收了。 */
internal class KeyboardWatch {
  private var seen = false
  private var closed = false

  fun moved(up: Boolean, held: Boolean): Boolean? {
    if (up) {
      seen = true
      return if (closed) true.also { closed = false } else null
    }
    if (!seen || held) return null
    closed = true
    return false
  }
}

@Composable
fun CloseWithKeyboard(slot: KeyboardSlot, held: () -> Boolean, onReturn: () -> Unit = {}, onClose: () -> Unit) = FollowKeyboard({ slot.open || held() }, onReturn, onClose)

/** 贴着底边放，键盘升起时跟着升。 */
fun Modifier.keyboardDock(slot: KeyboardSlot): Modifier = layout { measurable, constraints ->
  val child = measurable.measure(constraints)
  layout(child.width, child.height) {
    coordinates?.let { here ->
      val root = here.findRootCoordinates()
      val rest = root.size.height - root.localPositionOf(here, Offset(0f, child.height.toFloat())).y.roundToInt()
      if (slot.gap != rest) slot.gap = rest
    }
    child.place(0, -slot.lift)
  }
}

/** 输入框被抬高时，上面的内容整体跟着抬高同样多。 */
fun Modifier.riseWith(slot: KeyboardSlot): Modifier = layout { measurable, constraints ->
  val child = measurable.measure(constraints)
  layout(child.width, child.height) { child.place(0, -slot.raised) }
}

/** 占键盘位置的那一块；[content] 按完整高度排一次，展开时只多露出一截。 */
@Composable
fun KeyboardPanel(slot: KeyboardSlot, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val present by remember(slot) { derivedStateOf { slot.open || slot.grown.value > 0f } }
  if (!present) return
  Box(modifier.clipToBounds().layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minHeight = slot.height, maxHeight = slot.height))
    val shown = (slot.height * slot.grown.value - slot.lift).roundToInt().coerceIn(0, slot.height)
    layout(child.width, shown) { child.place(0, 0) }
  }) { content() }
}
