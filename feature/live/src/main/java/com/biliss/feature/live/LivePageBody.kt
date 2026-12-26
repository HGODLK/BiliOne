package com.biliss.feature.live

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.live.LiveInteractiveLottery
import com.biliss.core.bili.live.LiveLotteryStatus
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.ActionPill
import com.biliss.core.design.Avatar
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.CardRowGap
import com.biliss.core.design.Corner
import com.biliss.core.design.FeedCoverRatio
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MediaCard
import com.biliss.core.design.Panes
import com.biliss.core.design.PlayerBackdrop
import com.biliss.core.design.ToneTheme
import com.biliss.core.design.formatDuration
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPlayerTone
import com.biliss.core.design.soft
import com.biliss.core.design.userMessage
import com.biliss.core.motion.PlaylistContentActivation
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.PageBackdrop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageBody
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import com.biliss.core.playerui.LocalTabsKept
import com.biliss.core.playerui.PlayerPageLayout
import com.biliss.core.playerui.WideDetails
import com.biliss.core.playerui.below
import com.biliss.core.playerui.place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@Composable
internal fun LivePageBody(route: Route.Live, layout: PlayerPageLayout, model: LiveRoomViewModel, state: LiveRoomState,
  activation: PlaylistContentActivation, intro: LazyGridState, chat: LiveChatState) {
  val tone = rememberPlayerTone(route.coverUrl.ifBlank { state.room?.keyframeUrl ?: state.room?.coverUrl })
  val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val side = layout.side
  chat.wide = side != null
  ToneTheme(tone) {
    Box(Modifier.fillMaxSize()) {
      PageBackdrop { PlayerBackdrop(Modifier.fillMaxSize()) }
      val reveal = Modifier.pageReveal(activation.progress)
      if (side != null) {
        layout.WideDetails(18.dp, bottom + 16.dp) { padding ->
          Rooms(state, intro, padding, if (activation.mounted) reveal else null) { RoomHeader(route, state, model) }
        }
        Column(Modifier.place(side)) { LiveTabs(model, state, chat, listOf(LiveTab.CHAT, LiveTab.RANK), activation.mounted, reveal, 4, bottom, intro) }
      } else Column(Modifier.below(layout)) {
        Box(Modifier.pageBody().padding(horizontal = 16.dp, vertical = 12.dp)) { RoomHeader(route, state, model) }
        LiveTabs(model, state, chat, LiveTab.entries, activation.mounted, reveal, 16, bottom, intro)
      }
    }
  }
}

internal enum class LiveTab(val label: String) { CHAT("聊天"), RANK("榜单"), MORE("更多直播") }

@Composable
private fun LiveTabs(model: LiveRoomViewModel, state: LiveRoomState, chat: LiveChatState, tabs: List<LiveTab>, mounted: Boolean, reveal: Modifier,
  edge: Int, bottom: Dp, intro: LazyGridState) {
  val scope = rememberCoroutineScope()
  chat.count = tabs.size
  Column(Modifier.fillMaxSize()) {
    Box(Modifier.pageBody(LocalTabsKept.current).padding(horizontal = edge.dp)) { GlassTabs(tabs.map { it.label }, chat.pager.position, { scope.launch { chat.pager.slideTo(it) } }) }
    Panes(chat.pager, Modifier.weight(1f).fillMaxWidth().pageBody()) { index ->
      if (mounted) Box(Modifier.fillMaxSize().then(reveal)) {
        val padding = PaddingValues(edge.dp, Gap.M, edge.dp, bottom + 14.dp)
        when (tabs.getOrNull(index)) {
          LiveTab.CHAT -> LiveChat(model, state, chat, padding)
          LiveTab.RANK -> LiveRanks(model, chat, padding)
          LiveTab.MORE -> Rooms(state, intro, padding, Modifier) {}
          null -> Unit
        }
      }
    }
  }
}

@Composable
private fun RoomHeader(route: Route.Live, state: LiveRoomState, model: LiveRoomViewModel) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val colors = MaterialTheme.colorScheme
  val room = state.room
  val name = state.anchor?.name ?: route.anchor
  val face = state.anchor?.faceUrl?.ifBlank { null } ?: route.face
  val density = LocalDensity.current
  val key = rememberSourceKey("live-anchor", route.roomId.toString())
  val arrived = rememberEntityDataEntrance(room != null)
  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      val open = { room?.let { stack.open(Route.Space(it.anchorUid, name, face), key) }; Unit }
      Avatar(face, 44.dp, Modifier.pressable(onClick = open).pageSource(key, with(density) { 22.dp.toPx() }))
      Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Text(route.title.ifBlank { room?.title.orEmpty() }, Modifier.pagePart(CardPart.TITLE, MaterialTheme.typography.titleMedium.fontSize), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row {
          Text(name, Modifier.weight(1f, fill = false).then(cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.bodySmall.fontSize)), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(listOfNotNull(room?.areaName, state.watched.ifBlank { null }).joinToString("") { "  ·  $it" }, Modifier.pageReveal(arrived), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
      }
      if (room != null) {
        val following = state.following == true
        ActionPill(if (following) "已关注" else "关注", !following, Modifier.pageReveal(arrived).pressable {
          if (stack.requireLogin()) scope.launch {
            try {
              model.toggleFollow()
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              overlay.toast(e.userMessage("操作失败"))
            }
          }
        })
      }
    }
    state.lottery?.let { Box(Modifier.appears()) { LotteryStrip(it, model) } }
  }
}

/** 天选时刻：只支持不花钱的参与方式。 */
@Composable
private fun LotteryStrip(lottery: LiveInteractiveLottery, model: LiveRoomViewModel) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val colors = MaterialTheme.colorScheme
  var left by remember(lottery.id) { mutableLongStateOf(0L) }
  LaunchedEffect(lottery.id) {
    while (true) {
      left = ((lottery.endAtEpochMs - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
      delay(500)
    }
  }
  val action = when (lottery.status) {
    LiveLotteryStatus.ACTIVE -> if (lottery.requiresPayment) "需送礼" else if (left > 0) "参与" else "开奖中"
    LiveLotteryStatus.JOINING -> "参与中"
    LiveLotteryStatus.JOINED -> "已参与"
    LiveLotteryStatus.ENDED -> "开奖中"
    LiveLotteryStatus.AWARDED -> "已开奖"
    LiveLotteryStatus.INVALID -> "已失效"
  }
  Row(Modifier.fillMaxWidth().soft(RoundedCornerShape(Corner.Card)).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text("天选时刻  ${lottery.awardName} ×${lottery.awardNum}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(when {
        lottery.winners.isNotEmpty() -> "中奖：" + lottery.winners.joinToString("、") { it.name }
        lottery.requiresPayment -> "这个活动要送礼物，应用内不参与"
        else -> listOfNotNull(formatDuration(left), lottery.requireText.ifBlank { null }, lottery.command.ifBlank { null }?.let { "口令 $it" }).joinToString("  ·  ")
      }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val enabled = action == "参与"
    ActionPill(action, enabled, Modifier.pressable(enabled) {
      if (stack.requireLogin()) scope.launch {
        try {
          model.joinLottery()
          overlay.toast("已参与，等待开奖")
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          overlay.toast(e.userMessage("参与失败"))
        }
      }
    })
  }
}

@Composable
private fun Rooms(state: LiveRoomState, grid: LazyGridState, padding: PaddingValues, reveal: Modifier?, header: @Composable () -> Unit) {
  LazyVerticalGrid(CardCells, Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(CardGap),
    verticalArrangement = Arrangement.spacedBy(CardRowGap)) {
    item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
    if (reveal != null && state.recommended.isNotEmpty()) {
      if (padding.calculateTopPadding() > 10.dp) item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
        Text("同分区的直播", reveal.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      }
      items(state.recommended, key = { it.roomId }) { LiveCard(it, "live-more", reveal) }
    }
  }
}

/** 直播卡：优先用当前关键帧，比主播设的封面更能说明正在播什么。 */
@Composable
fun LiveCard(room: LiveSearchRoom, section: String, modifier: Modifier = Modifier) {
  val stack = requireStack()
  val key = rememberSourceKey(section, room.roomId.toString())
  val wide = LocalConfiguration.current.screenWidthDp >= 600
  MediaCard(room.picture, room.title, listOfNotNull(room.uname, room.areaName).filter(String::isNotBlank).joinToString("  ·  "), room.watchedText.orEmpty(),
    { stack.open(room.route(), key) }, modifier, cardAnchors(key), ratio = FeedCoverRatio, face = if (wide) room.faceUrl.orEmpty() else "")
}

val LiveSearchRoom.picture: String
  get() = keyframeUrl?.ifBlank { null } ?: coverUrl.orEmpty()

fun LiveSearchRoom.route() = Route.Live(roomId, title, picture, uname, faceUrl.orEmpty())
