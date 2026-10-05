package dev.openbili.webdemo.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.openbili.webdemo.api.VideoCollectionEpisode
import dev.openbili.webdemo.api.VideoInfo
import dev.openbili.webdemo.api.VideoPage
import dev.openbili.webdemo.feed.CoverImage
import dev.openbili.webdemo.ui.controlFocusOutline

/** 评论窗格内的选集面板：共享原位切换行为，使用适合窄栏的单列内容。 */
@Composable
internal fun VideoSelectionPanel(
  info: VideoInfo,
  currentCid: Long,
  selectedGroupKey: String?,
  openingId: Int,
  loading: Boolean,
  controlEnabled: Boolean,
  onGroupSelected: (String) -> Unit,
  onDismiss: () -> Unit,
  onPageSelected: (VideoPage) -> Unit,
  onEpisodeSelected: (VideoCollectionEpisode) -> Unit,
) {
  val groups = remember(info) { videoSelectionGroups(info.bvid, info.pages, info.collection) }
  val group = groups.firstOrNull { it.key == selectedGroupKey } ?: groups.firstOrNull()
  val episodes = info.collection?.episodes.orEmpty()
  val selectedEpisode = episodes.getOrNull(collectionSelectedIndex(episodes, info.bvid, currentCid))
  val selectedPageIndex = info.pages.indexOfFirst { it.cid == currentCid }
  val showingPages = group?.pages?.isNotEmpty() == true
  val pageCounts = rememberCollectionPageCounts(info)
  val progress =
    if (!showingPages && info.collection != null) {
      selectionProgressText(collectionSelectedIndex(episodes, info.bvid, currentCid), episodes.size)
    } else selectionProgressText(selectedPageIndex, info.pages.size)
  val backFocus = remember { FocusRequester() }
  val precedingContextPx = with(LocalDensity.current) { 24.dp.roundToPx() }
  LaunchedEffect(controlEnabled, loading) {
    if (controlEnabled && loading) {
      withFrameNanos {}
      backFocus.requestFocus()
    }
  }
  Surface(
    modifier =
      Modifier.fillMaxSize()
        .then(
          if (controlEnabled)
            Modifier.focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
          else Modifier
        ),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
    border = BorderStroke(.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .72f)),
  ) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onDismiss,
          modifier =
            Modifier.focusRequester(backFocus)
              .controlFocusOutline(
                CircleShape,
                MaterialTheme.colorScheme.primary,
                enabled = controlEnabled,
              ),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription =
              if (controlEnabled && showingPages && info.collection != null) "返回合集"
              else "收起选集，返回评论",
          )
        }
        Column(Modifier.weight(1f)) {
          Text(
            if (showingPages) info.title else info.collection?.title ?: "视频选集",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            "${if (showingPages) "分 P" else "合集"} $progress",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (groups.size > 1 && group != null) {
        VideoSelectionGroups(groups, group.key, controlEnabled, onGroupSelected)
      }
      Box(Modifier.fillMaxWidth().height(4.dp)) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
      }
      if (group != null) {
        val selectedIndex =
          if (group.pages.isNotEmpty()) {
            group.pages.indexOfFirst { it.cid == currentCid }
          } else
            group.episodes.indexOfFirst {
              selectedEpisode != null &&
                collectionEpisodeKey(it) == collectionEpisodeKey(selectedEpisode)
            }
        val listState = rememberLazyListState()
        val itemFocus = remember(group.key) { FocusRequester() }
        LaunchedEffect(group.key, info.bvid, currentCid, openingId, controlEnabled, loading) {
          listState.scrollToItem(selectedIndex.coerceAtLeast(0), -precedingContextPx)
          if (controlEnabled && !loading) {
            withFrameNanos {}
            itemFocus.requestFocus()
          }
        }
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f),
          state = listState,
          contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (group.pages.isNotEmpty()) {
            items(group.pages, key = { "page:${it.cid}" }) { page ->
              val selected = page.cid == currentCid
              SelectionRow(
                selected,
                controlEnabled,
                !loading,
                { if (!selected) onPageSelected(page) },
                focusRequester =
                  itemFocus.takeIf {
                    page == group.pages.getOrNull(selectedIndex.coerceAtLeast(0))
                  },
              ) {
                Row(
                  Modifier.fillMaxWidth().padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    "P${page.page}",
                    Modifier.width(44.dp),
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Column(Modifier.weight(1f)) {
                    Text(
                      page.part.ifBlank { "第 ${page.page} P" },
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    SelectionRowDetail(page.durationSeconds, selected)
                  }
                }
              }
            }
          } else {
            items(group.episodes, key = ::collectionEpisodeKey) { episode ->
              LaunchedEffect(pageCounts, episode.bvid) { pageCounts.load(episode.bvid) }
              val selected =
                selectedEpisode != null &&
                  collectionEpisodeKey(episode) == collectionEpisodeKey(selectedEpisode)
              SelectionRow(
                selected,
                controlEnabled,
                !loading,
                { onEpisodeSelected(episode) },
                focusRequester =
                  itemFocus.takeIf {
                    episode == group.episodes.getOrNull(selectedIndex.coerceAtLeast(0))
                  },
              ) {
                Row(
                  Modifier.fillMaxWidth().padding(10.dp),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  CoverImage(
                    coverUrl = episode.coverUrl,
                    modifier = Modifier.width(88.dp),
                    shape = RoundedCornerShape(10.dp),
                  )
                  Column(Modifier.weight(1f)) {
                    Text(
                      episode.title,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    SelectionRowDetail(episode.durationSeconds, selected, pageCounts[episode.bvid])
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SelectionRow(
  selected: Boolean,
  controlEnabled: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  focusRequester: FocusRequester? = null,
  content: @Composable () -> Unit,
) {
  val shape = RoundedCornerShape(16.dp)
  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .heightIn(min = 56.dp)
        .semantics { this.selected = selected }
        .controlFocusOutline(shape, MaterialTheme.colorScheme.primary, enabled = controlEnabled)
        .clickable(enabled = enabled, onClick = onClick),
    shape = shape,
    color =
      if (selected) MaterialTheme.colorScheme.primaryContainer
      else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .54f),
    content = content,
  )
}

@Composable
private fun SelectionRowDetail(durationSeconds: Long, selected: Boolean, pageCount: Int? = null) {
  Text(
    buildString {
      append(formatPlayerTime(durationSeconds * 1000L))
      if (pageCount != null) {
        append(if (pageCount > 0) " · 共 $pageCount P" else " · 分 P 数暂不可用")
      }
      if (selected) append(" · 播放中")
    },
    style = MaterialTheme.typography.labelMedium,
    color =
      if (selected) MaterialTheme.colorScheme.primary
      else MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun VideoSelectionGroups(
  groups: List<VideoSelectionGroup>,
  selectedKey: String,
  controlEnabled: Boolean,
  onSelected: (String) -> Unit,
) {
  val shape = RoundedCornerShape(12.dp)
  if (groups.size <= 4) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedKey) {
      listState.scrollToItem(groups.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0))
    }
    LazyRow(
      state = listState,
      contentPadding = PaddingValues(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(groups, key = VideoSelectionGroup::key) { group ->
        FilterChip(
          selected = group.key == selectedKey,
          onClick = { onSelected(group.key) },
          label = { Text(group.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier =
            Modifier.heightIn(min = 48.dp)
              .widthIn(max = 200.dp)
              .controlFocusOutline(
                shape,
                MaterialTheme.colorScheme.primary,
                enabled = controlEnabled,
              ),
        )
      }
    }
  } else {
    var menuExpanded by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 12.dp)) {
      TextButton(
        onClick = { menuExpanded = true },
        modifier =
          Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .controlFocusOutline(
              shape,
              MaterialTheme.colorScheme.primary,
              enabled = controlEnabled,
            ),
      ) {
        Text(
          groups.first { it.key == selectedKey }.title,
          Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Default.ExpandMore, contentDescription = "切换分组")
      }
      DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
        groups.forEach { group ->
          DropdownMenuItem(
            text = { Text("${group.title} · ${group.subtitle}") },
            onClick = {
              onSelected(group.key)
              menuExpanded = false
            },
            modifier = Modifier.semantics { selected = group.key == selectedKey },
          )
        }
      }
    }
  }
}
