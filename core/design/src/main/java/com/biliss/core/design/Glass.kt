package com.biliss.core.design

import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onLayoutRectChanged
import android.graphics.RenderNode
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 被玻璃采样的底层内容；Android 12 以下没有实时模糊，不用录。 */
@Stable
class GlassBackdrop {
  /** 直接用系统的渲染节点：悬浮玻璃会在这份画面还没录完时就引用它，出图时才真正去取。 */
  internal val node = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RenderNode("backdrop") else null
  internal var place by mutableStateOf<LayoutCoordinates?>(null)
  internal var beat by mutableIntStateOf(0)
  /** 直接交给系统显示的画面录不进来，用另取的小图补在它的位置上。 */
  var patch by mutableStateOf<GlassPatch?>(null)
  /** 这份内容自己不带底色时，垫在它底下的那一份；取景时先画它。 */
  var under by mutableStateOf<GlassBackdrop?>(null)

  /** 底下是一直在动的视频时，由画面那边按节奏叫玻璃重新取一次。 */
  fun refresh() {
    beat++
  }
}

/** [place] 是这张图在取景里的范围，[angle] 是绕自己中心转过的角度。 */
class GlassPatch(val image: ImageBitmap, val place: () -> Rect, val angle: () -> Float)

internal fun DrawScope.drawPatch(patch: GlassPatch) {
  val area = patch.place()
  rotate(patch.angle(), area.center) {
    drawImage(patch.image, dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()), dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()))
  }
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop = remember { GlassBackdrop() }

/**
 * 一块内容和压在它上面的玻璃：[content] 被录下来，[over] 里的玻璃都取它的景。两样在同一层里，
 * 页面淡、移、裁，玻璃跟着一起，不用另外管。
 *
 * 参考 MusicOne PlaylistToolbarOverlay.kt 13 行：按钮画在录制范围之外，避免录进自己的模糊里。
 * 改动：MusicOne 把各页的按钮集中桥接到根上再画，我们页面多，直接和自己那页放在一起。
 */
@Composable
fun GlassScene(modifier: Modifier = Modifier, under: GlassBackdrop? = null, backdrop: GlassBackdrop = rememberGlassBackdrop(), over: @Composable BoxScope.() -> Unit, content: @Composable BoxScope.() -> Unit) {
  SideEffect { backdrop.under = under }
  Box(modifier) {
    // 内容里的玻璃只能取更底下的景，取自己会没完没了地套下去。
    CompositionLocalProvider(LocalGlassBackdrop provides under) { Box(Modifier.fillMaxSize().glassBackdrop(backdrop), content = content) }
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { over() }
  }
}

/**
 * 页面里会自己出现、收起的一块玻璃（多选时的操作条、回到底部）：沉下去半个身位同时淡掉，出来倒着走。
 *
 * 参考 MusicOne BottomPlayerBar.kt 里底栏的下沉。改动：给页面里的小件共用。
 */
@Composable
fun Sinking(visible: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  val sink = animateFloatAsState(if (visible) 0f else 1f, motionTween(Pace.BAR), label = "sinking")
  val gone by remember { derivedStateOf { sink.value >= 1f } }
  // 沉到底的不摆放，也就点不到；内容留着，再出来不用重排。
  Box(modifier.layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    layout(child.width, child.height) { if (!gone) child.place(0, 0) }
  }.graphicsLayer {
    alpha = 1f - sink.value
    translationY = size.height * .5f * sink.value
  }, content = content)
}

/** [enabled] 为 false 时直接绘制，不额外录制；只有菜单打开时才需要采样的整页用它省开销。 */
fun Modifier.glassBackdrop(backdrop: GlassBackdrop, enabled: Boolean = true): Modifier =
  onGloballyPositioned { backdrop.place = it }
    .onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) { if (enabled) backdrop.refresh() }
    .drawWithContent {
    val node = backdrop.node
    val screen = drawContext.canvas.nativeCanvas
    if (!enabled || node == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !screen.isHardwareAccelerated) return@drawWithContent drawContent()
    val w = size.width.toInt()
    val h = size.height.toInt()
    node.setPosition(0, 0, w, h)
    val canvas = node.beginRecording(w, h)
    try {
      draw(this, layoutDirection, Canvas(canvas), size, drawContext.graphicsLayer) { this@drawWithContent.drawContent() }
    } finally {
      node.endRecording()
    }
    screen.drawRenderNode(node)
  }

/** 玻璃的几档用途：只有图标的圆按钮最通透；有字的顶栏、底栏要厚；菜单和对话框更厚；压在视频上的不挡画面。 */
enum class GlassTone(internal val light: Float, internal val dark: Float, internal val radius: Dp) {
  CONTROL(.28f, .28f, 18.dp),
  BAR(.74f, .66f, 16.dp),
  PANEL(.72f, .72f, 24.dp),
  MEDIA(.7f, .44f, 20.dp),
}

/** 整个屏幕的取景；底下有视频时由播放画面叫它更新。 */
val LocalHostBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** Android 12 以下没有实时模糊，或用户关闭玻璃时，退回不透明底板。 */
@Composable
fun Modifier.glass(
  shape: Shape,
  tone: GlassTone = GlassTone.BAR,
  backdrop: GlassBackdrop? = LocalGlassBackdrop.current,
): Modifier {
  val colors = MaterialTheme.colorScheme
  val dark = colors.background.luminance() < .3f
  val blurred =
    backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocalAppSettings.current.glassEffects
  val base = colors.surfaceContainer
  val ink = colors.onSurface.copy(alpha = .045f)
  val tint = colors.surface.copy(alpha = if (dark) tone.dark else tone.light)
  // 按钮的描边就是页面底色，像从背景里切出来的一块；底栏和面板压在杂乱内容上，用一圈淡墨线，白底上也看得见边。
  val outline = tone.outline(colors, dark)
  val layer = rememberGraphicsLayer()
  val position = remember { GlassPosition() }
  return this
    .glassPosition(position)
    .clip(shape)
    .drawWithContent {
      // 底板始终不透明，采样偶发失效时也不会只剩前景图标。
      // 视频直接交给系统显示、又取不到小图时，退成半透明。
      drawRect(if (!blurred && tone == GlassTone.MEDIA) base.copy(alpha = if (dark) .7f else .86f) else base)
      if (blurred) {
        sample(backdrop, position, layer, tone.radius.toPx(), base)
        drawRect(tint)
        // 按钮和搜索框底下常常就是白页面，压一层极淡的墨，轮廓才看得出来。
        if (tone == GlassTone.CONTROL) drawRect(ink)
      }
      drawContent()
      // 外面已经按形状裁过，画两倍粗，露在里面的正好是一倍。
      drawOutline(shape.createOutline(size, layoutDirection, this), outline, style = Stroke(tone.line.toPx() * 2))
    }
}

private val GlassTone.line get() = if (this == GlassTone.CONTROL) .75.dp else 1.dp

private fun GlassTone.outline(colors: ColorScheme, dark: Boolean) =
  if (this == GlassTone.CONTROL) colors.surface.copy(alpha = .68f) else colors.onSurface.copy(alpha = if (dark) .16f else .12f)

// 参考 MusicOne MusicOneBackdropGlass.kt 87–90、111–182 行。移动时读取实时坐标，缩放和旋转共用完整矩阵。
internal class GlassPosition {
  var place by mutableStateOf<LayoutCoordinates?>(null)
  var revision by mutableIntStateOf(0)
}

internal fun Modifier.glassPosition(position: GlassPosition): Modifier =
  onGloballyPositioned { position.place = it }
    .onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) { position.revision++ }

internal fun DrawScope.sample(source: GlassBackdrop, position: GlassPosition, layer: GraphicsLayer,
  radius: Float, base: Color, resolution: Float = SAMPLE) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) return
  position.revision
  val here = position.place?.takeIf { it.isAttached } ?: return
  val inset = ceil(radius * 2)
  val blur = radius * resolution
  layer.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
  val sampled = IntSize(ceil((size.width + inset * 2) * resolution).toInt().coerceAtLeast(1),
    ceil((size.height + inset * 2) * resolution).toInt().coerceAtLeast(1))
  layer.record(size = sampled) {
    drawRect(base)
    scale(resolution, resolution, Offset.Zero) {
      translate(inset, inset) {
        generateSequence(source) { it.under }.toList().asReversed().forEach { backdrop ->
          val node = backdrop.node ?: return@forEach
          val from = backdrop.place?.takeIf { it.isAttached } ?: return@forEach
          backdrop.beat
          val matrix = Matrix()
          here.transformFrom(from, matrix)
          withTransform({ transform(matrix) }) {
            val canvas = drawContext.canvas.nativeCanvas
            if (canvas.isHardwareAccelerated) canvas.drawRenderNode(node)
            backdrop.patch?.let { drawPatch(it) }
          }
        }
      }
    }
  }
  translate(-inset, -inset) {
    scale(1f / resolution, 1f / resolution, Offset.Zero) { drawLayer(layer) }
  }
}

/** 两档玻璃之间连续过渡：[shift] 从 0 到 1。[seen] 为 false 时底下采不到画面，用半透明的底。 */
@Composable
fun Modifier.shiftingGlass(backdrop: GlassBackdrop?, from: GlassTone, to: GlassTone, shape: Shape = CircleShape, seen: () -> Boolean = { true }, shift: () -> Float): Modifier {
  val page = MaterialTheme.colorScheme
  val settings = LocalAppSettings.current
  val dark = page.background.luminance() < .3f
  val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.glassEffects
  val layer = rememberGraphicsLayer()
  val position = remember { GlassPosition() }
  val soft = { tone: GlassTone -> if (tone == GlassTone.CONTROL) 1f else 0f }
  return this.glassPosition(position).clip(shape).drawWithContent {
    val t = shift()
    val base = page.surfaceContainer
    val blurred = blurs && backdrop != null && seen()
    drawRect(if (blurred || to != GlassTone.MEDIA) base else base.copy(alpha = 1f - .3f * t))
    if (blurred) {
      sample(backdrop, position, layer, motionLerp(from.radius.toPx(), to.radius.toPx(), t), base)
      drawRect(page.surface.copy(alpha = if (dark) motionLerp(from.dark, to.dark, t) else motionLerp(from.light, to.light, t)))
      drawRect(page.onSurface.copy(alpha = .045f * motionLerp(soft(from), soft(to), t)))
    }
    drawContent()
    drawOutline(shape.createOutline(size, layoutDirection, this), lerp(from.outline(page, dark), to.outline(page, dark), t), style = Stroke(lerp(from.line, to.line, t).toPx() * 2))
  }
}

private const val SAMPLE = .25f

/** 搜索框只裁剪玻璃轮廓，实时从独立的根页面取景。 */
@Composable
fun Modifier.steadyGlass(shape: Shape, thick: () -> Float): Modifier {
  val colors = MaterialTheme.colorScheme
  val backdrop = LocalGlassBackdrop.current
  val blurs = backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocalAppSettings.current.glassEffects
  val texture = rememberGraphicsLayer()
  val position = remember { GlassPosition() }
  return glassPosition(position).drawBehind {
    drawRect(colors.surfaceContainer)
    if (blurs) sample(backdrop, position, texture, SteadyRadius.toPx(), colors.surfaceContainer)
    // 参考 MusicOne MainSourceSearchMotion.kt 89–113 行。起点沿用本应用搜索按钮的玻璃、描边和墨色。
    val p = thick().coerceIn(0f, 1f)
    if (blurs) {
      drawRect(colors.surface.copy(alpha = .28f + .38f * p))
      drawRect(colors.onSurface.copy(alpha = .045f * (1f - p)))
    }
    if (p < 1f) drawOutline(shape.createOutline(size, layoutDirection, this),
      GlassTone.CONTROL.outline(colors, colors.background.luminance() < .3f), alpha = 1f - p,
      style = Stroke(GlassTone.CONTROL.line.toPx() * 2))
  }
}

private val SteadyRadius = 18.dp
