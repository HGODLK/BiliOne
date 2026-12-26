package com.biliss.core.playerui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.DeviceStatus
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.aboveKeyboard
import com.biliss.core.design.anchored
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween

/** 播放器上的一块玻璃。盖住的地方点了不算点画面。 */
@Composable
internal fun Modifier.playerGlass(shape: Shape): Modifier =
  pointerInput(Unit) { detectTapGestures { } }.glass(shape, GlassTone.MEDIA)

/** 悬浮在画面上的圆按钮。玻璃画在点击之内，不能再拦一次触摸，否则点不动。 */
@Composable
internal fun PlayerGlassButton(icon: ImageVector, description: String, size: Dp, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
  Box(modifier.pressable(pressedScale = .9f, onLongClick = onLongClick, onClick = onClick).size(size).glass(CircleShape, GlassTone.MEDIA), contentAlignment = Alignment.Center) {
    SwapIcon(icon, description, Modifier.size(size * .5f), MaterialTheme.colorScheme.onSurface)
  }
}

internal fun PlayerController.controlEdge(expanded: Boolean): Dp = if (expanded) 22.dp else if (roomy(false)) Gap.M else Gap.S
internal fun PlayerController.controlHeight(expanded: Boolean): Dp = if (expanded || roomy(false)) 44.dp else ControlSize.Small

/** 标题和返回键的位置在上，右边是“更多”（[extras] 有内容才有），一整条控制栏在下，点播、番剧、直播共用。深浅跟着主题走，画面本身不压暗。 */
@Composable
fun BoxScope.ControlFrame(
  controller: PlayerController,
  title: String,
  extras: List<MenuOption> = emptyList(),
  bottom: @Composable ColumnScope.() -> Unit,
) {
  val fullscreen = controller.expandedHere()
  val roomy = controller.roomyHere()
  val edge = controller.controlEdge(fullscreen)
  val cutout = controller.controlCutout(fullscreen)
  val height = controller.controlHeight(fullscreen)
  val overlay = LocalOverlay.current
  Row(Modifier.fillMaxWidth().padding(start = edge + cutout.left, end = edge + cutout.right, top = edge + cutout.top, bottom = edge), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Spacer(Modifier.size(height))
    if (fullscreen) Box(Modifier.weight(1f)) {
      Box(Modifier.morph("title").height(height).playerGlass(CircleShape).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    } else Spacer(Modifier.weight(1f))
    // 时间、网络、电量只是几个小字，直接写在画面上，深浅随那一角的明暗。
    if (fullscreen && roomy && controller.settings.showPlaybackDeviceStatus)
      DeviceStatus(Modifier.morph("status").padding(horizontal = 4.dp), animateColorAsState(if (controller.cornerLight > .58f) Color.Black.copy(alpha = .8f) else Color.White, motionTween(), label = "status").value)
    if (extras.isNotEmpty()) Box(Modifier.morph("extras").anchored { at -> controller.touch(); overlay.menu(null, at, extras) }.size(height).glass(CircleShape, GlassTone.MEDIA), contentAlignment = Alignment.Center) {
      Icon(Icons.Rounded.MoreVert, "更多", Modifier.size(height * .5f), tint = MaterialTheme.colorScheme.onSurface)
    }
  }
  Box(Modifier.align(Alignment.BottomCenter).aboveKeyboard().padding(start = edge + cutout.left, end = edge + cutout.right, top = edge, bottom = edge + cutout.bottom).fillMaxWidth()) {
    // 底板和上面的按钮分开走：底板变宽变高，按钮只挪位置。
    Box(Modifier.matchParentSize().controlBar(controller))
    Column(Modifier.fillMaxWidth().padding(horizontal = if (fullscreen || roomy) 10.dp else 4.dp, vertical = if (fullscreen || roomy) 4.dp else 0.dp), content = bottom)
  }
}

/** 窗口里窄的是胶囊，别处是圆角；进出全屏的路上从一种走到另一种。 */
internal class BarShape(private val controller: PlayerController) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val full = with(density) { Corner.Feature.toPx() }
    val round = size.minDimension / 2
    val inline = if (controller.roomy(false)) full else round
    val p = if (controller.changing) controller.fullscreen.value else if (controller.screen.expanded) 1f else 0f
    return Outline.Rounded(RoundRect(Rect(Offset.Zero, size), CornerRadius(minOf(motionLerp(inline, full, p), round))))
  }
}

/** 控制栏占去的高度，这一块不当成下拉返回。 */
internal fun controlBarHeight(roomy: Boolean): Float = if (roomy) 112f else 56f

internal data class ControlCutout(val left: Dp, val top: Dp, val right: Dp, val bottom: Dp)

@Composable
internal fun PlayerController.controlCutout(full: Boolean): ControlCutout = with(LocalDensity.current) {
  // 窗口态已由播放器外框避让，全屏时扣除控件原本就有的边距。
  if (!full) return@with ControlCutout(0.dp, 0.dp, 0.dp, 0.dp)
  val safe = safeArea.rotated(screen.turn)
  val edge = controlEdge(true).toPx()
  fun inset(value: Float) = maxOf(value, safe.cornerInset - edge).toDp()
  ControlCutout(inset(safe.left), inset(safe.top), inset(safe.right), inset(safe.bottom))
}
