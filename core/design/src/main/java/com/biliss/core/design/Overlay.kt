package com.biliss.core.design

import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.MotionPreferences
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class MenuOption(
  val label: String,
  val description: String? = null,
  val icon: ImageVector? = null,
  val selected: Boolean = false,
  val enabled: Boolean = true,
  val liveAction: (@Composable () -> Pair<String, () -> Unit>)? = null,
  val destructive: Boolean = false,
  val onSelect: () -> Unit,
)

/** 全应用唯一的浮层：锚定菜单、居中面板和短提示。同一时刻只有一个菜单或面板。 */
@Stable
class OverlayState {
  internal var panel by mutableStateOf<Panel?>(null)
  internal val retained = mutableStateListOf<MenuHandoff>()
  internal var surface: GraphicsLayer? = null
  internal var bounds = Rect.Zero

  // 参考 MusicOne MenuArtistHandoff.kt 6–25 行。保留菜单本身和当前滚动位置，子页仍可打开自己的菜单。
  private var capturing = false

  suspend fun retainMenu(): MenuHandoff? {
    val source = panel ?: return null
    val image = surface ?: return null
    if (bounds.isEmpty || image.isReleased) return null
    if (capturing) return null
    capturing = true
    // 参考 MusicOne EntityNavigation.kt 76–89 行。不能让实时玻璃把采样它的宿主再画一遍。
    val snapshot = try {
      image.toImageBitmap()
    } catch (cancel: kotlinx.coroutines.CancellationException) {
      throw cancel
    } catch (_: Exception) {
      null
    } finally {
      capturing = false
    }
    if (panel !== source) return null
    val held = MenuHandoff(this, source, snapshot, bounds, source.backdrop)
    retained.add(held)
    panel = null
    return held
  }
  internal var toast by mutableStateOf<String?>(null)
  internal var toastSerial by mutableIntStateOf(0)
  /** 各页的底部抽屉，画在所有页面和悬浮按钮上面、菜单下面。 */
  internal val drawers = mutableStateListOf<@Composable () -> Unit>()
  /** 播放页的画面替屏幕转了四分之一圈时，菜单和提示跟着转：1 顺时针，-1 逆时针。 */
  var turn by mutableIntStateOf(0)

  /** 最近一次手指按下的位置，长按卡片出菜单时用。 */
  internal var touch: Offset? = null
  val open: Boolean
    get() = panel != null

  // 参考 MusicOne MainSourcePlaylistSongMenu.kt 92–118 行及 EntityNavigation.kt 49–50 行。
  // 弹出、保留、返回均绑定同一份背景，不能在入栈后重新猜来源。
  fun samples(backdrop: GlassBackdrop): Boolean =
    panel?.backdrop === backdrop || retained.any { it.backdrop === backdrop }

  internal class Panel(val anchor: Rect?, val backdrop: GlassBackdrop? = null, val content: @Composable ColumnScope.() -> Unit)

  /** 手指所在处，长按卡片出菜单时用。没有就居中。 */
  fun here(): Rect? = touch?.let { Rect(it, 0f) }

  /** [anchor] 是按钮的根坐标范围，菜单从它长出来，也收回到它。 */
  fun menu(title: String?, anchor: Rect, options: List<MenuOption>) {
    panel = Panel(anchor) {
      title?.let {
        Text(it, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold)
      }
      options.forEach { option ->
        val action = option.liveAction?.invoke()
        if (action != null) MenuRow(option.copy(label = action.first), action.second)
        else MenuRow(option) { dismiss(); option.onSelect() }
      }
    }
  }

  /** 不给 [anchor] 时停在屏幕中间。 */
  fun panel(anchor: Rect? = null, backdrop: GlassBackdrop? = null, content: @Composable ColumnScope.() -> Unit) {
    panel = Panel(anchor, backdrop, content)
  }

  fun confirm(title: String, message: String, action: String, destructive: Boolean = false, onConfirm: () -> Unit) =
    panel {
      Text(title, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
      Text(message, Modifier.padding(horizontal = 8.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
        SoftButton("取消", ::dismiss, Modifier.weight(1f))
        if (destructive) DangerButton(action, { dismiss(); onConfirm() }, Modifier.weight(1f))
        else InkButton(action, { dismiss(); onConfirm() }, Modifier.weight(1f))
      }
    }

  fun toast(message: String) {
    toast = message
    toastSerial++
  }

  fun dismiss() {
    panel = null
  }
}

class MenuHandoff internal constructor(
  private val owner: OverlayState,
  internal val source: OverlayState.Panel,
  val image: androidx.compose.ui.graphics.ImageBitmap?,
  val bounds: Rect,
  val backdrop: GlassBackdrop?,
) {
  var surfaceLayer by mutableStateOf<GraphicsLayer?>(null)
    internal set
  var preparing: () -> Boolean = { true }
  fun finish(restore: Boolean) {
    if (owner.retained.remove(this) && restore && !owner.open) owner.panel = source
  }
}

val LocalOverlay = staticCompositionLocalOf<OverlayState> { error("缺少 OverlayHost") }

/** 点击时把自身位置交给回调，供图片查看器从原处展开。 */
fun Modifier.pressableAt(pressedScale: Float = .97f, onClick: (Rect) -> Unit): Modifier = composed {
  val bounds = remember { arrayOf(Rect.Zero) }
  onGloballyPositioned { bounds[0] = it.boundsInRoot() }.pressable(pressedScale = pressedScale) { onClick(bounds[0]) }
}

/** 点击时把控件范围交给回调，供菜单定位。 */
fun Modifier.anchored(onClick: (Rect) -> Unit): Modifier = pressableAt(.94f, onClick)

@Composable
fun OverlayHost(content: @Composable () -> Unit) {
  val state = remember { OverlayState() }
  val backdrop = rememberGlassBackdrop()
  LaunchedEffect(state.toastSerial) {
    if (state.toast != null) {
      delay(2_200)
      state.toast = null
    }
  }
  CompositionLocalProvider(LocalOverlay provides state) {
    Box(Modifier.fillMaxSize().pointerInput(state) {
      awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDownIgnoreConsumed() }?.let { state.touch = it.position } }
    }) {
      val toast = remember { MutableTransitionState(false) }.apply { targetState = state.toast != null }
      Box(Modifier.fillMaxSize().glassBackdrop(backdrop)) {
        content()
        state.drawers.forEach { key(it) { it() } }
      }
      CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        // 保留层只供展开页取景，不遮挡新页面的触摸。
        for (depth in 0..state.retained.size) key(depth) {
          val held = state.retained.getOrNull(depth)
          Box(Modifier.zIndex(if (held == null || held.preparing()) 0f else -1f).turned { state.turn }) {
            PanelLayer(state, held)
          }
        }
        Box(Modifier.turned { state.turn }) {
        AnimatedVisibility(toast, Modifier.align(Alignment.TopCenter),
          enter = fadeIn(motionTween(Pace.TOUCH)) + slideInVertically(motionTween()) { -it },
          exit = fadeOut(motionTween(Pace.TOUCH)) + slideOutVertically(motionTween(Pace.TOUCH)) { -it }) {
          var text by remember { mutableStateOf("") }
          state.toast?.let { text = it }
          Box(Modifier.safeDrawingPadding().padding(top = 12.dp).glass(CircleShape, GlassTone.PANEL)
            .padding(horizontal = 20.dp, vertical = 12.dp)) { Text(text, style = MaterialTheme.typography.bodyMedium) }
        }
      } }
    }
  }
  if (state.open) BackHandler(onBack = state::dismiss)
}

/**
 * 菜单和对话框，照 MusicOne：连字带玻璃一起淡入、朝着按钮的方向长大一点，收起时倒过来；后面不压暗。
 * 没有按钮的对话框停在正中，后面轻轻压暗。菜单里再开下一级时还是这块玻璃，只淡入淡出内容。
 */
@Composable
private fun PanelLayer(state: OverlayState, held: MenuHandoff?) {
  val artwork = remember { mutableStateListOf<MenuArtwork>() }
  val surface = rememberGraphicsLayer()
  // 参考 MusicOne EntityPageHost.kt 41–46 行。返回层单独录制，不引用包含自己在内的整屏背景。
  val live = if (held?.backdrop != null) rememberGraphicsLayer() else null
  if (held != null) androidx.compose.runtime.SideEffect { held.surfaceLayer = live }
  val selected = held?.source ?: state.panel
  val open = selected != null
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val insets = WindowInsets.safeDrawing
  // 这一轮打开期间的来处；下一级面板沿用它。
  var root by remember { mutableStateOf<OverlayState.Panel?>(null) }
  var current by remember { mutableStateOf<OverlayState.Panel?>(null) }
  val fade = remember { Animatable(0f) }
  val grow = remember { Animatable(0f) }
  var pivot by remember { mutableStateOf(TransformOrigin.Center) }
  selected?.let {
    if (root == null) root = it
    current = it
  }
  LaunchedEffect(open) {
    if (open) {
      val from = if (root?.anchor == null) DialogFrom else MenuFrom
      // 首次排好再起步，否则第一帧就跳掉一截。
      if (fade.value == 0f) {
        grow.snapTo(from)
        withFrameNanos { }
      }
      launch { fade.animateTo(1f, motionTween(Pace.MENU_FADE)) }
      grow.animateTo(1f, motionTween(Pace.MENU_GROW))
    } else if (current != null) {
      val shrink = launch { grow.animateTo(if (root?.anchor == null) DialogTo else MenuTo, motionTween(Pace.MENU_SHRINK)) }
      fade.animateTo(0f, motionTween(Pace.MENU_FADE_OUT))
      shrink.join()
      current = null
      root = null
    }
  }
  val base = root ?: return
  var host by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
  Box(Modifier.fillMaxSize().then(if (!open || held != null) Modifier else Modifier.focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, null, onClick = state::dismiss))
    .drawBehind { if (base.anchor == null) drawRect(Color.Black, alpha = DialogDim * fade.value) })
  // 参考 MusicOne SongGlassPopup.kt 35–40 行、AudioQualityButton.kt 238–243 行。
  // 缩放整层，支点在手指按下的屏幕位置。菜单和外置头像共用这一层。
  Box(Modifier.fillMaxSize().graphicsLayer {
    alpha = fade.value
    scaleX = if (MotionPreferences.reduceMotion) 1f else grow.value
    scaleY = scaleX
    transformOrigin = pivot
  }.onGloballyPositioned { host = it }) {
  Layout(content = {
    Box(
      Modifier.onGloballyPositioned {
        if (held == null && selected === state.panel) {
          state.bounds = it.boundsInRoot()
          state.surface = surface
        }
      }.drawWithContent {
        val recording = live ?: surface
        recording.record { this@drawWithContent.drawContent() }
        if (held == null || held.preparing()) drawLayer(recording)
      }.glass(RoundedCornerShape(PanelCorner), GlassTone.PANEL, base.backdrop ?: LocalGlassBackdrop.current)
        .focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, null) {}
    ) {
      AnimatedContent(current ?: base, transitionSpec = {
        (fadeIn(motionTween(Pace.MENU_FADE)) togetherWith fadeOut(motionTween(Pace.MENU_FADE_OUT))) using SizeTransform(true) { _, _ -> motionTween(Pace.MENU_GROW) }
      }, contentAlignment = Alignment.TopStart, label = "panel") { panel ->
        CompositionLocalProvider(LocalMenuArtwork provides artwork) {
          Column(Modifier.width(if (panel.anchor != null) 300.dp else 420.dp).verticalScroll(rememberScrollState()).padding(14.dp), content = panel.content)
        }
      }
    }
  }, modifier = Modifier.fillMaxSize().imePadding()) { measurables, constraints ->
    val gap = with(density) { 12.dp.toPx() }
    val area = Rect(insets.getLeft(density, direction) + gap, insets.getTop(density) + gap,
      constraints.maxWidth - insets.getRight(density, direction) - gap,
      constraints.maxHeight - gap - insets.getBottom(density).coerceAtMost(constraints.maxHeight / 4))
    val anchor = base.anchor?.let { unturned(it, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()), state.turn) }
    val region = anchor?.let { menuRegion(area, it, with(density) { 8.dp.toPx() }) }
    val child = measurables.first().measure(Constraints(maxWidth = area.width.roundToInt().coerceAtLeast(0),
      maxHeight = (region?.bounds ?: area).height.roundToInt().coerceAtLeast(0)))
    val size = Size(child.width.toFloat(), child.height.toFloat())
    val at = if (region != null) menuOffset(area, region, anchor, size)
      else Offset(area.center.x - size.width / 2, area.center.y - size.height / 2)
    layout(constraints.maxWidth, constraints.maxHeight) {
      pivot = panelPivot(anchor, Rect(Offset.Zero, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())))
      child.place(at.x.roundToInt(), at.y.roundToInt())
    }
  }
    MenuArtistArtworkOverlay(artwork, host, held)
  }
}

/** 整层按画面的方向排版：宽高对调，再绕屏幕中心转过去。 */
private fun Modifier.turned(turn: () -> Int): Modifier = layout { measurable, constraints ->
  val now = turn()
  val child = measurable.measure(if (now == 0) constraints else Constraints.fixed(constraints.maxHeight, constraints.maxWidth))
  layout(constraints.maxWidth, constraints.maxHeight) {
    child.placeWithLayer((constraints.maxWidth - child.width) / 2, (constraints.maxHeight - child.height) / 2) { rotationZ = 90f * now }
  }
}

/** 屏幕上的范围换到转过去的那一层里；[room] 是那一层自己的宽高。 */
internal fun unturned(rect: Rect, room: Size, turn: Int): Rect {
  if (turn == 0) return rect
  val center = Offset(room.height / 2, room.width / 2)
  fun map(at: Offset) = (at - center).let { if (turn > 0) Offset(it.y, -it.x) else Offset(-it.y, it.x) } + Offset(room.width / 2, room.height / 2)
  val a = map(rect.topLeft)
  val b = map(rect.bottomRight)
  return Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
}

/** 起步、收起时的大小。菜单和对话框各一组。 */
private const val MenuFrom = .84f
private const val MenuTo = .92f
private const val DialogFrom = .92f
private const val DialogTo = .96f

/** 对话框后面压暗多少，和更新弹窗一样。 */
private const val DialogDim = .48f

val PanelCorner = 28.dp

internal class MenuRegion(val bounds: Rect, val above: Boolean)

/** 菜单放在按钮上方或下方较宽裕的一侧，留出 [gap]，不盖住按钮。 */
internal fun menuRegion(area: Rect, anchor: Rect, gap: Float): MenuRegion {
  val aboveEnd = (anchor.top - gap).coerceIn(area.top, area.bottom)
  val belowStart = (anchor.bottom + gap).coerceIn(area.top, area.bottom)
  val above = aboveEnd - area.top > area.bottom - belowStart
  return MenuRegion(if (above) area.copy(bottom = aboveEnd) else area.copy(top = belowStart), above)
}

/** 往宽的一侧开：按钮在左半边就左对齐，在右半边就右对齐。 */
internal fun menuOffset(area: Rect, region: MenuRegion, anchor: Rect, size: Size): Offset {
  val x = if (anchor.center.x < area.center.x) anchor.left else anchor.right - size.width
  return Offset(x.coerceIn(area.left, (area.right - size.width).coerceAtLeast(area.left)),
    if (region.above) region.bounds.bottom - size.height else region.bounds.top)
}

/** 缩放的中心：按钮在面板的哪个方向就靠哪边；没有按钮就在正中。 */
internal fun panelPivot(anchor: Rect?, panel: Rect): TransformOrigin = if (anchor == null || panel.width <= 0f || panel.height <= 0f) TransformOrigin.Center
  else TransformOrigin(((anchor.center.x - panel.left) / panel.width).coerceIn(0f, 1f), ((anchor.center.y - panel.top) / panel.height).coerceIn(0f, 1f))

@Composable
private fun MenuRow(option: MenuOption, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val color = (if (option.destructive) colors.error else colors.onSurface)
    .copy(alpha = if (option.enabled) 1f else .38f)
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp)
      .pressable(option.enabled, if (option.selected) Role.RadioButton else Role.Button, .98f, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    option.icon?.let { Icon(it, null, Modifier.size(21.dp), tint = color) }
    Column(Modifier.weight(1f)) {
      Text(option.label, color = color, style = MaterialTheme.typography.titleSmall, fontWeight = if (option.selected) FontWeight.Bold else FontWeight.SemiBold)
      option.description?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
    if (option.selected) Icon(Icons.Rounded.Check, "已选中", Modifier.size(20.dp), tint = color)
  }
}

@Composable
private fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Box(modifier.pressable(onClick = onClick).widthIn(min = 80.dp).height(48.dp)
    .background(colors.error, CircleShape), contentAlignment = Alignment.Center) {
    Text(text, color = colors.onError, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  }
}
