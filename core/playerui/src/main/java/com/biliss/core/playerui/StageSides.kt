package com.biliss.core.playerui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import com.biliss.core.motion.motionRect
import kotlin.math.roundToInt

/** 眼前这份控件按哪种排法排：真为全屏的。进出全屏的路上两份都在，各按各的排。 */
val LocalExpanded = compositionLocalOf<Boolean?> { null }

@Composable
fun PlayerController.expandedHere(): Boolean = LocalExpanded.current ?: screen.expanded

@Composable
fun PlayerController.roomyHere(): Boolean = roomy(expandedHere())

/**
 * 进出全屏时控件从窗口里的位置变换到全屏里的位置，搬自 MusicOne 转屏的做法：
 * 两种排法都先排好，同名的那一样从这边的位置和大小走到那边，只有一边有的跟着进度淡掉或显出。
 * 走到头时每一样都正好在自己最终的位置，停下以后什么都不再变。
 */
@Stable
internal class StageMorph(private val controller: PlayerController) {
  private val places = mutableStateMapOf<Pair<Boolean, String>, Rect>()
  private val roots = mutableStateMapOf<Boolean, LayoutCoordinates>()

  val moving: Boolean
    get() = controller.changing

  fun root(expanded: Boolean, at: LayoutCoordinates) { roots[expanded] = at }

  fun put(expanded: Boolean, key: String, at: LayoutCoordinates) {
    val root = roots[expanded]?.takeIf { it.isAttached } ?: return
    val now = root.localBoundingBoxOf(at, clipBounds = false)
    if (places[expanded to key] != now) places[expanded to key] = now
  }

  fun drop(expanded: Boolean) {
    roots.remove(expanded)
    places.keys.filter { it.first == expanded }.forEach(places::remove)
  }

  fun rest(expanded: Boolean, key: String): Rect? = places[expanded to key]

  // 两种排法只登记端点，玻璃始终由同一个图层绘制，不在第一帧和最后一帧换采样层。
  fun bar(): Rect? {
    val start = rest(false, BarKey)
    val end = rest(true, BarKey)
    if (moving && start != null && end != null) return motionRect(start, end, controller.fullscreen.value)
    return if (controller.screen.expanded) end ?: start else start ?: end
  }

  /** 此刻的位置和透明度；没在走就是 null，按排好的画。 */
  fun pose(expanded: Boolean, key: String): MorphPose? {
    if (!moving || roots.size < 2) return null
    val own = places[expanded to key] ?: return null
    val other = places[!expanded to key]
    val p = controller.fullscreen.value
    // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。对应控件共享轨迹，按同一进度交接。
    if (other != null) return MorphPose(if (expanded) motionRect(other, own, p) else motionRect(own, other, p), if (expanded) p else 1f - p)
    return strayPose(own, controller.sideSize(expanded), lerp(controller.sideSize(false), controller.sideSize(true), p), if (expanded) p else 1f - p)
  }
}

/** 控制栏的底板。 */
internal const val BarKey = "bar"

internal class MorphPose(val rect: Rect, val alpha: Float)

/** 只有一边有的：离哪条边近就跟着哪条边走，原样淡掉或显出。 */
internal fun strayPose(own: Rect, home: Size, now: Size, alpha: Float): MorphPose {
  val x = if (own.center.x > home.width / 2) now.width - home.width else 0f
  val y = if (own.center.y > home.height / 2) now.height - home.height else 0f
  return MorphPose(own.translate(x, y), alpha.coerceIn(0f, 1f))
}

private class MorphSide(val morph: StageMorph, val expanded: Boolean)

private val LocalMorphSide = compositionLocalOf<MorphSide?> { null }

@Composable
internal fun Modifier.controlBar(controller: PlayerController): Modifier {
  val side = LocalMorphSide.current ?: return playerGlass(remember(controller) { BarShape(controller) })
  return onPlaced { side.morph.put(side.expanded, BarKey, it) }
}

private fun Modifier.barBounds(morph: StageMorph): Modifier = layout { measurable, constraints ->
  val area = morph.bar()
  val child = measurable.measure(Constraints.fixed(area?.width?.roundToInt() ?: 0, area?.height?.roundToInt() ?: 0))
  layout(constraints.maxWidth, constraints.maxHeight) {
    if (area != null) child.placeWithLayer(0, 0) {
      translationX = area.left
      translationY = area.top
    }
  }
}

/** 两种排法里同名的是同一样东西。[stretch] 的按途中的大小重新量，玻璃和进度条不会被拉变形；其余等比缩放。 */
@Composable
fun Modifier.morph(key: String, stretch: Boolean = false): Modifier {
  val side = LocalMorphSide.current ?: return this
  val morph = side.morph
  return onPlaced { morph.put(side.expanded, key, it) }.layout { measurable, constraints ->
    val home = if (stretch && morph.moving) morph.rest(side.expanded, key) else null
    val measured = if (home != null) morph.pose(side.expanded, key) else null
    val now = measured?.rect
    val child = measurable.measure(if (now == null) constraints else Constraints.fixed(now.width.roundToInt().coerceAtLeast(0), now.height.roundToInt().coerceAtLeast(0)))
    layout(if (now == null) child.width else home!!.width.roundToInt(), if (now == null) child.height else home!!.height.roundToInt()) {
      child.placeWithLayer(0, 0) {
        val pose = measured ?: morph.pose(side.expanded, key) ?: return@placeWithLayer
        val own = morph.rest(side.expanded, key) ?: return@placeWithLayer
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = pose.rect.left - own.left
        translationY = pose.rect.top - own.top
        alpha = pose.alpha
        if (now == null) {
          scaleX = pose.rect.height / own.height.coerceAtLeast(1f)
          scaleY = scaleX
          // 宽度不成比例的按中心对齐。
          translationX += (pose.rect.width - own.width * scaleX) / 2
        }
      }
    }
  }
}

@Composable
fun Morph(key: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.morph(key)) { content() }

/** 舞台上的一层，按窗口和全屏各排一份；平时只有一份。[crossfade] 时两份整体交叉渐变，否则由里面的 [morph] 各走各的。 */
@Composable
internal fun StageSides(controller: PlayerController, modifier: Modifier = Modifier, crossfade: Boolean = false, content: @Composable BoxScope.(expanded: Boolean) -> Unit) {
  val morph = remember(controller) { StageMorph(controller) }
  val both = controller.changing
  Box(modifier) {
    if (!crossfade && !controller.locked) {
      val shape = remember(controller) { BarShape(controller) }
      Box(Modifier.matchParentSize().barBounds(morph).playerGlass(shape))
    }
    for (expanded in Sides) if (both || controller.screen.expanded == expanded) key(expanded) {
      DisposableEffect(morph) { onDispose { morph.drop(expanded) } }
      CompositionLocalProvider(LocalExpanded provides expanded, LocalMorphSide provides if (crossfade) null else MorphSide(morph, expanded)) {
        Box(Modifier.matchParentSize().sized(controller, expanded).onPlaced { morph.root(expanded, it) }.graphicsLayer {
          // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。组合撤下前旧图层仍可能再绘制一次。
          if (!controller.changing) {
            alpha = if (expanded == controller.screen.expanded) 1f else 0f
            return@graphicsLayer
          }
          if (!crossfade) {
            // 预排时另一端尚未登记齐全，不让未定位的控件露一帧。
            val progress = controller.fullscreen.value
            if (expanded && progress <= 0f || !expanded && progress >= 1f) alpha = 0f
            return@graphicsLayer
          }
          val shown = ((controller.fullscreen.value - .2f) / .6f).coerceIn(0f, 1f)
          alpha = if (expanded) shown else 1f - shown
        }) { content(expanded) }
      }
    }
  }
}

private val Sides = listOf(false, true)

/** 始终按自己那种排法的整个尺寸排一次，外框怎么变都只跟着缩放，不重排。 */
private fun Modifier.sized(controller: PlayerController, expanded: Boolean): Modifier = layout { measurable, constraints ->
  val home = controller.sideSize(expanded).takeIf { it.width >= 1f && it.height >= 1f } ?: Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
  val child = measurable.measure(Constraints.fixed(home.width.roundToInt(), home.height.roundToInt()))
  // 画面框和参照尺寸必须在同一次测量里取。图层回调会更早拿到下一帧进度，不能拿它去除上一帧的框。
  val room = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
  val now = if (controller.changing) lerp(controller.sideSize(false), controller.sideSize(true), controller.fullscreen.value) else home
  val scale = if (kotlin.math.abs(room.width - now.width) <= 1f && kotlin.math.abs(room.height - now.height) <= 1f) 1f
    else minOf(room.width / now.width.coerceAtLeast(1f), room.height / now.height.coerceAtLeast(1f))
  layout(constraints.maxWidth, constraints.maxHeight) {
    child.placeWithLayer(0, 0) {
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = scale
      scaleY = scale
      translationX = (room.width - now.width * scale) / 2
      translationY = (room.height - now.height * scale) / 2
    }
  }
}
