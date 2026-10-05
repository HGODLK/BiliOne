package dev.openbili.webdemo.video

import dev.openbili.webdemo.api.VideoCollectionEpisode
import dev.openbili.webdemo.api.VideoPage
import dev.openbili.webdemo.feed.FeedItem

internal data class VideoSelectionGroup(
  val key: String,
  val title: String,
  val subtitle: String,
  val pages: List<VideoPage> = emptyList(),
  val episodes: List<VideoCollectionEpisode> = emptyList(),
)

internal fun videoSelectionGroups(
  currentBvid: String,
  pages: List<VideoPage>,
  collection: dev.openbili.webdemo.api.VideoCollection?,
): List<VideoSelectionGroup> = buildList {
  if (pages.isNotEmpty()) {
    add(
      VideoSelectionGroup(
        key = "pages:$currentBvid",
        title = "分P",
        subtitle = "${pages.size} 个分P",
        pages = pages,
      )
    )
  }
  if (collection != null) {
    val sections = collection.sections.filter { it.episodes.isNotEmpty() }
    if (sections.isEmpty()) {
      add(
        VideoSelectionGroup(
          key = "collection:${collection.id}",
          title = "合集",
          subtitle = "${collection.episodes.size} 个视频",
          episodes = collection.episodes,
        )
      )
    } else {
      sections.forEach { section ->
        add(
          VideoSelectionGroup(
            key = "collection:${collection.id}:${section.id}",
            title = if (sections.size == 1 || section.title == "正片") "合集" else section.title,
            subtitle = "${section.episodes.size} 个视频",
            episodes = section.episodes,
          )
        )
      }
    }
  }
}

internal fun collectionEpisodeKey(episode: VideoCollectionEpisode): String =
  "${episode.bvid}:${episode.cid}"

internal fun collectionEpisodeSelected(
  episode: VideoCollectionEpisode,
  episodes: List<VideoCollectionEpisode>,
  currentBvid: String,
  currentCid: Long,
): Boolean {
  val selected = episodes.getOrNull(collectionSelectedIndex(episodes, currentBvid, currentCid))
  return selected != null && collectionEpisodeKey(selected) == collectionEpisodeKey(episode)
}

/** 合集中的同 BV 分 P 优先按 CID 定位；只有唯一稿件才允许回退到 BV。 */
internal fun collectionSelectedIndex(
  episodes: List<VideoCollectionEpisode>,
  currentBvid: String,
  currentCid: Long,
): Int {
  val exact = episodes.indexOfFirst {
    it.bvid == currentBvid && currentCid > 0L && it.cid == currentCid
  }
  if (exact >= 0) return exact
  val matching = episodes.withIndex().filter { it.value.bvid == currentBvid }
  return matching.singleOrNull()?.index ?: -1
}

internal fun selectionProgressText(index: Int, total: Int): String =
  "(${if (index >= 0) (index + 1).toString() else "—"}/$total)"

/** 先定位当前合集章节；分 P 页签由用户主动切换，纯多 P 视频直接定位分 P。 */
internal fun currentVideoSelectionGroup(
  groups: List<VideoSelectionGroup>,
  currentBvid: String,
  currentCid: Long,
): String? {
  val episodes = groups.flatMap { it.episodes }.distinctBy(::collectionEpisodeKey)
  val selected = episodes.getOrNull(collectionSelectedIndex(episodes, currentBvid, currentCid))
  return groups
    .firstOrNull { group ->
      selected != null &&
        group.episodes.any { collectionEpisodeKey(it) == collectionEpisodeKey(selected) }
    }
    ?.key
    ?: groups.firstOrNull { group -> group.pages.any { it.cid == currentCid } }?.key
    ?: groups.firstOrNull()?.key
}

internal fun feedItemFromCollectionEpisode(episode: VideoCollectionEpisode) =
  FeedItem(
    id = collectionEpisodeKey(episode),
    title = episode.title,
    videoUrl = "https://www.bilibili.com/video/${episode.bvid}",
    coverUrl = episode.coverUrl,
    uploader = episode.uploaderName,
    playCount = formatCompactCount(episode.playCount),
    duration = formatPlayerTime(episode.durationSeconds * 1000L),
    uploaderFace = episode.uploaderFace,
    uploaderMid = episode.uploaderMid,
    danmakuCount = episode.danmakuCount,
    publishedAt = episode.publishedAt,
    playbackPage =
      episode.cid
        .takeIf { it > 0L }
        ?.let { cid ->
          VideoPage(
            page = 1,
            cid = cid,
            part = episode.title,
            durationSeconds = episode.durationSeconds,
          )
        },
  )
