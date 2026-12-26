package com.biliss.feature.bangumi

import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiExploreItem
import com.biliss.core.bili.BangumiExplorePage
import com.biliss.core.bili.BangumiExploreSection
import com.biliss.core.bili.BangumiExploreSectionKind
import com.biliss.core.bili.BangumiRecommendation
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.BangumiTimetableDay
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.plainTitle
import kotlinx.coroutines.flow.filter

/** 一个频道从上到下：头图只推一部，几排各讲一件事，最后一个推荐流铺成网格。 */
internal class ChannelLayout(val hero: BangumiExploreItem?, val shelves: List<BangumiExploreSection>, val feed: BangumiExploreSection?)

internal fun layoutOf(page: BangumiExplorePage): ChannelLayout {
  // “正在追”自己另有一排，时间表单独取，都不用这里的。
  val sections = page.sections.filter { it.items.isNotEmpty() && it.kind != BangumiExploreSectionKind.TIMELINE && !it.watching() }
  val hot = sections.firstOrNull { it.kind == BangumiExploreSectionKind.HOT }
  val hero = page.banner.firstOrNull() ?: hot?.items?.firstOrNull() ?: sections.firstOrNull()?.items?.firstOrNull()
  val feed = sections.lastOrNull { it.kind == BangumiExploreSectionKind.FEED }
  val follows = page.category == BangumiExploreCategory.ANIME || page.category == BangumiExploreCategory.GUOCHUANG || page.category == BangumiExploreCategory.MOVIE
  val shelves = sections.filter { it !== feed }.map { section -> if (section === hot) section.copy(items = section.items.filterNot { it.sameWork(hero) }) else section }.filter { it.items.isNotEmpty() }
  // 追更和挑片先看排行，其余频道照服务端的顺序。
  return ChannelLayout(hero, if (follows) shelves.sortedBy { if (it.kind == BangumiExploreSectionKind.RANKING) 0 else 1 } else shelves, feed)
}

private fun BangumiExploreItem.sameWork(other: BangumiExploreItem?) = other != null && (seasonId > 0 && seasonId == other.seasonId || episodeId > 0 && episodeId == other.episodeId)

private fun BangumiExploreSection.watching() = title.contains("正在追") || title.contains("继续看")

internal fun BangumiExploreItem.route() = Route.Bangumi(seasonId, episodeId, plainTitle(title), coverUrl)

internal fun BangumiExploreItem.score(): String = rating?.takeIf { it > 0 }?.let { "%.1f".format(it) }.orEmpty()

/** 追更的频道突出第几话，挑片的频道突出评分。 */
internal fun BangumiExploreItem.highlight(category: BangumiExploreCategory): String = when (category) {
  BangumiExploreCategory.ANIME, BangumiExploreCategory.GUOCHUANG -> update.removePrefix("更新至")
  BangumiExploreCategory.VARIETY -> score().ifBlank { update.removePrefix("更新至") }
  else -> score()
}

internal fun BangumiTimetableDay.name(): String = if (today) "今天" else "周" + "一二三四五六日".getOrElse(weekday - 1) { ' ' }

/** 电影索引里的类型编号。 */
internal val MovieGenres = listOf("剧情" to "10050", "喜剧" to "10051", "动作" to "10053", "科幻" to "10023", "悬疑" to "10057", "爱情" to "10052", "动画" to "10059", "犯罪" to "10055")

/** 本期推荐里的一部，资料已经齐了。 */
class CoverItem(val id: String, val title: String, val note: String, val banner: String, val poster: String, val route: Route, val highlight: String = "", val summary: String = "")

internal fun BangumiRecommendation.coverItem(season: BangumiSeason?): CoverItem? {
  val picture = bannerUrl.ifBlank { cardUrl }
  val title = plainTitle(title)
  // 直播类活动点开进直播间；认不出房间号的不放。
  if (isLive) {
    val room = Regex("live\\.bilibili\\.com/(?:h5/)?(\\d+)").find(targetUrl)?.groupValues?.get(1)?.toLongOrNull() ?: return null
    return CoverItem(stableId, title, "直播", picture, "", Route.Live(room, title, picture))
  }
  if (season == null || seasonId <= 0 && episodeId <= 0) return null
  return CoverItem(stableId, title, (listOf(season.typeName) + season.styles.take(3) + season.publishText).filter(String::isNotBlank).joinToString("  ·  "), picture, season.coverUrl,
    Route.Bangumi(seasonId, episodeId, title, picture), season.rating?.let { "$it 分" }.orEmpty(), season.evaluate.trim())
}
