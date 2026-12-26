package com.biliss.feature.library

import com.biliss.core.design.CardPart
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.design.Avatar
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverCard
import com.biliss.core.design.CoverCardCorner
import com.biliss.core.design.IconSize
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.KeepPlace
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.OverlayState
import com.biliss.core.design.PullRefresh
import com.biliss.core.design.fullBleed
import com.biliss.core.design.PageEdge
import com.biliss.core.design.shelf
import androidx.compose.foundation.lazy.LazyRow
import com.biliss.core.design.SwitchRow
import com.biliss.core.design.anchored
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.sortable
import com.biliss.core.design.userMessage
import com.biliss.core.motion.appears
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.OnReturned
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.player.Offline
import com.biliss.feature.dynamic.SignInPane
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private class Entry(val label: String, val icon: ImageVector, val route: Route)

private val Entries = listOf(Entry("历史", Icons.Outlined.History, Route.History), Entry("稍后再看", Icons.Outlined.Schedule, Route.WatchLater),
  Entry("消息", Icons.Outlined.Forum, Route.Messages), Entry("关注", Icons.Outlined.People, Route.Following),
  Entry("缓存", Icons.Outlined.Download, Route.Offline))

/** “我的”：账号、入口、最近看过、收藏夹，一屏读完。 */
@Composable
fun MineScreen(grid: LazyGridState, padding: PaddingValues) {
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  if (!user.isLogin) {
    SignInPane("登录后可以看到历史、收藏、关注和消息", Modifier.padding(padding))
    return
  }
  val model = viewModel(key = "mine/${user.mid}") { MineViewModel(user.mid) }
  val state by model.state.collectAsStateWithLifecycle()
  val overlay = LocalOverlay.current
  LifecycleStartEffect(model) {
    model.refreshUnread()
    onStopOrDispose { }
  }
  // 看完回来时进度刚上报，稍等一下再取，否则拿到的还是旧的。
  val home = requireStack().frames.isEmpty()
  LaunchedEffect(model, home) {
    if (!home) return@LaunchedEffect
    delay(800)
    model.refreshRecent()
  }
  OnReturned("mine", model::watched)
  val recent = rememberLazyListState()
  val watched = state.recent
  val entrance = rememberEntityDataEntrance(state.folders.orEmpty().isNotEmpty())
  KeepPlace(recent, watched.map { it.stableId })
  PullRefresh(state.refreshing && state.folders != null, model::refresh, Modifier.fillMaxSize(), padding.calculateTopPadding(), onRefreshed = { if (state.refreshSucceeded) grid.requestScrollToItem(0) }) {
    LazyVerticalGrid(CardCells, Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardGap)) {
      item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.padding(top = 8.dp, bottom = 20.dp), Arrangement.spacedBy(22.dp)) {
          AccountRow()
          EntryRow(state.unread)
        }
      }
      if (state.recent.isNotEmpty()) item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
        // 最近看过的淡入图层要包含两侧延伸出去的卡片，不能在透明度到 1 时才露出边缘。
        Column(Modifier.fullBleed(PageEdge).appears().padding(bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
          Box(Modifier.padding(horizontal = PageEdge)) { RecentTitle() }
          LazyRow(Modifier.shelf(recent), state = recent, contentPadding = PaddingValues(horizontal = PageEdge), horizontalArrangement = Arrangement.spacedBy(CardGap)) { items(watched, key = { it.stableId }) { HistoryCard(it, "mine", sortable().width(196.dp)) } }
        }
      }
      item(key = "folders-title", span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
          Text("收藏夹", style = MaterialTheme.typography.titleLarge)
          Icon(Icons.Rounded.Add, "新建收藏夹", Modifier.pressable { overlay.folderEditor(null, model) }.padding(8.dp).size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      items(state.folders.orEmpty(), key = { it.id }) { Box(Modifier.pageReveal(entrance)) { FolderCard(it, state.covers[it.id].orEmpty(), model) } }
    }
  }
}

/** 点标题进完整的历史页。 */
@Composable
private fun RecentTitle() {
  val stack = requireStack()
  Row(Modifier.pressable(pressedScale = .97f) { stack.openPlain(Route.History) }, Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
    Text("最近看过", style = MaterialTheme.typography.titleLarge)
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "全部历史", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun AccountRow() {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val accounts by AccountCenter.accounts.collectAsStateWithLifecycle()
  val key = rememberSourceKey("mine", "avatar")
  val open = { stack.open(Route.Space(user.mid, user.name, user.face, user.vipActive), key) }
  val anchors = cardAnchors(key, 32.dp)
  val name = MaterialTheme.typography.displaySmall
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Avatar(user.face, 64.dp, Modifier.pressable(onClick = open).then(anchors.cover))
    Column(Modifier.weight(1f).pressable(pressedScale = .98f, onClick = open), Arrangement.spacedBy(4.dp)) {
      Text(user.name, anchors.part(CardPart.NAME, name.fontSize), color = if (user.vipActive) com.biliss.core.design.BiliPink else MaterialTheme.colorScheme.onSurface, style = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(if (user.vipActive) "大会员  ·  我的空间" else "我的空间", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
    Icon(Icons.Rounded.UnfoldMore, "切换账号", Modifier.anchored { at ->
      overlay.menu("账号", at, accounts.map { account ->
        MenuOption(account.name, selected = account.mid == user.mid) {
          if (account.mid != user.mid && !AccountCenter.switchTo(account.mid)) overlay.toast("登录已失效，请重新扫码")
        }
      } + MenuOption("添加账号", icon = Icons.Rounded.Add) { stack.openPlain(Route.Login) } +
        MenuOption("退出登录", destructive = true) {
          overlay.confirm("退出当前账号？", "只移除这台设备上 ${user.name} 的登录状态，其他账号不受影响。", "退出", destructive = true) { AccountCenter.signOut() }
        })
    }.padding(11.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** 五个入口各是一张小卡片，点开从这里长成整页，卡片留在原处。平板五个一排，手机两行。 */
@Composable
private fun EntryRow(unread: Int) = BoxWithConstraints(Modifier.fillMaxWidth()) {
  val lines = if (maxWidth >= 560.dp) listOf(Entries) else listOf(Entries.take(2), Entries.drop(2))
  Column(verticalArrangement = Arrangement.spacedBy(CardGap)) {
    lines.forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(CardGap)) { line.forEach { EntryCard(it, if (it.route == Route.Messages) unread else 0, Modifier.weight(1f)) } } }
  }
}

/** 图标在左上，名字在左下，未读数在右上。中性的浅底，不取色，也不是玻璃。 */
@Composable
private fun EntryCard(entry: Entry, unread: Int, modifier: Modifier) {
  val stack = requireStack()
  val key = rememberSourceKey("mine-entry", entry.label)
  val style = MaterialTheme.typography.titleMedium
  Column(modifier.cardPress({ stack.open(entry.route, key) }).cardSurface(rememberCardColors(null), RoundedCornerShape(Corner.Card))
    .pageSource(key, with(LocalDensity.current) { Corner.Card.toPx() }).padding(14.dp), Arrangement.spacedBy(18.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = IconSize.Normal), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      Icon(entry.icon, null, Modifier.size(IconSize.Normal), tint = MaterialTheme.colorScheme.onSurface)
      if (unread > 0) Unread(unread)
    }
    Text(entry.label, cardAnchors(key).part(CardPart.TITLE, style.fontSize), style = style, maxLines = 1)
  }
}

@Composable
internal fun Unread(count: Int) {
  Text(if (count > 99) "99+" else "$count", Modifier.background(MaterialTheme.colorScheme.error, CircleShape).padding(horizontal = 7.dp, vertical = 1.dp),
    color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}

@Composable
private fun FolderCard(folder: FavoriteFolder, cover: String, model: MineViewModel) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey("folder", folder.id.toString())
  CoverCard(cover, folder.title, "${folder.mediaCount} 个内容${if (folder.isPublic) "" else "  ·  私密"}", { stack.open(Route.Folder(folder, cover), key) },
    anchors = cardAnchors(key, CoverCardCorner, fullVideo = true), onLongClick = {
      overlay.panel(overlay.here()) {
        Text(folder.title, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        listOf("改名和公开设置" to { overlay.folderEditor(folder, model) }, "删除收藏夹" to {
          overlay.confirm("删除“${folder.title}”？", "里面的 ${folder.mediaCount} 个内容会一起取消收藏，无法恢复。", "删除", destructive = true) {
            model.viewModelScope.attempt(overlay) { model.deleteFolder(folder) }
          }
        }).forEach { (label, action) ->
          Text(label, Modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = action).padding(horizontal = 10.dp, vertical = 13.dp), style = MaterialTheme.typography.titleSmall)
        }
      }
    })
}

private fun OverlayState.folderEditor(folder: FavoriteFolder?, model: MineViewModel) = panel {
  var title by remember { mutableStateOf(folder?.title.orEmpty()) }
  var public by remember { mutableStateOf(folder?.isPublic ?: false) }
  Text(if (folder == null) "新建收藏夹" else "编辑收藏夹", Modifier.padding(8.dp), style = MaterialTheme.typography.titleLarge)
  InputField(title, { title = it.take(20) }, "名称", Modifier.fillMaxWidth())
  SwitchRow("公开", public, { public = it }, description = "公开后别人可以在你的空间看到")
  InkButton("保存", {
    model.viewModelScope.attempt(this@folderEditor) {
      if (folder == null) model.createFolder(title.trim(), public) else model.editFolder(folder, title.trim(), public)
      dismiss()
    }
  }, Modifier.fillMaxWidth(), enabled = title.isNotBlank())
}

/** 执行一次写操作，失败时给出提示。 */
internal fun CoroutineScope.attempt(overlay: OverlayState, block: suspend () -> Unit) = launch {
  try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    overlay.toast(e.userMessage("操作失败"))
  }
}
