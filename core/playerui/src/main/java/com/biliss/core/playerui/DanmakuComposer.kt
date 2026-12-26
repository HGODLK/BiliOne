package com.biliss.core.playerui

import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliDanmakuApi
import com.biliss.core.bili.DANMAKU_COLORFUL_NONE
import com.biliss.core.bili.DANMAKU_COLORFUL_VIP_GRADIENT
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.design.Choices
import com.biliss.core.design.ControlSize
import com.biliss.core.design.FollowKeyboard
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.anchored
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.userMessage
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import com.biliss.core.settings.SettingsStore
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class Placement(val label: String, val type: Int) { SCROLL("滚动", 1), TOP("顶部", 5), BOTTOM("底部", 4) }

/** 发弹幕的输入框：平时是一颗按钮，点开往左铺满这一行，收起来草稿还在。 */
@Stable
class DanmakuComposer internal constructor(private val controller: PlayerController, private val session: VodDanmaku) {
  internal var text by mutableStateOf("")
  internal var placement by mutableStateOf(Placement.SCROLL)
  internal var size by mutableIntStateOf(25)
  internal var sending by mutableStateOf(false)
    private set
  /** 展开到几分。 */
  internal val spread = Animatable(0f)
  /** 发出去的文字往右滑走多远。 */
  internal val leaving = Animatable(0f)

  /** 发出去的字等输入框完全收好再清掉，收的路上一切保持原样。 */
  private var sent = false
  internal val present by derivedStateOf { controller.composing || spread.value > 0f }

  internal suspend fun follow(open: Boolean) {
    if (open) tidy()
    spread.animateTo(if (open) 1f else 0f, motionTween())
    if (!open) tidy()
  }

  private suspend fun tidy() {
    if (!sent) return
    sent = false
    text = ""
    leaving.snapTo(0f)
  }

  internal suspend fun send(color: Int, colorful: Int, onError: (String) -> Unit) {
    val identity = session.identity ?: return
    val words = text.trim()
    if (sending || sent || words.isEmpty()) return
    sending = true
    val player = controller.engine.player
    val position = player.currentPosition
    try {
      kotlinx.coroutines.coroutineScope {
        val flight = launch { leaving.animateTo(1f, motionTween()) }
        withContext(Dispatchers.IO) {
          BiliDanmakuApi.sendDanmakuAuthenticated(identity.cid, identity.aid, identity.bvid, words, position, color, placement.type, size, colorful)
        }
        flight.join()
      }
      sent = true
      controller.composing = false
      controller.danmakuOn = true
      val own = DanmakuItem(position, placement.type, size, color, words, isLocal = true, colorful = colorful)
      sending = false
      if (player.isPlaying) session.window?.addLocal(own.copy(timeMs = player.currentPosition + 200))
      else {
        // 画面停着也要看它飞过去；飞完再归到时间轴上，免得接着放时又飞一遍。
        session.state.flyAcross(own)
        while (player.currentPosition in position - 1_000..position + 10_000) delay(500)
        if (session.identity == identity) session.window?.addLocal(own)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!sending) return
      onError(e.userMessage("弹幕发送失败"))
      leaving.animateTo(0f, motionTween())
    } finally {
      sending = false
    }
  }
}

/** 输入框所在的那一行。标签行和控制栏各有一份，展开时按自己这行量。 */
internal class ComposerRow {
  var place: LayoutCoordinates? = null
}

@Composable
internal fun rememberDanmakuComposer(controller: PlayerController, session: VodDanmaku): DanmakuComposer {
  val composer = remember(controller, session) { DanmakuComposer(controller, session) }
  LaunchedEffect(composer, controller.composing) { composer.follow(controller.composing) }
  return composer
}

/** 播放页正文顶上的一行：左边标签，右边发弹幕；输入框展开时标签让开。[menus] 为空时没有发弹幕。 */
@Composable
fun DanmakuTabRow(menus: PlayerMenus?, modifier: Modifier = Modifier, tabs: (@Composable () -> Unit)? = null) {
  val composer = menus?.composer
  val row = remember { ComposerRow() }
  // 没有标签的页面（番剧竖屏）整行都是输入框，不空着半边。
  if (tabs == null) {
    if (menus != null) BoxWithConstraints(modifier.fillMaxWidth().onPlaced { row.place = it }) {
      val whole = maxWidth
      DanmakuField(menus, row, "发一条弹幕", whole, ControlSize.Normal, Modifier.glass(CircleShape, GlassTone.BAR), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), Alignment.CenterStart)
    }
    return
  }
  Row(modifier.fillMaxWidth().onPlaced { row.place = it }, Arrangement.spacedBy(Gap.S), Alignment.CenterVertically) {
    Box(Modifier.weight(1f).yieldTo(composer)) { tabs() }
    if (menus != null) Box(Modifier.zIndex(1f)) {
      DanmakuField(menus, row, "发弹幕", 88.dp, ControlSize.Normal, Modifier.glass(CircleShape, GlassTone.BAR), MaterialTheme.colorScheme.onSurface)
    }
  }
}

/** 输入框展开时让出位置。 */
@Composable
internal fun Modifier.yieldTo(composer: DanmakuComposer?): Modifier =
  if (composer == null) this else graphicsLayer { alpha = (1f - composer.spread.value * 2f).coerceIn(0f, 1f) }

/** [slot] 是收起时占的宽度；展开后盖住整行，但不推动旁边的东西。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DanmakuField(menus: PlayerMenus, row: ComposerRow, label: String, slot: Dp, height: Dp, surface: Modifier, ink: Color, side: Alignment = Alignment.Center) {
  val composer = menus.composer
  val controller = menus.controller
  val open = controller.composing
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val settings = LocalAppSettings.current
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val gradient = settings.danmakuColorful == DANMAKU_COLORFUL_VIP_GRADIENT && user.vipActive
  val focus = remember { FocusRequester() }
  val style = MaterialTheme.typography.bodyMedium
  fun send() {
    scope.launch { composer.send(settings.danmakuColor, if (gradient) DANMAKU_COLORFUL_VIP_GRADIENT else DANMAKU_COLORFUL_NONE, overlay::toast) }
  }
  Box(Modifier.spread(composer, row, slot, height).then(surface).then(if (open) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier.pressable(pressedScale = .97f, onClick = menus::sendDanmaku))) {
    Text(label, Modifier.align(side).padding(horizontal = if (side == Alignment.Center) 0.dp else 18.dp).graphicsLayer { alpha = (1f - composer.spread.value * 3f).coerceIn(0f, 1f) }, color = ink,
      style = MaterialTheme.typography.titleSmall, maxLines = 1)
    if (!composer.present) return@Box
    // 键盘被样式面板挤下去的不算收起。
    FollowKeyboard({ overlay.open }, onReturn = { controller.composing = true }) { controller.composing = false }
    val focused = LocalFocusManager.current
    LaunchedEffect(open) { if (open) runCatching { focus.requestFocus() } else focused.clearFocus() }
    val ready by animateFloatAsState(if (composer.text.isBlank()) .4f else 1f, motionTween(Pace.TOUCH), label = "send")
    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp).graphicsLayer { alpha = ((composer.spread.value - .4f) / .5f).coerceIn(0f, 1f) },
      Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
      Box(Modifier.anchored { at -> overlay.panel(at) { DanmakuLookPanel(composer) } }.size(36.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Palette, "位置、字号和颜色", Modifier.size(IconSize.Normal), tint = ink)
      }
      Box(Modifier.weight(1f).clipToBounds(), contentAlignment = Alignment.CenterStart) {
        BasicTextField(composer.text, { if (!composer.sending) composer.text = it.take(100) }, Modifier.fillMaxWidth().focusRequester(focus).graphicsLayer {
          translationX = size.width * composer.leaving.value
          alpha = 1f - composer.leaving.value
        }, singleLine = true, textStyle = style.copy(color = ink), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions { send() })
        if (composer.text.isEmpty()) Text("发个友善的弹幕见证当下", color = ink.copy(alpha = .55f), style = style, maxLines = 1)
      }
      Box(Modifier.pressable(composer.text.isNotBlank() && !composer.sending, onClick = ::send).size(36.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Rounded.Send, "发送弹幕", Modifier.size(IconSize.Normal).graphicsLayer { alpha = ready }, tint = ink)
      }
    }
  }
}

/** 占的位置始终是 [slot] 宽，画出来的随展开进度盖到整行。 */
private fun Modifier.spread(composer: DanmakuComposer, line: ComposerRow, slot: Dp, height: Dp) = layout { measurable, _ ->
  val width = slot.roundToPx()
  val tall = height.roundToPx()
  val part = composer.spread.value
  val row = line.place?.takeIf { it.isAttached && part > 0f }
  val child = measurable.measure(Constraints.fixed(motionLerp(width.toFloat(), (row?.size?.width ?: width).toFloat(), part).roundToInt(), tall))
  layout(width, tall) {
    val left = if (row == null) 0f else coordinates?.let { row.localPositionOf(it, Offset.Zero).x } ?: 0f
    child.place((-left * part).roundToInt(), 0)
  }
}

@Composable
private fun DanmakuLookPanel(composer: DanmakuComposer) {
  val store = SettingsStore.get(LocalContext.current)
  val settings = LocalAppSettings.current
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val gradient = settings.danmakuColorful == DANMAKU_COLORFUL_VIP_GRADIENT && user.vipActive
  Label("位置")
  Choices(Placement.entries, composer.placement, { composer.placement = it }, Modifier.padding(horizontal = 8.dp)) { it.label }
  Label("字号")
  Choices(listOf(18, 25), composer.size, { composer.size = it }, Modifier.padding(horizontal = 8.dp)) { if (it == 18) "小" else "标准" }
  Label("颜色")
  ColorGrid(settings.danmakuColor.takeUnless { gradient }, user.vipActive, gradient,
    onColor = { color -> store.update { it.copy(danmakuColor = color, danmakuColorful = DANMAKU_COLORFUL_NONE) } },
    onGradient = { store.update { it.copy(danmakuColorful = DANMAKU_COLORFUL_VIP_GRADIENT) } })
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(start = 10.dp, top = 12.dp, bottom = 8.dp),
  color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
