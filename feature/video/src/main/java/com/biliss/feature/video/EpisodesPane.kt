package com.biliss.feature.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.VideoCollectionEpisode
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.design.BiliPink
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverImage
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatDuration
import com.biliss.core.design.pressable

private sealed interface EpisodeEntry {
  val key: String

  data class Heading(val text: String, override val key: String) : EpisodeEntry
  data class Part(val page: VideoPage) : EpisodeEntry { override val key = "p${page.cid}" }
  data class Video(val episode: VideoCollectionEpisode) : EpisodeEntry { override val key = "e${episode.bvid}" }
}

/** 分 P 在前，合集按分组在后；打开时滚到正在播放的一项。 */
@Composable
internal fun EpisodesPane(info: VideoInfo, page: VideoPage?, list: LazyListState, padding: PaddingValues,
  onPage: (VideoPage) -> Unit, onEpisode: (VideoCollectionEpisode) -> Unit) {
  val entries = remember(info) {
    buildList {
      if (info.pages.size > 1) {
        add(EpisodeEntry.Heading("分 P · ${info.pages.size}", "pages"))
        info.pages.forEach { add(EpisodeEntry.Part(it)) }
      }
      info.collection?.let { collection ->
        val sections = collection.sections.filter { it.episodes.isNotEmpty() }
        if (sections.isEmpty()) {
          add(EpisodeEntry.Heading("${collection.title} · ${collection.episodes.size}", "collection"))
          collection.episodes.distinctBy { it.bvid }.forEach { add(EpisodeEntry.Video(it)) }
        } else sections.forEach { section ->
          add(EpisodeEntry.Heading(if (sections.size == 1) "${collection.title} · ${section.episodes.size}" else "${section.title} · ${section.episodes.size}",
            "section${section.id}"))
          section.episodes.forEach { add(EpisodeEntry.Video(it)) }
        }
      }
    }.distinctBy { it.key }
  }
  fun playing(entry: EpisodeEntry) = when (entry) {
    is EpisodeEntry.Part -> entry.page.cid == page?.cid
    is EpisodeEntry.Video -> entry.episode.bvid == info.bvid
    is EpisodeEntry.Heading -> false
  }
  LaunchedEffect(info.bvid) {
    val index = entries.indexOfFirst(::playing)
    if (index > 3) list.scrollToItem(index - 1)
  }
  LazyColumn(Modifier.fillMaxSize(), list, padding) {
    items(entries, key = { it.key }, contentType = { it::class }) { entry ->
      when (entry) {
        is EpisodeEntry.Heading -> Text(entry.text, Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
          style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        is EpisodeEntry.Part -> EpisodeRow("P${entry.page.page}  ${entry.page.part}", formatDuration(entry.page.durationSeconds),
          null, playing(entry)) { onPage(entry.page) }
        is EpisodeEntry.Video -> EpisodeRow(entry.episode.title,
          listOfNotNull(formatDuration(entry.episode.durationSeconds),
            entry.episode.playCount.takeIf { it > 0 }?.let { "${formatCount(it)}播放" }).joinToString("  ·  "),
          entry.episode.coverUrl, playing(entry)) { onEpisode(entry.episode) }
      }
    }
  }
}

@Composable
private fun EpisodeRow(title: String, subtitle: String, coverUrl: String?, playing: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = onClick)
    .background(if (playing) colors.onSurface.copy(alpha = .06f) else Color.Transparent, RoundedCornerShape(Corner.Card))
    .padding(horizontal = 10.dp, vertical = if (coverUrl == null) 11.dp else 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    coverUrl?.let { CoverImage(it, Modifier.width(118.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(Corner.Thumb)), 336, 189) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
      Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (playing) BiliPink else colors.onSurface,
        style = MaterialTheme.typography.titleSmall, fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium)
      Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
  }
}
