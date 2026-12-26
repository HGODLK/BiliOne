package com.biliss.feature.offline

import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.offline.OfflineItem
import com.biliss.core.offline.OfflineKind
import com.biliss.core.offline.OfflineRequest
import kotlinx.coroutines.flow.filter

/** 在合集里就列出整个合集，否则列出全部分 P。 */
internal fun videoTargets(info: VideoInfo): List<OfflineRequest> {
  val collection = info.collection
  val episodes = collection?.sections?.flatMap { it.episodes }?.ifEmpty { null } ?: collection?.episodes.orEmpty()
  if (collection != null && episodes.isNotEmpty()) return episodes.distinctBy { it.cid }.mapIndexed { index, item ->
    OfflineRequest(OfflineKind.VIDEO, collection.title.ifBlank { info.title }, item.title, item.coverUrl.ifBlank { info.coverUrl }, item.bvid, item.aid, item.cid, index + 1,
      item.durationSeconds * 1000, collectionId = collection.id, uploader = item.uploaderName.ifBlank { info.uploaderName })
  }
  return info.pages.ifEmpty { listOf(VideoPage(1, info.cid, info.title, info.durationSeconds)) }.map {
    OfflineRequest(OfflineKind.VIDEO, info.title, it.part, info.coverUrl, info.bvid, info.aid, it.cid, it.page, it.durationSeconds * 1000, uploader = info.uploaderName)
  }
}

/** 正片在前，花絮、预告等接在后面。番剧影视一律按会员内容绑定账号。 */
internal fun seasonTargets(season: BangumiSeason): List<OfflineRequest> =
  (season.episodes + season.sections.flatMap { it.episodes }).distinctBy { it.id }.mapIndexed { index, item ->
    OfflineRequest(OfflineKind.BANGUMI, season.title, episodeName(item, season.seasonType), item.coverUrl.ifBlank { season.coverUrl }, item.bvid, item.aid, item.cid, index + 1,
      item.durationSeconds * 1000, seasonId = season.seasonId, seasonType = season.seasonType, episodeId = item.id, requiresVip = true)
  }

private fun episodeName(item: BangumiEpisode, type: Int): String {
  val name = item.title.trim()
  val number = if (name.isNotEmpty() && name.all(Char::isDigit)) "第$name${if (type == 0 || type == 1 || type == 4) "话" else "集"}" else name
  return listOf(number, item.longTitle.trim()).filter(String::isNotBlank).joinToString("  ")
}

/** 同一合集、同一稿件的多个分 P、同一季各成一组，保持原有顺序。 */
internal fun groupItems(items: List<OfflineItem>): List<List<OfflineItem>> = items.groupBy {
  val request = it.entry.request
  when {
    request.kind == OfflineKind.BANGUMI -> "season:${request.seasonId}"
    request.collectionId > 0 -> "collection:${request.collectionId}"
    else -> "video:${request.bvid}"
  }
}.values.map { group -> group.sortedBy { it.entry.request.number } }.sortedByDescending { group -> group.maxOf { it.entry.createdAt } }

/** 按码率估算占用；接口没给码率时返回 0。 */
internal fun estimateBytes(videoBits: Long, audioBits: Long, durationMs: Long): Long = if (videoBits <= 0) 0L else (videoBits + audioBits) / 8 * (durationMs / 1000)
