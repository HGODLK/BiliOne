package com.biliss.feature.library

import com.biliss.core.design.VideoCard
import com.biliss.core.design.LocalOverlay
import com.biliss.core.navigation.videoPanel
import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.EditorialTitle
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.FitCells
import com.biliss.core.design.GlassIconButton
import com.biliss.core.design.MenuOption
import com.biliss.core.design.PageEdge
import com.biliss.core.design.PageSearch
import com.biliss.core.design.PagedGrid
import com.biliss.core.navigation.FolderArtwork
import com.biliss.core.design.rememberPageSearch
import com.biliss.core.motion.collectSettled
import com.biliss.core.motion.pageReveal
import com.biliss.core.navigation.FlyingPlaylistArtwork
import com.biliss.core.navigation.LocalPageActivation
import com.biliss.core.navigation.LocalPageFrame
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.ReturnToTop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.rememberSharedArtwork
import com.biliss.core.navigation.sharedArtworkTarget

/** 平板的收藏夹：左边直接放视频，下面是片名和播放控件；右边两列视频卡；搜索和刷新悬浮在右下角。 */
@Composable
internal fun WideFolder(route: Route.Folder, model: FolderViewModel, note: String, extra: (FeedCard) -> List<MenuOption>) {
  @Suppress("UNCHECKED_CAST") val frame = LocalPageFrame.current as? PageFrame<Route> ?: return
  val grid = rememberLazyGridState()
  val art = rememberSharedArtwork()
  val state by model.videos.state.collectSettled()
  val keyword by model.keyword.collectAsStateWithLifecycle()
  val overlay = LocalOverlay.current
  val stage = rememberFolderStage(frame, { state.items }, model.videos::loadMore)
  val corner = with(LocalDensity.current) { FeatureCorner.toPx() }
  val left = rememberScrollState()
  ReturnToTop(left)
  var region by remember { mutableStateOf<Rect?>(null) }
  PageScaffold("", atTop = { !grid.canScrollBackward && !left.canScrollBackward }, early = true, overlay = {
    PageSearch(rememberPageSearch(keyword, onChange = model::search), "搜索这个收藏夹", above = { GlassIconButton(Icons.Rounded.Refresh, "刷新", { model.videos.refresh() }) })
  }) { padding ->
    val activation = LocalPageActivation.current ?: return@PageScaffold
    val edge = PageEdge
    val top = padding.calculateTopPadding()
    Row(Modifier.fillMaxSize().padding(horizontal = edge), Arrangement.spacedBy(36.dp)) {
      Column(Modifier.weight(.76f).fillMaxHeight().verticalScroll(left).padding(top = top + 6.dp, bottom = padding.calculateBottomPadding()), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        // 视频和收藏夹封面用同一块地方，放起来就盖在封面上。
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).onGloballyPositioned { region = frame.boundsOf(it) }.sharedArtworkTarget(art, corner).clip(RoundedCornerShape(FeatureCorner))) {
          FolderArtwork(route.coverUrl.ifBlank { state.items.firstOrNull()?.coverUrl.orEmpty() })
        }
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
          Text(route.folder.title, Modifier, style = EditorialTitle, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
          val playing = stage.current
          Text(if (playing == null) note else "正在看  ${playing.title}", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.fillMaxWidth().widthIn(max = 420.dp)) { FolderControls(stage, state.items.isNotEmpty()) }
      }
      Box(Modifier.weight(1f)) {
        PagedGrid(model.videos, PaddingValues(top = top + 6.dp, bottom = padding.calculateBottomPadding() + 60.dp), FeedCard::aid, grid = grid, cells = TwoColumns,
          empty = if (keyword.isBlank()) "收藏夹是空的" else "没有找到", refreshable = false, ready = activation.mounted) { card ->
          Box(Modifier.pageReveal(activation.progress)) {
            VideoCard(card, { stage.select(card) }, onLongClick = { overlay.videoPanel(card, stage.stack, extra = extra(card)) })
          }
        }
      }
    }
    // 放过视频以后，眼前那张已经不是收藏夹的封面：从眼前这张起飞，途中化成卡片上那张。
    FlyingPlaylistArtwork(art, route.coverUrl.ifBlank { state.items.firstOrNull()?.coverUrl.orEmpty() }, sharp = true) {
      FolderStageLayer(stage, frame, { !left.canScrollBackward }) { region }
    }
  }
}

private val TwoColumns = FitCells(2, 4000.dp)
