package com.biliss.feature.bangumi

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverImage
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.Pill
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.anchored
import com.biliss.core.design.formatDuration
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.pageReveal
import kotlinx.coroutines.flow.filter

/** 换季度的玻璃胶囊，只有一季时不出现。 */
@Composable
internal fun SeasonCapsule(season: BangumiSeason, model: BangumiViewModel, modifier: Modifier = Modifier) {
  if (season.seasons.size < 2) return
  val overlay = LocalOverlay.current
  val current = season.seasons.firstOrNull { it.seasonId == season.seasonId }?.title ?: "季度"
  Row(modifier.anchored { at -> overlay.menu("季度", at, season.seasons.map { MenuOption(it.title, selected = it.seasonId == season.seasonId) { model.openSeason(it.seasonId) } }) }
    .height(ControlSize.Normal).glass(CircleShape, GlassTone.BAR).padding(start = 18.dp, end = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    Text(current, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(IconSize.Small))
  }
}

/** 右侧的选集：一集一行，集数多可以换成数字方格；花絮接在正片后面。打开时停在正在播放的一集附近。 */
@Composable
internal fun EpisodesPane(scope: BangumiBodyScope, padding: PaddingValues) {
  val season = scope.state.season ?: return
  val playing = scope.state.episode?.id ?: 0L
  val panes = scope.panes
  val numbers = panes.numbers(season)
  val range = panes.range(season, playing)
  val shown = remember(season, range) { season.episodes.page(range) }
  val extras = remember(season) { season.sections.filter { it.episodes.isNotEmpty() } }
  LaunchedEffect(season.seasonId, numbers) {
    val at = shown.indexOfFirst { it.id == playing }
    if (at > 3) panes.episodes.scrollToItem(at)
  }
  LazyVerticalGrid(if (numbers) GridCells.Adaptive(62.dp) else GridCells.Fixed(1), Modifier.fillMaxSize().pageReveal(scope.activation.progress), panes.episodes, padding,
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (season.episodes.isNotEmpty()) item(key = "main", span = { GridItemSpan(maxLineSpan) }) { EpisodesTitle(season, panes, range, numbers) }
    items(shown, key = { it.id }, contentType = { numbers }) {
      if (numbers) EpisodeNumber(it, season, it.id == playing, Modifier.animateItem()) { scope.model.play(it) }
      else EpisodeRow(it, season, it.id == playing, Modifier.animateItem()) { scope.model.play(it) }
    }
    extras.forEach { group ->
      item(key = "group${group.id}", span = { GridItemSpan(maxLineSpan) }) { Text(group.title, Modifier.padding(top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
      items(group.episodes, key = { "${group.id}/${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { EpisodeRow(it, season, it.id == playing) { scope.model.play(it) } }
    }
  }
}

@Composable
private fun EpisodesTitle(season: BangumiSeason, panes: BangumiPanes, range: Int, numbers: Boolean) = Column(Modifier.padding(bottom = 2.dp), Arrangement.spacedBy(6.dp)) {
  Row(Modifier.fillMaxWidth().height(ControlSize.Small), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text("正片 · ${season.episodes.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (season.episodes.size > FewEpisodes) StyleSwitch(numbers) { panes.compact = !numbers }
  }
  Ranges(season, range) { panes.picked = it }
}

/** 两种排法来回换，图标表示点了会变成什么。 */
@Composable
internal fun StyleSwitch(numbers: Boolean, onClick: () -> Unit) =
  SwapIcon(if (numbers) Icons.AutoMirrored.Rounded.FormatListBulleted else Icons.Rounded.GridView, if (numbers) "一集一行" else "数字方格",
    Modifier.pressable(onClick = onClick).padding(8.dp).size(IconSize.Normal), MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Ranges(season: BangumiSeason, current: Int, onPick: (Int) -> Unit) {
  val pages = season.episodes.pages()
  if (pages < 2) return
  val list = rememberLazyListState((current - 1).coerceAtLeast(0))
  ShelfRow(state = list, gap = 2.dp) {
    items(pages) { index -> Pill("${index * RangeSize + 1}-${minOf((index + 1) * RangeSize, season.episodes.size)}", index == current) { onPick(index) } }
  }
}

/** 竖屏的选集：页面里只有一排横滑，点“全部”从底下拉出抽屉。 */
internal fun LazyListScope.episodes(scope: BangumiBodyScope, season: BangumiSeason, reveal: Modifier) {
  if (season.episodes.size < 2 && season.seasons.size < 2) return
  item(key = "episodes") {
    Column(reveal.padding(top = 20.dp)) {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text("选集", style = MaterialTheme.typography.titleLarge)
        SeasonCapsule(season, scope.model)
        Spacer(Modifier.weight(1f))
        Text("全部 ${season.episodes.size}", Modifier.pressable { scope.panes.drawer.open() }.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
      }
      EpisodeStrip(scope, null, season.episodes, Modifier.padding(top = 10.dp))
    }
  }
}

@Composable
internal fun EpisodeStrip(scope: BangumiBodyScope, title: String?, group: List<BangumiEpisode>, modifier: Modifier = Modifier) {
  val season = scope.state.season ?: return
  val current = group.indexOfFirst { it.id == scope.state.episode?.id }
  val list = rememberLazyListState((current - 1).coerceAtLeast(0))
  LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 1).coerceAtLeast(0)) }
  Column(modifier, Arrangement.spacedBy(12.dp)) {
    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    ShelfRow(state = list) { items(group, key = { it.id }) { EpisodeCell(it, season, it.id == scope.state.episode?.id, Modifier.width(156.dp)) { scope.model.play(it) } } }
  }
}

@Composable
private fun playingState(playing: Boolean) = animateFloatAsState(if (playing) 1f else 0f, motionTween(), label = "episode")

@Composable
internal fun EpisodeRow(episode: BangumiEpisode, season: BangumiSeason, playing: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by playingState(playing)
  Row(modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = onClick).background(colors.primary.copy(alpha = .12f * on), RoundedCornerShape(Corner.Card)).padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(Corner.Thumb))) { CoverImage(episode.coverUrl, Modifier.matchParentSize(), 336, 189) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(episode.label(season.seasonType).ifBlank { season.title }, Modifier.weight(1f), color = if (playing) colors.primary else colors.onSurface, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (episode.durationSeconds > 0) Text(formatDuration(episode.durationSeconds), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
      }
      if (episode.longTitle.isNotBlank()) Text(episode.longTitle, color = if (playing) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
internal fun EpisodeNumber(episode: BangumiEpisode, season: BangumiSeason, playing: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by playingState(playing)
  Box(modifier.height(48.dp).pressable(onClick = onClick).background(colors.onSurface.copy(alpha = .06f * (1f - on)), RoundedCornerShape(Corner.Thumb)).background(colors.primary.copy(alpha = on), RoundedCornerShape(Corner.Thumb)).padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center) {
    Text(episode.title.ifBlank { episode.label(season.seasonType) }, color = if (playing) Color.White else colors.onSurface, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun EpisodeCell(episode: BangumiEpisode, season: BangumiSeason, playing: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by playingState(playing)
  Column(modifier.pressable(pressedScale = .97f, onClick = onClick), Arrangement.spacedBy(6.dp)) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(RowCoverCorner)).drawWithContent {
      drawContent()
      if (on > 0f) drawRoundRect(colors.primary, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(RowCoverCorner.toPx()), Stroke(2.dp.toPx()), on)
    }) {
      CoverImage(episode.coverUrl, Modifier.matchParentSize(), 336, 189)
      if (episode.durationSeconds > 0) Text(formatDuration(episode.durationSeconds), Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = .5f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
    Text(episode.fullTitle(season.seasonType).ifBlank { season.title }, color = if (playing) colors.primary else colors.onSurface, style = MaterialTheme.typography.bodyMedium,
      fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}
