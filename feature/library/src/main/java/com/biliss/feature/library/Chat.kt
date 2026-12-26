package com.biliss.feature.library

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.cardAnchors
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountMessage
import com.biliss.core.bili.parseRichText
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.CloseWithKeyboard
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.InputField
import com.biliss.core.design.KeyboardPanel
import com.biliss.core.design.KeyboardSlot
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PageEdge
import com.biliss.core.design.RichText
import com.biliss.core.design.Sinking
import com.biliss.core.design.ViewerImage
import com.biliss.core.design.ViewerThumb
import com.biliss.core.design.ViewerThumbs
import com.biliss.core.design.cardPress
import com.biliss.core.design.formatPublished
import com.biliss.core.design.glass
import com.biliss.core.design.keyboardDock
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberKeyboardSlot
import com.biliss.core.design.riseWith
import com.biliss.core.design.sortable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.appears
import com.biliss.core.motion.contentReveal
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.pageReveal
import com.biliss.core.navigation.FlyingPlaylistArtwork
import com.biliss.core.navigation.PageBarHeight
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pageBottom
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSharedArtwork
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.sharedArtworkTarget
import com.biliss.feature.comment.EmotePicker
import kotlinx.coroutines.launch

/** 手机上整页的聊天；平板从个人空间点私信，直接进两栏并选中这个人。 */
@Composable
fun ChatPage(route: Route.Chat) {
  if (twoColumns()) return MessagesPage(route)
  val model = viewModel { ChatViewModel(route) }
  val slot = rememberKeyboardSlot()
  // 仅从个人主页进入时共享头像，私信列表从整行展开。
  val art = rememberSharedArtwork()
  val round = with(LocalDensity.current) { (AvatarSize.Row / 2).toPx() }
  PageScaffold("", early = true, heading = { ChatHeader(route, Modifier.weight(1f), if (route.fromSession) Modifier else Modifier.sharedArtworkTarget(art, round), Modifier) },
    overlay = {
      if (!route.fromSession) FlyingPlaylistArtwork(art, route.face, 160, 160)
      ChatInput(model, slot, Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp))
    }) { padding ->
    // 顶上是对方的头像和名字，不垫玻璃，聊天从它下面开始。
    ChatList(route, model, slot, Modifier.padding(top = padding.calculateTopPadding()), PaddingValues(horizontal = 16.dp))
  }
}

/** 对方的头像和名字，点进个人空间。 */
@Composable
private fun ChatHeader(route: Route.Chat, modifier: Modifier, face: Modifier, name: Modifier) {
  val stack = requireStack()
  val key = rememberSourceKey("chat", route.mid.toString())
  Row(modifier.pressable(pressedScale = .98f) { stack.open(Route.Space(route.mid, route.name, route.face), key) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Avatar(route.face, AvatarSize.Row, face.pageSource(key, with(LocalDensity.current) { (AvatarSize.Row / 2).toPx() }))
    Text(route.name.ifBlank { "私信" }, name.then(cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.titleMedium.fontSize)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** 平板右栏。换人时只换这一栏，草稿按人留着。 */
@Composable
internal fun ChatColumn(route: Route.Chat, padding: PaddingValues, visible: () -> Boolean, onNewest: (AccountMessage) -> Unit) = key(route.mid) {
  val model = viewModel(key = "chat/${route.mid}") { ChatViewModel(route) }
  val slot = rememberKeyboardSlot()
  val moved = remember { Animatable(0f) }
  LaunchedEffect(Unit) { moved.animateTo(1f, motionTween()) }
  Box(Modifier.fillMaxSize()) {
    ChatList(route, model, slot, Modifier.padding(top = padding.calculateTopPadding()).pageReveal { moved.value }, PaddingValues(end = PageEdge), onNewest)
    val top = padding.calculateTopPadding() - PageBarHeight
    Box(Modifier.padding(top = top).height(PageBarHeight), contentAlignment = Alignment.CenterStart) {
      ChatHeader(route, Modifier, Modifier, Modifier.pageReveal { contentReveal(moved.value) })
    }
    ChatInput(model, slot, Modifier.align(Alignment.BottomCenter).padding(end = PageEdge), visible())
  }
}

@Composable
private fun ChatList(route: Route.Chat, model: ChatViewModel, slot: KeyboardSlot, modifier: Modifier, sides: PaddingValues, onNewest: (AccountMessage) -> Unit = {}) {
  val state by model.messages.state.collectAsStateWithLifecycle()
  val list = rememberLazyListState()
  val newest = state.items.firstOrNull()
  val arrived by rememberUpdatedState(onNewest)
  val owner = LocalLifecycleOwner.current
  LaunchedEffect(owner, model) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.follow() } }
  var last by remember { mutableStateOf<Long?>(null) }
  LaunchedEffect(newest?.messageKey) {
    if (newest == null) return@LaunchedEffect
    model.markRead()
    arrived(newest)
    if (last != null && last != newest.messageKey && list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0)
    last = newest.messageKey
  }
  LaunchedEffect(list.canScrollForward, state.items.size) { if (!list.canScrollForward && state.items.isNotEmpty()) model.messages.loadMore() }
  Box(modifier.fillMaxSize().clipToBounds()) {
    when {
      state.items.isEmpty() && state.error != null -> MessagePane(state.error.orEmpty(), Modifier.fillMaxSize()) { model.messages.refresh() }
      state.items.isEmpty() && !state.end -> LoadingPane(Modifier.fillMaxSize())
      state.items.isEmpty() -> MessagePane("还没有聊过，打个招呼吧", Modifier.fillMaxSize())
      else -> Bubbles(route, state.items, model, slot, list, sides)
    }
  }
}

@Composable
private fun Bubbles(route: Route.Chat, items: List<AccountMessage>, model: ChatViewModel, slot: KeyboardSlot, list: LazyListState, sides: PaddingValues) {
  val direction = LocalLayoutDirection.current
  val bottom = pageBottom() + ControlSize.Normal + Gap.M
  LazyColumn(Modifier.fillMaxSize().riseWith(slot).appears(), list, PaddingValues(sides.calculateLeftPadding(direction), 0.dp, sides.calculateRightPadding(direction), bottom), reverseLayout = true) {
    itemsIndexed(items, key = { _, message -> message.messageKey }) { index, message ->
      val older = items.getOrNull(index + 1)
      val newer = items.getOrNull(index - 1)
      // 间隔超过十分钟才标一次时间；连着发的几条只在最后一条旁边放头像。
      val dated = older == null || message.time - older.time > 600
      val tail = newer == null || newer.isOutgoing != message.isOutgoing || newer.isPrivateNotice || newer.time - message.time > 600
      Column(sortable().fillMaxWidth().padding(top = if (dated) 18.dp else if (older?.isOutgoing != message.isOutgoing) 12.dp else 4.dp)) {
        if (dated) Text(formatPublished(message.time), Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        Bubble(route, message, tail, model)
      }
    }
  }
}

@Composable
private fun Bubble(route: Route.Chat, message: AccountMessage, tail: Boolean, model: ChatViewModel) {
  val colors = MaterialTheme.colorScheme
  val overlay = LocalOverlay.current
  val stack = requireStack()
  if (message.isPrivateNotice) {
    Text(message.content, Modifier.fillMaxWidth().padding(horizontal = 24.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    return
  }
  val mine = message.isOutgoing
  // 靠近发送者一侧的下角收紧，一眼分出左右。
  val shape = RoundedCornerShape(Corner.Feature, Corner.Feature, if (mine && tail) Corner.Tag else Corner.Feature, if (!mine && tail) Corner.Tag else Corner.Feature)
  val withdraw: (() -> Unit)? = if (!mine) null else {
    { overlay.confirm("撤回这条消息？", "对方会看到你撤回了一条消息。", "撤回") { model.viewModelScope.attempt(overlay) { model.withdraw(message) } } }
  }
  val link = rememberLinkCard(message, "chat-link")
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.S, if (mine) Alignment.End else Alignment.Start), Alignment.Bottom) {
    if (!mine) {
      val key = rememberSourceKey("chat-face", message.messageKey.toString())
      if (tail) Avatar(route.face, AvatarSize.Card, Modifier.pressable { stack.open(Route.Space(route.mid, route.name, route.face), key) }.pageSource(key, with(LocalDensity.current) { (AvatarSize.Card / 2).toPx() }))
      else Spacer(Modifier.width(AvatarSize.Card))
    }
    Column(Modifier.weight(1f, fill = false).widthIn(max = 460.dp).padding(start = if (mine) 48.dp else 0.dp, end = if (mine) 0.dp else 38.dp), Arrangement.spacedBy(4.dp), if (mine) Alignment.End else Alignment.Start) {
      if (message.messageType == 2 && message.coverUrl.isNotBlank()) {
        val ratio = if (message.mediaWidth > 0 && message.mediaHeight > 0) (message.mediaWidth / message.mediaHeight.toFloat()).coerceIn(.5f, 2.2f) else 1f
        val images = remember(message.coverUrl) { listOf(ViewerImage(message.coverUrl, message.mediaWidth, message.mediaHeight)) }
        ViewerThumb(images, 0, remember(message.messageKey) { ViewerThumbs() }, Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(ratio), Corner.Feature)
        return@Column
      }
      // 分享的作品自己就是一张卡，不再套灰气泡。
      link?.Show(Modifier.fillMaxWidth(), withdraw)
      // 普通文字和图片没有标题，解析时填的是占位的名字。
      val title = message.subjectTitle.takeIf { link == null && message.messageType > 2 && it != "私信" }.orEmpty()
      val words = message.content.takeIf { it.isNotBlank() && (link == null || it != message.subjectTitle) }.orEmpty()
      if (words.isNotBlank() || title.isNotBlank()) Column(Modifier.cardPress({}, withdraw)
        .background(if (mine) colors.onSurface.copy(alpha = .13f) else colors.onSurface.copy(alpha = .06f), shape).padding(horizontal = 15.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp)) {
        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (words.isNotBlank() && words != message.subjectTitle) RichText(remember(words) { parseRichText(words) }, style = MaterialTheme.typography.bodyLarge)
      }
    }
  }
}

/** 常驻的输入框：图片、表情和文字。键盘一收就退回没在写的样子，草稿留着。 */
@Composable
private fun ChatInput(model: ChatViewModel, slot: KeyboardSlot, modifier: Modifier, visible: Boolean = true) {
  val overlay = LocalOverlay.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val colors = MaterialTheme.colorScheme
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  val emotes by model.emotes.collectAsStateWithLifecycle()
  var busy by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  fun run(block: suspend () -> Unit) {
    if (busy) return
    busy = true
    scope.attempt(overlay, block).invokeOnCompletion { busy = false }
  }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
    picking = false
    uri?.let { run { model.sendImage(context.applicationContext, it) } }
  }
  val send = {
    if (model.draft.isNotBlank()) run {
      model.send(model.draft.trim())
      model.draft = ""
      slot.hide()
      focus.clearFocus()
    }
  }
  if (slot.open) BackHandler(onBack = slot::hide)
  CloseWithKeyboard(slot, { picking || overlay.open }) { focus.clearFocus() }
  LaunchedEffect(slot.open) { if (slot.open) model.loadEmotes() }
  val ready by animateFloatAsState(if (model.draft.isBlank()) 0f else 1f, motionTween(Pace.TOUCH), label = "ready")
  // 底栏那条小视频停在它上面，这里不用再让。
  Sinking(visible, modifier) {
    Column(Modifier.padding(bottom = pageBottom()).keyboardDock(slot).fillMaxWidth().glass(RoundedCornerShape(Corner.Field), GlassTone.BAR)) {
      Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Image, "发图片", Modifier.pressable { picking = true; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(9.dp).size(IconSize.Normal), tint = colors.onSurfaceVariant)
        InputField(model.draft, { model.draft = it.take(500) }, "发消息", Modifier.weight(1f), imeAction = ImeAction.Send, onSubmit = send, plain = true)
        Icon(Icons.Rounded.EmojiEmotions, "表情", Modifier.pressable { if (slot.open) { slot.hide(); keyboard?.show() } else slot.show() }.padding(9.dp).size(IconSize.Normal), tint = if (slot.open) colors.primary else colors.onSurfaceVariant)
        Box(Modifier.pressable(enabled = model.draft.isNotBlank() && !busy, onClick = send).size(38.dp).background(colors.onSurface.copy(alpha = .08f + .92f * ready), CircleShape), contentAlignment = Alignment.Center) {
          Icon(Icons.AutoMirrored.Rounded.Send, "发送", Modifier.size(IconSize.Small), tint = lerp(colors.onSurfaceVariant, colors.surface, ready))
        }
      }
      KeyboardPanel(slot, Modifier.padding(horizontal = 14.dp)) { EmotePicker(emotes, Modifier.fillMaxSize()) { model.draft = (model.draft + it).take(500) } }
    }
  }
}
