package com.biliss.feature.live

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.cardAnchors
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.live.FanMedalBadge
import com.biliss.core.bili.live.LiveChatContent
import com.biliss.core.bili.live.LiveChatMessage
import com.biliss.core.bili.live.LiveConnectionState
import com.biliss.core.bili.live.LiveRankUser
import com.biliss.core.bili.parseRichText
import com.biliss.core.design.Avatar
import com.biliss.core.design.ChoiceText
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassScene
import com.biliss.core.design.GlassTone
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PanesState
import com.biliss.core.design.Pill
import com.biliss.core.design.RichText
import com.biliss.core.design.SegmentStage
import com.biliss.core.design.Sinking
import com.biliss.core.design.SliderRow
import com.biliss.core.design.formatCount
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.settings.SettingsStore
import kotlinx.coroutines.launch

/** 聊天列表位置和标签页；[follow] 为真时新消息自动滚到底。 */
@Stable
internal class LiveChatState(val pager: PanesState, val list: LazyListState, val rank: LazyListState, private val pages: androidx.compose.runtime.MutableIntState) {
  var wide = false
  /** 正在写的话，聊天和全屏控制栏共用一份。 */
  val speech = LiveSpeech()
  /** 已经露过面的消息，自己说的话只飞进来一次。 */
  val greeted = HashSet<String>()
  var follow by mutableStateOf(true)
  var count: Int
    get() = pages.intValue
    set(value) { if (pages.intValue != value) pages.intValue = value }

  /** 聊天从底部往上长，下拉始终是翻历史，不能当成返回手势。 */
  fun canPull(intro: LazyGridState): Boolean = if (wide) !intro.canScrollBackward else when (pager.current) {
    1 -> !rank.canScrollBackward
    2 -> !intro.canScrollBackward
    else -> false
  }
}

@Composable
internal fun rememberLiveChatState(): LiveChatState {
  val pages = remember { mutableIntStateOf(3) }
  val pager = rememberPanes { pages.intValue }
  val list = rememberLazyListState()
  val rank = rememberLazyListState()
  return remember { LiveChatState(pager, list, rank, pages) }
}

@Composable
internal fun LiveChat(model: LiveRoomViewModel, state: LiveRoomState, chat: LiveChatState, padding: PaddingValues) {
  val messages by model.messages.collectAsStateWithLifecycle()
  val shown = remember(messages) { messages.asReversed() }
  // 从别的页面回来时，已经在列表里的话不再飞一遍。
  remember(chat) { chat.greeted.addAll(messages.map { it.stableId }) }
  val overlay = LocalOverlay.current
  val stack = requireStack()
  val scope = rememberCoroutineScope()
  val direction = LocalLayoutDirection.current
  val colors = MaterialTheme.colorScheme
  LaunchedEffect(chat.list) {
    snapshotFlow { chat.list.isScrollInProgress to chat.list.firstVisibleItemIndex }.collect { (moving, index) -> if (moving) chat.follow = index == 0 }
  }
  LaunchedEffect(shown.firstOrNull()?.stableId) { if (chat.follow) chat.list.requestScrollToItem(0) }
  Column(Modifier.fillMaxSize().padding(padding.calculateStartPadding(direction), 0.dp, padding.calculateEndPadding(direction), padding.calculateBottomPadding())) {
    GlassScene(Modifier.weight(1f).fillMaxWidth(), under = LocalGlassBackdrop.current, over = {
      Sinking(!chat.follow, Modifier.align(Alignment.BottomCenter).padding(bottom = Gap.M)) {
        Text("回到最新", Modifier.pressable { chat.follow = true; scope.launch { chat.list.animateScrollToItem(0) } }.glass(CircleShape, GlassTone.BAR)
          .padding(horizontal = 18.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
      }
    }) {
      LazyColumn(Modifier.fillMaxSize(), chat.list, PaddingValues(top = padding.calculateTopPadding(), bottom = Gap.M), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom)) {
        items(shown, key = { it.stableId }, contentType = { it.content::class }) { Box(Modifier.flyIn(it.uid != null && it.uid == AccountCenter.mid && chat.greeted.add(it.stableId))) { ChatRow(it) } }
        if (messages.isEmpty()) item(key = "hint") {
          Text(modifier = Modifier.appears(), text = when (state.connection) {
            LiveConnectionState.CONNECTED -> "已进入聊天，等大家说话"
            LiveConnectionState.CONNECTING, LiveConnectionState.RETRYING -> "正在进入聊天"
            LiveConnectionState.DISCONNECTED -> "聊天还没连上"
          }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    LiveInput(model, chat.speech, Modifier.fillMaxWidth())
  }
}

@Composable
private fun ChatRow(message: LiveChatMessage) {
  val colors = MaterialTheme.colorScheme
  val content = message.content
  if (content is LiveChatContent.System) {
    Text(content.text, color = colors.onSurfaceVariant.copy(alpha = .8f), style = MaterialTheme.typography.bodySmall)
    return
  }
  val stack = requireStack()
  val key = rememberSourceKey("live-chat", message.stableId)
  val open = { message.uid?.takeIf { it > 0 }?.let { stack.open(Route.Space(it, message.uname.orEmpty(), message.faceUrl.orEmpty()), key) }; Unit }
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    Avatar(message.faceUrl, 28.dp, Modifier.pressable(onClick = open).pageSource(key, with(LocalDensity.current) { 14.dp.toPx() }))
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(message.uname ?: "观众", Modifier.weight(1f, false).then(cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.labelMedium.fontSize)), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        message.fanMedal?.let { Medal(it) }
      }
      when (content) {
        is LiveChatContent.Text -> RichText(remember(content) { parseRichText(content.text, content.emotes) }, style = MaterialTheme.typography.bodyMedium)
        is LiveChatContent.Emoji -> AsyncImage(content.imageUrl, content.displayName, Modifier.height(if (content.isBulge) 64.dp else 32.dp), contentScale = ContentScale.Fit)
        is LiveChatContent.System -> Unit
      }
    }
  }
}

@Composable
private fun Medal(medal: FanMedalBadge) {
  val color = medal.color?.let { Color(0xFF000000 or (it and 0xFFFFFF)) } ?: MaterialTheme.colorScheme.primary
  Text("${medal.name} ${medal.level}", Modifier.background(color.copy(alpha = .8f), RoundedCornerShape(Corner.Tag)).padding(horizontal = 5.dp, vertical = 1.dp),
    color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

@Composable
internal fun LiveDanmakuSettings(model: LiveRoomViewModel) {
  val store = SettingsStore.get(LocalContext.current)
  val settings by store.state.collectAsStateWithLifecycle()
  val overlay = LocalOverlay.current
  Text("弹幕设置", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  SliderRow("显示区域", settings.liveDanmakuDisplayArea, { v -> store.update { it.copy(liveDanmakuDisplayArea = v) } }, range = .1f..1f, steps = 8)
  SliderRow("不透明度", settings.liveDanmakuOpacity, { v -> store.update { it.copy(liveDanmakuOpacity = v) } }, range = .1f..1f)
  SliderRow("字号", settings.liveDanmakuFontScale, { v -> store.update { it.copy(liveDanmakuFontScale = v) } }, range = .5f..2f)
  SliderRow("速度", settings.liveDanmakuSpeed, { v -> store.update { it.copy(liveDanmakuSpeed = v) } }, range = .5f..2f) { "%.1f 倍".format(it) }
  Pill("屏蔽词", false, Modifier.padding(16.dp)) { overlay.panel { BlockWordsPanel(model) } }
}

@Composable
private fun BlockWordsPanel(model: LiveRoomViewModel) {
  val overlay = LocalOverlay.current
  val words by model.blockWords.collectAsStateWithLifecycle()
  var text by remember { mutableStateOf(words.joinToString("\n")) }
  val parsed = remember(text) { parseBlockWords(text) }
  Column(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp)) {
    Text("弹幕屏蔽词", style = MaterialTheme.typography.titleLarge)
    Text("一行一个，也可以用逗号隔开。只在这个直播间生效，下次进来还在。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    InputField(text, { text = it }, "不想看到的词", Modifier.fillMaxWidth().heightIn(min = 120.dp), singleLine = false)
    InkButton("保存 ${parsed.size} 个", { model.saveBlockWords(parsed); overlay.dismiss() }, Modifier.fillMaxWidth())
  }
}

/** 换“房间观众/大航海”时下面整块换；换“在线贡献”这些时只换名单。先留着旧的，看过的切回来先显示，后台再更新。 */
@Composable
internal fun LiveRanks(model: LiveRoomViewModel, chat: LiveChatState, padding: PaddingValues) {
  val list = chat.rank
  val option by model.audience.collectAsStateWithLifecycle()
  var guard by rememberSaveable { mutableStateOf(false) }
  val wanted = LiveRank(option.takeIf { !guard })
  val segment = rememberSegment(wanted, { from, to -> (to.option?.ordinal ?: AudienceOption.entries.size) - (from.option?.ordinal ?: AudienceOption.entries.size) },
    { back -> guard = back.option == null; back.option?.let(model::selectAudience) }, model::rank)
  LaunchedEffect(segment.loader) { segment.loader.renew() }
  val users = segment.state
  val entrance = rememberEntityDataEntrance(users.items.isNotEmpty())
  val shown = segment.shown.option
  // 六个选项之间换时它们不动；换到大航海时跟着名单一起走。
  val inside = shown != null && !guard
  SegmentStage(segment.switch, list) {
    LazyColumn(Modifier.fillMaxSize(), list, padding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
      item(key = "options") {
        Row(if (inside) Modifier else Modifier.segmentHeader(segment.switch), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Pill("房间观众", !guard) { guard = false }
          Pill("大航海", guard) { guard = true }
        }
      }
      if (shown != null) item(key = "audience") {
        Row((if (inside) Modifier.segmentHeader(segment.switch) else Modifier).padding(vertical = 6.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(18.dp)) {
          AudienceOption.entries.forEach { item -> ChoiceText(item.label, item == option) { model.selectAudience(item) } }
        }
      }
      itemsIndexed(users.items, key = { _, user -> user.uid }) { index, user ->
        if (index >= users.items.size - 5) LaunchedEffect(users.items.size) { segment.loader.loadMore() }
        Box(Modifier.pageReveal(entrance)) { RankUserRow(user, index + 1, shown == null) }
      }
      item(key = "footer") {
        val area = Modifier.fillMaxWidth().height(if (users.items.isEmpty()) 180.dp else 60.dp)
        when {
          users.error != null -> MessagePane(users.error.orEmpty(), area) { if (users.items.isEmpty()) segment.loader.refresh() else segment.loader.loadMore() }
          users.items.isEmpty() && !users.end || users.loadingMore -> LoadingPane(area)
          users.items.isEmpty() -> MessagePane("榜上还没有人", area)
        }
      }
    }
  }
}

@Composable
private fun RankUserRow(user: LiveRankUser, position: Int, guard: Boolean) {
  val stack = requireStack()
  val colors = MaterialTheme.colorScheme
  val key = rememberSourceKey("live-rank", user.uid.toString())
  Row(Modifier.fillMaxWidth().pressable(pressedScale = .98f) { if (user.uid > 0) stack.open(Route.Space(user.uid, user.name, user.faceUrl.orEmpty()), key) }.padding(vertical = 7.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text("$position", Modifier.size(28.dp, 22.dp), color = if (position <= 3) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Black)
    Avatar(user.faceUrl, 36.dp, Modifier.pageSource(key, with(LocalDensity.current) { 18.dp.toPx() }))
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(user.name, cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize), style = MaterialTheme.typography.titleSmall, maxLines = 1)
      val level = when (user.guardLevel) { 1 -> "总督"; 2 -> "提督"; 3 -> "舰长"; else -> null }
      val note = listOfNotNull(level.takeIf { guard }, user.accompanyDays?.takeIf { it > 0 }?.let { "陪伴 $it 天" }).joinToString("  ·  ")
      if (note.isNotBlank()) Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
    user.score?.takeIf { it > 0 && !guard }?.let { Text(formatCount(it), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium) }
  }
}
