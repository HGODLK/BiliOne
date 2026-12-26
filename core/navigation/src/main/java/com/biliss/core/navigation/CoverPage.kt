package com.biliss.core.navigation

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biliss.core.design.EditorialTitle
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.FitCells
import com.biliss.core.design.PageEdge
import com.biliss.core.design.PagedGrid
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.SharpCover
import com.biliss.core.design.UnfoldText
import com.biliss.core.design.fullBleed
import com.biliss.core.design.pressable
import com.biliss.core.motion.pageReveal

private val RowsOnly = FitCells(1, 4000.dp)

/**
 * 收藏夹、合集这类“一张封面带一串内容”的页面。
 * 手机上封面通栏铺到状态栏下、底部化进页面；宽屏左边是封面和简介，右边是列表。
 * 卡片上的封面独自飞到这里，标题和操作跟着页面显出，列表等落位后再挂。
 */
@Composable
fun <T : Any> CoverPage(
  title: String,
  note: String,
  cover: String,
  loader: PagedLoader<*, T>,
  key: (T) -> Any,
  empty: String,
  description: String = "",
  grid: LazyGridState = rememberLazyGridState(),
  /** 列表上方的一行，例如搜索框；为 null 不占位置。 */
  tools: (@Composable () -> Unit)? = null,
  /** 悬浮在页面上的，例如右下角的页内搜索。 */
  overlay: @Composable BoxScope.() -> Unit = {},
  /** 中间一颗主按钮，两侧各一个圆钮。 */
  actions: @Composable RowScope.() -> Unit,
  row: @Composable (T) -> Unit,
) {
  val art = rememberSharedArtwork()
  val wide = LocalConfiguration.current.screenWidthDp >= 720
  val paper = MaterialTheme.colorScheme.background
  val folder = LocalPageFrame.current?.route is Route.Folder
  val hero = !wide && (folder || cover.isNotBlank())
  // 封面和标题滚走以后，顶栏接过标题。
  val passed by remember(grid) { derivedStateOf { !wide && grid.firstVisibleItemIndex > (if (hero) 1 else 0) } }
  PageScaffold("", atTop = { !grid.canScrollBackward }, early = true, overlay = overlay, heading = {
    TitleCapsule(title, visible = passed)
  }) { padding ->
    val activation = LocalPageActivation.current ?: return@PageScaffold
    val edge = PageEdge
    val top = padding.calculateTopPadding()
    val bottom = padding.calculateBottomPadding()
    val item: @Composable (T) -> Unit = { Box(Modifier.pageReveal(activation.progress)) { row(it) } }
    val left = rememberScrollState()
    if (wide) ReturnToTop(left) else ReturnToTop(grid)
    if (wide) Row(Modifier.fillMaxSize().padding(horizontal = edge), Arrangement.spacedBy(44.dp)) {
      Column(Modifier.weight(.72f).fillMaxHeight().verticalScroll(left).padding(top = top + 6.dp, bottom = bottom), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
        if (folder || cover.isNotBlank()) Box(Modifier.fillMaxWidth().widthIn(max = 460.dp).aspectRatio(1.3f).sharedArtworkTarget(art, with(LocalDensity.current) { FeatureCorner.toPx() }).clip(RoundedCornerShape(FeatureCorner))) { if (folder) FolderArtwork(cover) else SharpCover(cover) }
        Heading(title, note, description, actions)
      }
      Box(Modifier.weight(1f)) {
        PagedGrid(loader, PaddingValues(top = top + 6.dp, bottom = bottom), key, grid = grid, cells = RowsOnly, rowGap = 0.dp, empty = empty, refreshable = false, ready = activation.mounted, header = {
          if (tools != null) item(key = "tools") { Box(Modifier.padding(bottom = 8.dp)) { tools() } }
        }, item = item)
      }
    } else PagedGrid(loader, PaddingValues(start = edge, end = edge, bottom = bottom), key, grid = grid, cells = RowsOnly, rowGap = 0.dp, empty = empty, refreshable = false, ready = activation.mounted, header = {
      if (hero) item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
        Box(Modifier.fullBleed(edge).fillMaxWidth().aspectRatio(1.12f).sharedArtworkTarget(art, 0f, fade = 1f).artworkFade(paper) { 1f }) { if (folder) FolderArtwork(cover) else SharpCover(cover) }
      }
      item(key = "heading", span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.fillMaxWidth().padding(top = if (hero) 6.dp else top, bottom = 14.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) { Heading(title, note, description, actions) }
      }
      if (tools != null) item(key = "tools", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(bottom = 8.dp)) { tools() } }
    }, item = item)
    FlyingPlaylistArtwork(art, cover, sharp = true)
  }
}

@Composable
private fun Heading(title: String, note: String, description: String, actions: @Composable RowScope.() -> Unit) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    val heading = if (LocalPageFrame.current?.route is Route.Folder) Modifier else Modifier.pagePart(CardPart.TITLE, EditorialTitle.fontSize)
    Text(title, heading, style = EditorialTitle, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (note.isNotBlank()) Text(note, Modifier, color = muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), textAlign = TextAlign.Center)
  }
  Row(Modifier.fillMaxWidth().widthIn(max = 380.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically, actions)
  if (description.isBlank()) Spacer(Modifier.height(0.dp)) else {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    UnfoldText(description, expanded, 3, MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp), Modifier.fillMaxWidth().pressable(pressedScale = 1f) { expanded = !expanded }, muted)
  }
}
