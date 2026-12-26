package com.biliss.feature.comment

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import com.biliss.core.design.RichText
import com.biliss.core.bili.parseRichText
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliEmotePackage
import com.biliss.core.bili.CommentItem
import com.biliss.core.bili.MentionSuggestion
import com.biliss.core.design.Avatar
import com.biliss.core.design.CloseWithKeyboard
import com.biliss.core.design.Corner
import com.biliss.core.design.GlassTone
import com.biliss.core.design.InkButton
import com.biliss.core.design.KeyboardPanel
import com.biliss.core.design.KeyboardSlot
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.Pill
import com.biliss.core.design.Spinner
import com.biliss.core.design.glass
import com.biliss.core.design.keyboardDock
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberKeyboardSlot
import com.biliss.core.design.sizedImageUrl
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 光标前正在输入的 @ 关键词；没有则为 null。 */
internal fun mentionQuery(text: String, cursor: Int): String? {
  val before = text.take(cursor.coerceIn(0, text.length))
  val at = before.lastIndexOf('@')
  if (at < 0) return null
  return before.substring(at + 1).takeIf { it.length <= 16 && it.none(Char::isWhitespace) }
}

internal fun TextFieldValue.insert(value: String, replaceBefore: Int = 0): TextFieldValue {
  val start = (selection.min - replaceBefore).coerceAtLeast(0)
  val next = text.replaceRange(start, selection.max, value)
  return TextFieldValue(next, TextRange(start + value.length))
}

/**
 * 底下的胶囊原地往上长成多行输入框，跟着键盘升；表情面板占键盘的位置。
 * 内容写在 ViewModel 草稿里，收起来不丢；发送成功后缩回胶囊。
 */
@Composable
internal fun BoxScope.CommentComposer(model: CommentViewModel, root: CommentItem?, bottom: Dp, onResume: () -> Unit) {
  val slot = rememberKeyboardSlot()
  val focus = LocalFocusManager.current
  val emotes by model.emotes.collectAsStateWithLifecycle()
  val open = model.editing
  // 选图片要离开应用一会儿，这期间键盘收下去不算不写了。
  val picking = remember { booleanArrayOf(false) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
    picking[0] = false
    if (uri != null) model.draft = model.draft.copy(image = uri)
  }
  val close = { focus.clearFocus(); slot.hide(); model.editing = false }
  DisposableEffect(model) { onDispose { model.editing = false } }
  LaunchedEffect(open) { if (open) model.loadEmotes() else slot.hide() }
  if (open) {
    BackHandler(onBack = close)
    CloseWithKeyboard(slot, { picking[0] }, onReturn = { model.editing = true }, onClose = close)
    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
  }
  val images = remember(emotes) {
    emotes.flatMap { it.emotes }.filter { it.text.isNotEmpty() && it.url.startsWith("http") }.associate { it.text to it.url }
  }
  val state = model.editor
  fun insert(text: String, replaceBefore: Int = 0) {
    state.edit {
      val start = (selection.min - replaceBefore).coerceAtLeast(0)
      replace(start, selection.max, text)
      selection = TextRange(start + text.length)
    }
  }
  Column(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom).keyboardDock(slot).padding(horizontal = 16.dp)
    .widthIn(max = 520.dp).fillMaxWidth().glass(RoundedCornerShape(Corner.Field), if (open) GlassTone.PANEL else GlassTone.BAR)) {
    AnimatedContent(open, transitionSpec = {
      (fadeIn(motionTween(Pace.TOUCH, 40)) togetherWith fadeOut(motionTween(Pace.TOUCH))) using SizeTransform(true) { _, _ -> motionTween() }
    }, contentAlignment = Alignment.TopStart, label = "composer") { writing ->
      if (writing) Editor(model, images, ::insert, slot, close) { picking[0] = true; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
      else Capsule(model.draft.copy(text = state.text.toString()), root, images, onResume)
    }
    KeyboardPanel(slot, Modifier.padding(horizontal = 14.dp)) { EmotePicker(emotes, Modifier.fillMaxSize()) { insert(it) } }
  }
}

@Composable
private fun Capsule(draft: CommentDraft, root: CommentItem?, images: Map<String, String>, onClick: () -> Unit) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Row(Modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = onClick).padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    val label = draft.text.ifBlank { if (draft.image != null) "[图片]" else if (root != null) "回复 @${root.name}" else "说点什么吧" }
    RichText(remember(label, images) { parseRichText(label, images) }, Modifier.weight(1f), maxLines = 1,
      color = muted, style = MaterialTheme.typography.bodyLarge)
    Icon(Icons.Rounded.EmojiEmotions, null, Modifier.size(22.dp), tint = muted)
  }
}

@Composable
private fun Editor(model: CommentViewModel, images: Map<String, String>, insert: (String, Int) -> Unit, slot: KeyboardSlot, onClose: () -> Unit, onPick: () -> Unit) {
  val overlay = LocalOverlay.current
  val context = LocalContext.current
  val keyboard = LocalSoftwareKeyboardController.current
  val colors = MaterialTheme.colorScheme
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val focus = remember { FocusRequester() }
  val value = model.editor
  val query = mentionQuery(value.text.toString(), value.selection.end)
  LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
  Column(Modifier.fillMaxWidth().heightIn(max = com.biliss.core.design.CommentPanelLimit).animateContentSize(motionTween()).padding(bottom = 6.dp)) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
      (model.draft.parent ?: model.draft.root)?.let {
        Text("回复 @${it.name}", Modifier.padding(start = 20.dp, top = 12.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
      Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
        if (value.text.isEmpty()) Text("说点什么吧", color = colors.onSurfaceVariant.copy(alpha = .7f), style = MaterialTheme.typography.bodyLarge)
        CommentInput(value, images, focus)
      }
      model.draft.image?.let { image ->
        Box(Modifier.padding(start = 20.dp, top = 10.dp).size(76.dp)) {
          AsyncImage(image, "待发送图片", Modifier.matchParentSize().clip(RoundedCornerShape(Corner.Thumb)), contentScale = ContentScale.Crop)
          Icon(Icons.Rounded.Close, "移除图片", Modifier.align(Alignment.TopEnd).pressable { model.draft = model.draft.copy(image = null) }
            .padding(4.dp).background(colors.surface.copy(alpha = .8f), RoundedCornerShape(Corner.Thumb)).padding(3.dp).size(16.dp))
        }
      }
      if (query != null) Box(Modifier.padding(horizontal = 14.dp)) { MentionPicker(query, model) { person, typed -> insert("@${person.name} ", typed.length + 1) } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
      ToolButton(Icons.Rounded.EmojiEmotions, "表情", slot.open) { if (slot.open) keyboard?.show() else slot.show() }
      ToolButton(Icons.Rounded.AlternateEmail, "提到某人", query != null) { insert("@", 0) }
      ToolButton(Icons.Rounded.Image, "添加图片", false) { if (user.vipActive) onPick() else overlay.toast("图片评论仅限大会员") }
      Spacer(Modifier.weight(1f))
      if (model.sending) Spinner(size = 24.dp)
      InkButton(if (model.sending) "发送中" else "发送", {
        model.send(context, onSent = { seen -> onClose(); if (!seen) overlay.toast("回复已发送") }, onError = overlay::toast)
      }, enabled = !model.sending && (value.text.isNotBlank() || model.draft.image != null))
    }
  }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
  Icon(icon, label, Modifier.pressable(onClick = onClick).padding(8.dp).size(25.dp),
    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmotePicker(packages: List<BiliEmotePackage>, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
  if (packages.isEmpty()) {
    Box(modifier, contentAlignment = Alignment.Center) { Spinner() }
    return
  }
  var selected by remember { mutableIntStateOf(0) }
  Column(modifier) {
  LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    itemsIndexed(packages) { index, pack -> Pill(pack.name, index == selected) { selected = index } }
  }
  // 纯文字颜文字没有图片地址，直接显示文字。
  LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.padding(top = 8.dp).weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
    items(packages[selected.coerceIn(packages.indices)].emotes) { emote ->
      Box(Modifier.pressable { onPick(emote.text) }.size(46.dp), contentAlignment = Alignment.Center) {
        if (emote.url.startsWith("http")) AsyncImage(sizedImageUrl(emote.url, 96, 96, crop = false), emote.text, Modifier.size(34.dp))
        else Text(emote.text, maxLines = 1, style = MaterialTheme.typography.labelSmall)
      }
    }
  }
  }
}

@Composable
private fun MentionPicker(query: String, model: CommentViewModel, onPick: (MentionSuggestion, String) -> Unit) {
  var people by remember { mutableStateOf<List<MentionSuggestion>?>(null) }
  LaunchedEffect(query) {
    delay(250)
    people = model.suggestMentions(query)
  }
  Column(Modifier.padding(top = 10.dp)) {
    val found = people
    when {
      found == null -> Spinner(Modifier.padding(12.dp))
      found.isEmpty() -> Text("没有找到用户", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
      else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(found, key = { it.mid }) { person ->
          Column(Modifier.pressable { onPick(person, query) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(person.face, 42.dp)
            Text(person.name, Modifier.padding(top = 4.dp), maxLines = 1, style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}

// 参考老 BiliOne CommentComposer.kt 482–548 行。原文保留给草稿、复制和发送，显示层只占一个全角字。
internal fun commentIcons(text: String, images: Map<String, String>): List<IntRange> {
  if (images.isEmpty() || '[' !in text) return emptyList()
  return Regex("""\[[^\[\]\n]+]""").findAll(text).filter { it.value in images }.map { it.range }.toList()
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CommentInput(state: TextFieldState, images: Map<String, String>, focus: FocusRequester) {
  val colors = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  val density = LocalDensity.current
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val text = state.text.toString()
  val icons = remember(text, images) { commentIcons(text, images) }
  val output = remember(images) {
    OutputTransformation {
      val spans = commentIcons(asCharSequence().toString(), images)
      spans.asReversed().forEach { replace(it.first, it.last + 1, "　") }
      var removed = 0
      for (span in spans) {
        val index = span.first - removed
        addStyle(SpanStyle(color = Color.Transparent), index, index + 1)
        removed += span.last - span.first
      }
    }
  }
  val input = remember(images) {
    InputTransformation {
      if (changes.changeCount == 1 && changes.getRange(0).collapsed) {
        val old = changes.getOriginalRange(0)
        if (old.length == 1) {
          commentIcons(originalText.toString(), images).firstOrNull { old.min in it }?.let {
            replace(it.first, it.last, "")
            selection = TextRange(it.first)
          }
        }
      }
    }
  }
  BasicTextField(
    state = state, modifier = Modifier.fillMaxWidth().focusRequester(focus),
    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
    cursorBrush = SolidColor(colors.primary), scrollState = scroll,
    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
    inputTransformation = input, outputTransformation = output,
    onTextLayout = { layout = it() },
    decorator = { field ->
      Box(Modifier.clipToBounds()) {
        field()
        var removed = 0
        for (span in icons) {
          val index = span.first - removed
          removed += span.last - span.first
          val result = layout ?: continue
          if (index >= result.layoutInput.text.length) continue
          val bounds = result.getBoundingBox(index)
          val size = minOf(bounds.width, bounds.height)
          val token = text.substring(span)
          AsyncImage(images[token], token, Modifier.offset {
            IntOffset(bounds.left.roundToInt(), (bounds.center.y - size / 2).roundToInt() - scroll.value)
          }.size(with(density) { size.toDp() }), contentScale = ContentScale.Fit)
        }
      }
    }
  )
}
