package com.biliss.feature.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.biliss.core.bili.live.LiveEmoji
import com.biliss.core.bili.live.LiveEmojiPack
import com.biliss.core.design.ChoiceText
import com.biliss.core.design.CloseWithKeyboard
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.FollowKeyboard
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.KeyboardPanel
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.anchored
import com.biliss.core.design.glass
import com.biliss.core.design.keyboardDock
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberKeyboardSlot
import com.biliss.core.design.userMessage
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import com.biliss.core.playerui.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** 正在写的弹幕。发出去时文字往右飞走，没发成再飞回来。 */
@Stable
internal class LiveSpeech {
  var text by mutableStateOf("")
  var sending by mutableStateOf(false)
    private set
  val leaving = Animatable(0f)

  /** 发成了返回真。 */
  suspend fun send(model: LiveRoomViewModel, onError: (String) -> Unit): Boolean {
    val words = text.trim()
    if (sending || words.isEmpty()) return false
    sending = true
    try {
      coroutineScope {
        val flight = launch { leaving.animateTo(1f, motionTween()) }
        model.sendText(words)
        flight.join()
      }
      text = ""
      leaving.snapTo(0f)
      return true
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      onError(e.userMessage("发送失败"))
      leaving.animateTo(0f, motionTween())
      return false
    } finally {
      sending = false
    }
  }
}

/** 常驻的输入框：一直在那里，点了直接写；表情面板占键盘的位置。 */
@Composable
internal fun LiveInput(model: LiveRoomViewModel, speech: LiveSpeech, modifier: Modifier) {
  val slot = rememberKeyboardSlot()
  val overlay = LocalOverlay.current
  val stack = requireStack()
  val scope = rememberCoroutineScope()
  val keyboard = LocalSoftwareKeyboardController.current
  val state by model.state.collectAsStateWithLifecycle()
  val tint = MaterialTheme.colorScheme.onSurfaceVariant
  val focus = LocalFocusManager.current
  if (slot.open) BackHandler(onBack = slot::hide)
  // 键盘一往下走就退回没在写的样子，写了一半的字留着。
  CloseWithKeyboard(slot, { overlay.open }) { focus.clearFocus() }
  Column(modifier.keyboardDock(slot).fillMaxWidth().glass(RoundedCornerShape(Corner.Field), GlassTone.BAR)) {
    SpeechRow(model, speech, Modifier.fillMaxWidth().height(ControlSize.Normal).padding(start = 20.dp, end = 6.dp), slot::hide) {
      Icon(Icons.Rounded.EmojiEmotions, "表情", Modifier.pressable { if (slot.open) { slot.hide(); keyboard?.show() } else if (stack.requireLogin()) slot.show() }.padding(9.dp).size(22.dp),
        tint = if (slot.open) MaterialTheme.colorScheme.primary else tint)
    }
    KeyboardPanel(slot, Modifier.padding(horizontal = 14.dp)) {
      LiveEmojis(state.packs, Modifier.fillMaxSize()) { emoji -> pickEmoji(emoji, speech, overlay::toast) { scope.launch { it(model) } } }
    }
  }
}

/** 全屏控制栏里的那一格，写的时候控件不自动收起。 */
@Composable
internal fun LiveBarInput(model: LiveRoomViewModel, speech: LiveSpeech, controller: PlayerController) {
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  val ink = MaterialTheme.colorScheme.onSurface
  LaunchedEffect(controller.composing) { if (!controller.composing) focus.clearFocus() }
  if (controller.composing) FollowKeyboard({ overlay.open }) { focus.clearFocus() }
  SpeechRow(model, speech, Modifier.width(280.dp).height(38.dp).onFocusChanged { controller.composing = it.hasFocus }
    .background(ink.copy(alpha = .08f), CircleShape).padding(start = 16.dp, end = 4.dp)) {
    Icon(Icons.Rounded.EmojiEmotions, "表情", Modifier.anchored { at ->
      overlay.panel(at) {
        val state by model.state.collectAsStateWithLifecycle()
        LiveEmojis(state.packs, Modifier.fillMaxWidth().height(300.dp)) { emoji -> pickEmoji(emoji, speech, overlay::toast) { overlay.dismiss(); scope.launch { it(model) } } }
      }
    }.padding(6.dp).size(IconSize.Small), tint = ink)
  }
}

@Composable
private fun SpeechRow(model: LiveRoomViewModel, speech: LiveSpeech, modifier: Modifier, onSent: () -> Unit = {}, tools: @Composable () -> Unit) {
  val overlay = LocalOverlay.current
  val stack = requireStack()
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  val ink = MaterialTheme.colorScheme.onSurface
  val style = MaterialTheme.typography.bodyMedium
  val send = { if (stack.requireLogin()) scope.launch { if (speech.send(model, overlay::toast)) { focus.clearFocus(); onSent() } } }
  // 发完清空时，提示字和发送键都平滑地回去。
  val written by animateFloatAsState(if (speech.text.isBlank()) 0f else 1f, motionTween(Pace.TOUCH), label = "written")
  Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    Box(Modifier.weight(1f).clipToBounds(), contentAlignment = Alignment.CenterStart) {
      BasicTextField(speech.text, { if (!speech.sending) speech.text = it.take(200) }, Modifier.fillMaxWidth().graphicsLayer {
        translationX = size.width * speech.leaving.value
        alpha = 1f - speech.leaving.value
      }, singleLine = true, textStyle = style.copy(color = ink), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions { send() })
      if (speech.text.isEmpty()) Text("和大家聊两句", Modifier.graphicsLayer { alpha = 1f - written }, color = ink.copy(alpha = .55f), style = style, maxLines = 1)
    }
    tools()
    Icon(Icons.AutoMirrored.Rounded.Send, "发送弹幕", Modifier.pressable(speech.text.isNotBlank() && !speech.sending) { send() }.padding(9.dp).size(20.dp).graphicsLayer { alpha = .4f + .6f * written }, tint = ink)
  }
}

/** 普通表情插进文字；房间专属和大表情点一下直接发出。 */
private fun pickEmoji(emoji: LiveEmoji, speech: LiveSpeech, toast: (String) -> Unit, direct: (suspend (LiveRoomViewModel) -> Unit) -> Unit) {
  if (!emoji.available) return toast(emoji.unavailableReason ?: "这个表情暂时用不了")
  if (!emoji.directSend) { speech.text = (speech.text + emoji.inputText).take(200); return }
  direct { model ->
    try {
      model.sendEmoji(emoji)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      toast(e.userMessage("发送失败"))
    }
  }
}

@Composable
private fun LiveEmojis(packs: List<LiveEmojiPack>, modifier: Modifier, onPick: (LiveEmoji) -> Unit) {
  var chosen by remember { mutableIntStateOf(0) }
  if (packs.isEmpty()) return MessagePane("这个直播间没有表情", modifier)
  Column(modifier) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 10.dp), Arrangement.spacedBy(18.dp)) {
      packs.forEachIndexed { index, item -> ChoiceText(item.title ?: "表情", index == chosen) { chosen = index } }
    }
    LazyVerticalGrid(GridCells.Adaptive(54.dp), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
      val emojis = packs.getOrNull(chosen)?.emojis.orEmpty()
      items(emojis.size) { index ->
        val emoji = emojis[index]
        AsyncImage(emoji.imageUrl, emoji.displayName, Modifier.pressable { onPick(emoji) }.graphicsLayer { alpha = if (emoji.available) 1f else .35f }
          .padding(7.dp).size(40.dp), contentScale = ContentScale.Fit)
      }
    }
  }
}

/** 自己刚说的话从右边飞进聊天。 */
@Composable
internal fun Modifier.flyIn(own: Boolean): Modifier {
  val away = remember { Animatable(if (own) 1f else 0f) }
  LaunchedEffect(Unit) { away.animateTo(0f, motionTween()) }
  return graphicsLayer {
    translationX = size.width * away.value
    alpha = 1f - away.value
  }
}
