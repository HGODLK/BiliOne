package com.biliss.feature.library

import android.app.Application
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountHistoryItem
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.FollowingUser
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.ActionPill
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MediaCard
import com.biliss.core.design.MenuOption
import com.biliss.core.design.PageEdge
import com.biliss.core.design.PageSearch
import com.biliss.core.design.PagedGrid
import com.biliss.core.design.Pill
import com.biliss.core.design.RoundAction
import com.biliss.core.design.RowCells
import com.biliss.core.design.SegmentGrid
import com.biliss.core.design.anchored
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPageSearch
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.segmentHeader
import com.biliss.core.navigation.CoverPage
import com.biliss.core.navigation.FeedVideoCard
import com.biliss.core.navigation.FeedVideoRow
import com.biliss.core.navigation.FollowTitle
import com.biliss.core.navigation.OnReturned
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.UserRow
import com.biliss.core.navigation.WatchingCard
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.feedKey
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.route
import com.biliss.feature.live.LiveCard
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.filter

@Composable
private fun listPadding(padding: PaddingValues) = PageEdge.let { PaddingValues(it, padding.calculateTopPadding(), it, padding.calculateBottomPadding()) }

private fun LazyGridScope.fullLine(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** 和 [HistoryCard] 登记来源时用的是同一个 id，收回来以后靠它认出是哪一条。 */
internal fun AccountHistoryItem.sourceId(): String = when (this) {
  is AccountHistoryItem.Video -> card.bvid.ifBlank { card.aid.toString() }
  is AccountHistoryItem.Bangumi -> bangumi.id
  is AccountHistoryItem.Live -> roomId.toString()
  is AccountHistoryItem.Article -> "article-${article.id}"
}

@Composable
internal fun HistoryCard(item: AccountHistoryItem, section: String, modifier: Modifier = Modifier) {
  when (item) {
    is AccountHistoryItem.Video -> FeedVideoCard(item.card, section, modifier)
    is AccountHistoryItem.Bangumi -> WatchingCard(item.bangumi, item.card.title, item.mediaLabel, section, modifier)
    is AccountHistoryItem.Live -> LiveCard(LiveSearchRoom(roomId = item.roomId, uid = item.anchorUid, title = item.title, uname = item.anchorName, faceUrl = item.anchorFace,
      coverUrl = item.coverUrl, keyframeUrl = item.keyframeUrl, areaName = item.areaName, parentAreaName = item.parentAreaName, liveStatus = item.liveStatus,
      watchedText = if (item.liveStatus == 1) "直播中" else "未开播"), section, modifier)
    // 用和视频一样大的卡片，混排时不会把前一张旁边挤出空洞。
    is AccountHistoryItem.Article -> {
      val stack = requireStack()
      val key = rememberSourceKey(section, "article-${item.article.id}")
      MediaCard(item.article.coverUrl, item.article.title, "专栏  ·  ${item.article.authorName}", "", { stack.open(Route.Article(item.article), key) }, modifier, cardAnchors(key))
    }
  }
}

@Composable
fun HistoryPage() {
  val app = LocalContext.current.applicationContext as Application
  val model = viewModel { HistoryViewModel(app) }
  val condition by model.condition.collectAsStateWithLifecycle()
  val grid = rememberLazyGridState()
  val overlay = LocalOverlay.current
  OnReturned("history", model::watched)
  FollowTitle(grid)
  val segment = rememberSegment(condition, ::historySide, model::change, model::loader)
  val search = rememberPageSearch(condition.keyword) { model.change(condition.copy(keyword = it)) }
  PageScaffold("历史", atTop = { !grid.canScrollBackward }, overlay = { PageSearch(search, "搜看过的内容") }) { padding ->
    SegmentGrid(segment, listPadding(padding), ::entryId, grid, empty = "没有历史记录", span = {
      it is HistoryEntry.Day
    }, header = {
      fullLine("filters") {
        Row(Modifier.segmentHeader(segment.switch).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            HistoryFilter.entries.forEach { Pill(it.label, it == condition.filter) { model.change(condition.copy(filter = it)) } }
          }
          if (condition.keyword.isBlank()) Text(if (condition.before == 0L) "跳到日期" else "回到今天", Modifier.anchored { at ->
            if (condition.before != 0L) model.change(condition.copy(before = 0L))
            else {
              val today = LocalDate.now()
              val jumps = listOf("昨天" to today, "前天" to today.minusDays(1), "更早" to today.minusDays(2), "一周前" to today.minusDays(7), "一个月前" to today.minusDays(30))
              overlay.menu("从哪天往前看", at, jumps.map { (label, date) ->
                MenuOption(label) { model.change(condition.copy(before = date.atStartOfDay(ZoneId.systemDefault()).toEpochSecond())) }
              })
            }
          }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
      }
    }) { entry ->
      when (entry) {
        is HistoryEntry.Day -> Text(entry.label, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        is HistoryEntry.Item -> HistoryCard(entry.value, "history")
      }
    }
  }
}

/** 搜索只交叉渐变；换类型按标签先后；跳到某天往右，回到今天往左。 */
private fun historySide(from: HistoryCondition, to: HistoryCondition): Int = when {
  from.keyword != to.keyword -> 0
  from.filter != to.filter -> to.filter.ordinal - from.filter.ordinal
  else -> if (to.before > 0L) 1 else -1
}

@Composable
fun WatchLaterPage() {
  val model = viewModel { WatchLaterViewModel() }
  val grid = rememberLazyGridState()
  FollowTitle(grid)
  PageScaffold("稍后再看", atTop = { !grid.canScrollBackward }) { padding ->
    PagedGrid(model.videos, listPadding(padding), FeedCard::aid, grid = grid, empty = "还没有要看的视频") { card ->
      FeedVideoCard(card, "later")
    }
  }
}

@Composable
fun FolderPage(route: Route.Folder) {
  val model = viewModel { FolderViewModel(route) }
  val grid = rememberLazyGridState()
  val overlay = LocalOverlay.current
  val keyword by model.keyword.collectAsStateWithLifecycle()
  fun choose(card: FeedCard, move: Boolean) {
    model.viewModelScope.attempt(overlay) {
      val folders = model.otherFolders()
      overlay.panel {
        Text(if (move) "移动到" else "复制到", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        folders.forEach { folder: FavoriteFolder ->
          Text(folder.title, Modifier.fillMaxWidth().pressable(pressedScale = .98f) {
            overlay.dismiss()
            model.viewModelScope.attempt(overlay) { model.transfer(card, folder, move); overlay.toast("已${if (move) "移动" else "复制"}到 ${folder.title}") }
          }.padding(horizontal = 10.dp, vertical = 13.dp), style = MaterialTheme.typography.titleSmall)
        }
      }
    }
  }
  val extra = { card: FeedCard -> listOf(MenuOption("移动到其他收藏夹", icon = Icons.Rounded.DriveFileMove) { choose(card, true) },
    MenuOption("复制到其他收藏夹", icon = Icons.Rounded.ContentCopy) { choose(card, false) },
    MenuOption("取消收藏", icon = Icons.Rounded.Delete) { model.viewModelScope.attempt(overlay) { model.remove(card); overlay.toast("已取消收藏") } }) }
  val header by model.header.collectAsStateWithLifecycle()
  val note = "${header.folder.mediaCount} 个内容  ·  ${if (route.folder.isPublic) "公开" else "私密"}"
  val screen = LocalConfiguration.current
  if (!com.biliss.core.motion.isPhone(screen.smallestScreenWidthDp)) return WideFolder(header, model, note, extra)
  val stack = requireStack()
  val state by model.videos.state.collectAsStateWithLifecycle()
  val first = state.items.firstOrNull()
  val firstKey = first?.let { feedKey("folder", it) }
  CoverPage(header.folder.title, note, header.coverUrl, model.videos, FeedCard::aid, grid = grid,
    empty = if (keyword.isBlank()) "收藏夹是空的" else "没有找到",
    overlay = { PageSearch(rememberPageSearch(keyword, onChange = model::search), "搜索这个收藏夹") },
    actions = {
      InkButton("播放", { if (first != null) stack.open(Route.Video(first), firstKey) }, Modifier.weight(1f), Icons.Rounded.PlayArrow, enabled = first != null)
      RoundAction(Icons.Rounded.Refresh, "刷新", { model.videos.refresh() })
    }) { card -> FeedVideoRow(card, "folder", extra = extra(card)) }
}

@Composable
fun FollowingPage() {
  val model = viewModel { FollowingViewModel() }
  val condition by model.condition.collectAsStateWithLifecycle()
  val groups by model.groups.collectAsStateWithLifecycle()
  val dropped by model.dropped.collectAsStateWithLifecycle()
  val grid = rememberLazyGridState()
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  FollowTitle(grid)
  val segment = rememberSegment(condition, model::side, model::change, model::users)
  val search = rememberPageSearch(condition.keyword) { model.change(condition.copy(keyword = it)) }
  PageScaffold("关注", atTop = { !grid.canScrollBackward }, overlay = { PageSearch(search, "搜关注的人") }) { padding ->
    SegmentGrid(segment, listPadding(padding), FollowingUser::mid, grid, RowCells, empty = "没有关注的人", header = {
      fullLine("groups") {
        Row(Modifier.segmentHeader(segment.switch).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Pill("全部", condition.group == null) { model.change(condition.copy(group = null)) }
            groups.forEach { group -> Pill("${group.name} ${group.count}", condition.group?.id == group.id) { model.change(condition.copy(group = group)) } }
          }
          Text(if (condition.visitedFirst) "最常访问" else "最近关注", Modifier.pressable { model.change(condition.copy(visitedFirst = !condition.visitedFirst)) }
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
      }
    }) { user ->
      val gone = user.mid in dropped
      UserRow(user.mid, user.name, user.face, user.signature, "following", verification = user.officialVerification) {
        ActionPill(if (gone) "关注" else "已关注", gone, Modifier.anchored { at ->
          if (gone) model.viewModelScope.attempt(overlay) { model.toggle(user) }
          else overlay.menu(null, at, groups.map { group -> MenuOption("移到 ${group.name}") { model.viewModelScope.attempt(overlay) { model.move(user, group); overlay.toast("已移到 ${group.name}") } } } +
            MenuOption("取消关注", destructive = true) { model.viewModelScope.attempt(overlay) { model.toggle(user) } })
        })
      }
    }
  }
}
