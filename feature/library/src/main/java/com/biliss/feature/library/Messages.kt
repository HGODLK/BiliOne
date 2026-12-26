package com.biliss.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.biliss.core.design.CardPart
import com.biliss.core.design.Corner
import com.biliss.core.design.FitCells
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassIconButton
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.NoAnchors
import com.biliss.core.design.PageEdge
import com.biliss.core.design.PagedGrid
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.Panes
import com.biliss.core.design.RichText
import com.biliss.core.design.RowShape
import com.biliss.core.design.SegmentRow
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.formatPublished
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.soft
import com.biliss.core.navigation.FollowTitle
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import kotlinx.coroutines.launch

/** 平板横竖屏都分两栏；手机先列表，再整页聊天。 */
@Composable
internal fun twoColumns() = LocalConfiguration.current.screenWidthDp >= 720

/** 消息页。平板的私信分两栏：左边是人，右边是和选中那个人的聊天；[start] 是进来就选中的人。 */
@Composable
fun MessagesPage(start: Route.Chat? = null) {
  val model = viewModel { MessagesViewModel() }
  val unread by model.unread.collectAsStateWithLifecycle()
  val pager = rememberPanes { 3 }
  val grids = List(3) { rememberLazyGridState() }
  val scope = rememberCoroutineScope()
  val overlay = LocalOverlay.current
  val wide = twoColumns()
  var chosen by rememberSaveable(stateSaver = ChatSaver) { mutableStateOf(start) }
  val people = if (LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }) 390.dp else 350.dp
  fun label(text: String, count: Int) = if (count > 0) "$text $count" else text
  FollowTitle(grids[pager.current])
  val owner = LocalLifecycleOwner.current
  LaunchedEffect(owner, model) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.follow() } }
  PageScaffold("消息", atTop = { !grids[pager.current].canScrollBackward }, tabs = {
    SegmentRow(listOf("私信", label("回复和@", unread.interactionCount), label("收到的赞", unread.likeCount)), pager.target, { scope.launch { pager.slideTo(it) } }, widest = 460.dp)
  }, actions = {
    if (unread.interactionCount + unread.likeCount > 0) GlassIconButton(Icons.Rounded.DoneAll, "全部已读", { model.viewModelScope.attempt(overlay) { model.clearUnread() } })
  }) { padding ->
    Panes(pager, Modifier.fillMaxSize()) { index ->
      val sessions = index == 0
      val inner = PageEdge.let { PaddingValues(it, padding.calculateTopPadding() + Gap.S, if (sessions && wide) 0.dp else it, padding.calculateBottomPadding()) }
      val loader: PagedLoader<*, AccountMessage> = when (index) { 0 -> model.sessions; 1 -> model.interactions; else -> model.likes }
      Row(Modifier.fillMaxSize()) {
        Box(if (sessions && wide) Modifier.width(people + PageEdge) else Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
          PagedGrid(loader, inner, { if (sessions) it.userMid else it.id }, grid = grids[index], cells = OneColumn, rowGap = if (sessions && wide) Gap.XS else Gap.S, empty = "没有消息") { message ->
            if (sessions) SessionRow(message, wide && chosen?.mid == message.userMid) { key ->
              model.opened(message)
              val chat = Route.Chat(message.userMid, message.userName, message.userFace, fromSession = true)
              if (wide) chosen = chat
              key?.let { it(chat) }
            } else Centered {
              InteractionRow(message, if (index == 1 && message.repliable) ({ overlay.panel { QuickReply(message, model.viewModelScope, model.drafts) { context, text -> model.reply(context, message, text) } } }) else null)
            }
          }
        }
        if (sessions && wide) Box(Modifier.weight(1f).padding(start = Gap.L)) {
          val chat = chosen
          if (chat == null) MessagePane("选一个人，在这里聊天", Modifier.fillMaxSize())
          else ChatColumn(chat, padding, visible = { pager.target == 0 }) { model.moved(chat, it) }
        }
      }
    }
  }
}

/** 整行到头太长，内容居中限宽。 */
@Composable
private fun Centered(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Box(Modifier.width(ReadableWidth), content = content) }

private val ReadableWidth: Dp = 860.dp

private val OneColumn = FitCells(1, 4_000.dp)

private val ChatSaver = listSaver<Route.Chat?, Any>({ chat -> if (chat == null) emptyList() else listOf(chat.mid, chat.name, chat.face) }) { if (it.isEmpty()) null else Route.Chat(it[0] as Long, it[1] as String, it[2] as String) }

/** 一个人一行：头像、名字、最后一句、时间、未读。窄屏点开要长成一整页，所以每行都是卡片；宽屏在右边换人，只有选中的那行垫底。 */
@Composable
private fun SessionRow(message: AccountMessage, selected: Boolean, onOpen: (((Route.Chat) -> Unit)?) -> Unit) {
  val stack = requireStack()
  val colors = MaterialTheme.colorScheme
  val face = rememberCardColors(message.userFace)
  val wide = twoColumns()
  val key = rememberSourceKey("session", message.userMid.toString())
  val corner = with(LocalDensity.current) { com.biliss.core.design.Corner.Card.toPx() }
  val name = MaterialTheme.typography.titleSmall
  Row(Modifier.fillMaxWidth().cardPress({ onOpen(if (wide) null else ({ stack.open(it, key) })) }).then(if (!wide) Modifier.cardSurface(face, RowShape).pageSource(key, corner) else if (selected) Modifier.cardSurface(face, RowShape) else Modifier)
    .padding(horizontal = 12.dp, vertical = 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Avatar(message.userFace, AvatarSize.User, Modifier, onImage = face::feed)
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
      Text(message.userName, style = name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(message.content.replace('\n', ' '), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(Modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(formatPublished(message.time), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
      if (message.unreadCount > 0) Unread(message.unreadCount)
    }
  }
}

/** 回复、@ 和赞。下面带着说的是哪个作品；点卡片进作品，点别处打开它并跳到那条评论。 */
@Composable
private fun InteractionRow(message: AccountMessage, onReply: (() -> Unit)?) {
  val stack = requireStack()
  val colors = MaterialTheme.colorScheme
  val key = rememberSourceKey("message-user", message.id.toString())
  val face = rememberCardColors(message.userFace)
  val link = rememberLinkCard(message, "message-link")
  // 动态没有封面，整张卡片长成那一页。
  val anchors = link?.takeIf { it.dynamic != null }?.let { cardAnchors(it.key, Corner.Card) } ?: NoAnchors
  Row(Modifier.fillMaxWidth().cardPress({ link?.route?.let { stack.open(it, link.key) } }).cardSurface(face, RowShape, anchors).then(anchors.part(CardPart.CARD, corner = Corner.Card)).padding(12.dp), Arrangement.spacedBy(14.dp)) {
    Avatar(message.userFace, AvatarSize.Row, Modifier.pressable { if (message.userMid > 0) stack.open(Route.Space(message.userMid, message.userName, message.userFace), key) }
      .pageSource(key, with(LocalDensity.current) { (AvatarSize.Row / 2).toPx() }), face::feed)
    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
      Text("${message.userName}  ${message.title}", cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (message.content.isNotBlank()) RichText(remember(message.content) { parseRichText(message.content) }, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
      val quoted = message.sourceContent.ifBlank { if (link == null || link.dynamic != null) message.subjectTitle else "" }
      if (quoted.isNotBlank()) Text(quoted, Modifier.soft(RoundedCornerShape(Corner.Thumb)).padding(horizontal = 12.dp, vertical = 7.dp),
        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      link?.Show(Modifier.width(420.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(formatPublished(message.time), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        onReply?.let { Text("回复", Modifier.pressable(onClick = it).padding(vertical = 4.dp), color = colors.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
      }
    }
  }
}
