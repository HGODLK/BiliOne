package com.biliss.feature.search

import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.platform.LocalLayoutDirection
import com.biliss.core.navigation.LocalPageFrame
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.biliss.core.design.ControlSize
import com.biliss.core.design.IconSize
import com.biliss.core.design.PageEdge
import com.biliss.core.design.pressable
import com.biliss.core.design.steadyGlass
import com.biliss.core.design.top
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.BackSize
import com.biliss.core.navigation.PageBarHeight
import kotlin.math.roundToInt

/** 搜索菜单此刻的外框，屏幕坐标。[open] 从按钮长成菜单，[full] 从菜单铺满全屏，两段都能随时回头。 */
internal class SearchFrame(val rect: Rect, val corner: Float)

internal val SearchRow = 56.dp
private val MenuWidth = 480.dp
private val MenuCorner = 26.dp

/** 菜单多高：最高半屏，也不能伸到键盘底下。 */
internal fun searchMenuHeight(window: Float, keyboard: Float, top: Float, desired: Float): Float =
  minOf(window / 2f, (window - keyboard - top - 12f).coerceAtLeast(0f), desired).coerceAtLeast(0f)

/** 放大镜原位不动，框从它那里往左、往下长；铺满时四边一起贴到屏幕边。 */
internal fun searchFrame(button: Rect, menu: Size, screen: Size, corner: Float, open: Float, full: Float): SearchFrame {
  val width = motionLerp(motionLerp(button.width, menu.width, open), screen.width, full)
  val height = motionLerp(motionLerp(button.height, menu.height, open), screen.height, full)
  val right = screen.width - (screen.width - button.right) * (1f - full)
  val top = button.top * (1f - full)
  return SearchFrame(Rect(right - width, top, right, top + height), motionLerp(button.height / 2f, corner, open) * (1f - full))
}

/**
 * 首页右上角的搜索，搬自 MusicOne：放大镜一直在原处，框往左长，左边有返回箭头，后面不压暗。
 * 提交以后继续取根页面的画面，再铺满全屏，铺满了才把结果放进来。
 */
@Composable
internal fun SearchGlass(
  button: () -> Rect?,
  open: () -> Float,
  full: () -> Float,
  /** 正在铺满或已经铺满：菜单的大小锁住，不再跟着内容和键盘变。 */
  locked: Boolean,
  top: Dp,
  /** 菜单里的内容想要多高，不含输入那一行。 */
  desired: Dp,
  query: String,
  onQuery: (String) -> Unit,
  focus: FocusRequester,
  scroll: () -> Float,
  onSubmit: () -> Unit,
  onClose: () -> Unit,
  menu: @Composable () -> Unit,
  results: @Composable () -> Unit,
) {
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val safe = WindowInsets.safeDrawing
  val direction = LocalLayoutDirection.current
  val safeLeft = safe.getLeft(density, direction)
  val safeRight = safe.getRight(density, direction)
  val frame = LocalPageFrame.current
  val colors = MaterialTheme.colorScheme
  val edge = PageEdge
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val side = with(density) { ControlSize.Normal.toPx() }
    val status = with(density) { top.toPx() }
    // 不是从按钮上点开的，就当它在首页右上角。
    val from = button() ?: with(density) { Rect(Offset(screen.width - safeRight - edge.toPx() - side, status + 10.dp.toPx()), Size(side, side)) }
    val keyboard = with(density) { ime.getBottom(density).toDp() }
    val wanted = searchMenuHeight(maxHeight.value, keyboard.value, with(density) { from.top.toDp() }.value, (SearchRow + desired).value).dp
    val height by animateDpAsState(wanted, motionTween(Pace.SWITCH), label = "searchMenu")
    val held = remember { arrayOf(Size.Zero) }
    val width = with(density) { minOf(MenuWidth.toPx(), (from.right - safeLeft - edge.toPx()).coerceAtLeast(from.width)) }
    val size = { if (locked && held[0] != Size.Zero) held[0] else Size(width, with(density) { height.toPx() }).also { held[0] = it } }
    val corner = with(density) { MenuCorner.toPx() }
    val now = { searchFrame(from, size(), screen, corner, open(), full()) }
    // 参考 MusicOne MainSourceSearchMotion.kt 89–113 行。按钮、玻璃和状态胶囊共用实时边界。
    val geometry = rememberUpdatedState(now)
    val shape = remember { FrameShape { geometry.value() } }
    DisposableEffect(frame) {
      frame?.searchBounds = { geometry.value().rect }
      onDispose { frame?.searchBounds = null }
    }
    val ink = colors.onSurface
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().graphicsLayer { this.shape = shape; clip = true }) {
        // 底色在它上面慢慢显出，它自己不淡：两层一起半透明会透出后面的页面。
        Box(Modifier.fillMaxSize().steadyGlass(shape, open))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = surfaceReveal(full()) }.background(colors.background))
        // 框里的空白也要接住手指，不能点穿到底下的卡片。
        Box(Modifier.layout { measurable, constraints ->
          val area = now().rect
          val child = measurable.measure(Constraints.fixed(area.width.roundToInt().coerceAtLeast(0), area.height.roundToInt().coerceAtLeast(0)))
          layout(constraints.maxWidth, constraints.maxHeight) { child.place(area.left.roundToInt(), area.top.roundToInt()) }
        }.pointerInput(Unit) { detectTapGestures { } })
        Box(Modifier.fillMaxSize().graphicsLayer {
          alpha = surfaceReveal(full())
          translationY = 32.dp.toPx() * (1f - full())
        }) { results() }
        // 这一行里的东西离顶边多远：菜单时贴着框，铺满时和别的页面的返回键同一行。
        val line = {
          // 参考 MusicOne PrimaryPageHeader.kt 68–72 行。输入框、清空和搜索图标共用位移。
          now().rect.top + motionLerp(0f, status + with(density) { ((PageBarHeight - SearchRow) / 2).toPx() } - scroll(), full())
        }
        val slide = { now().rect.left + safeLeft * full() + with(density) { 32.dp.toPx() } * (1f - open()) }
        val shown = { ((open() - .18f) / .82f).coerceIn(0f, 1f) }
        if (full() < 1f || !locked) Box(Modifier.layout { measurable, constraints ->
          val area = size()
          val child = measurable.measure(Constraints.fixed(area.width.roundToInt(), (area.height - SearchRow.toPx()).roundToInt().coerceAtLeast(0)))
          layout(constraints.maxWidth, constraints.maxHeight) {
            child.placeWithLayer(0, 0) {
              alpha = shown() * (1f - full())
              translationX = slide()
              translationY = line() + SearchRow.toPx() - 24.dp.toPx() * full()
            }
          }
        }) { menu() }
        // 输入那一行按整屏的宽度只量一次，途中只挪位置，光标不会被挤跑。
        Row(Modifier.width(with(density) { (screen.width - safeLeft - safeRight).coerceAtLeast(0f).toDp() }).height(SearchRow).graphicsLayer {
          alpha = shown()
          translationX = slide()
          translationY = line()
        }, verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.graphicsLayer { alpha = 1f - full() }.pressable(enabled = !locked, onClick = onClose).size(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "收起搜索", Modifier.size(IconSize.Normal), tint = ink)
          }
          // 铺满后全局的返回键滑进来，字往右让出它的位置。
          val shift = with(density) { (16.dp + BackSize + 14.dp - 48.dp).toPx() }
          BasicTextField(query, onQuery, Modifier.weight(1f).focusRequester(focus).graphicsLayer { translationX = shift * full() }.drawWithContent {
            val room = now().rect.width - (if (query.isEmpty()) 96.dp else 144.dp).toPx() - shift * full()
            clipRect(right = room.coerceIn(0f, this.size.width)) { this@drawWithContent.drawContent() }
          }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink), singleLine = true, cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSubmit() })) { field ->
            Box(contentAlignment = Alignment.CenterStart) {
              if (query.isEmpty()) Text("搜视频、番剧、UP 主", color = ink.copy(alpha = .7f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
              field()
            }
          }
          Spacer(Modifier.width(if (query.isEmpty()) 48.dp else 96.dp))
        }
        @Composable fun Mark(slot: Int, content: @Composable () -> Unit) = Box(Modifier.size(48.dp).graphicsLayer {
          val area = now().rect
          val half = 24.dp.toPx()
          translationX = motionLerp(from.center.x - half, area.right - 2f * half * (slot + 1) -
            (safeRight + (edge - 14.dp).toPx().coerceAtLeast(0f)) * full(), open())
          translationY = motionLerp(from.center.y - half, line() + 4.dp.toPx(), open())
        }, contentAlignment = Alignment.Center) { content() }
        if (query.isNotEmpty()) Mark(1) {
          Box(Modifier.graphicsLayer { alpha = open() }.pressable { onQuery("") }.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "清空输入", Modifier.size(20.dp), tint = ink) }
        }
        // 从头到尾同一颗放大镜，一直贴着右端。
        Mark(0) {
          Box(Modifier.pressable(enabled = query.isNotBlank(), onClick = onSubmit).size(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Search, "搜索", Modifier.size(IconSize.Normal + 2.dp), tint = lerp(ink, colors.primary.copy(alpha = if (query.isBlank()) .4f else 1f), open()))
          }
        }
      }
    }
  }
}

/** 铺满的前三分之一里，磨砂化成页面底色。 */
internal fun surfaceReveal(progress: Float): Float = (progress / .32f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

private class FrameShape(private val now: () -> SearchFrame) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
    now().let { Outline.Rounded(RoundRect(it.rect, CornerRadius(it.corner))) }
}
