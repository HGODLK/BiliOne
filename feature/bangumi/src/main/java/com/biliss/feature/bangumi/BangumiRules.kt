package com.biliss.feature.bangumi

import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiIndexQuery
import com.biliss.core.bili.BangumiSeason
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter

/** 单集标题：番剧按“话”，影视按“集”，纯数字补成“第 N 话”。 */
fun BangumiEpisode.label(seasonType: Int): String {
  val unit = if (seasonType == 1 || seasonType == 4 || seasonType == 0) "话" else "集"
  val name = title.trim()
  return if (name.isNotEmpty() && name.all(Char::isDigit)) "第${name}$unit" else name
}

fun BangumiEpisode.fullTitle(seasonType: Int): String = listOf(label(seasonType), longTitle.trim()).filter(String::isNotBlank).joinToString("  ")

/** 超过这么多集才给数字方格；每段最多列这么多集。 */
internal const val FewEpisodes = 8
internal const val RangeSize = 100
internal const val NumbersPerRow = 6

internal fun List<BangumiEpisode>.pages(): Int = (size + RangeSize - 1) / RangeSize

internal fun List<BangumiEpisode>.page(index: Int): List<BangumiEpisode> = drop(index * RangeSize).take(RangeSize)

/** 输的是集数就把那一集放最前面，其余按标题和集数里包含的找。 */
internal fun BangumiSeason.matching(word: String): List<BangumiEpisode> {
  val exact = episodes.filter { it.title.trim() == word || word.toIntOrNull() != null && it.title.trim().toIntOrNull() == word.toIntOrNull() }
  return (exact + episodes.filter { it.title.contains(word, true) || it.longTitle.contains(word, true) }).distinctBy { it.id }
}

fun BangumiSeason.isMovie(): Boolean = seasonType == 2 || typeName.contains("电影") || styles.any { it.contains("电影") || it.contains("剧场版") }

internal fun BangumiSeason.find(episodeId: Long): BangumiEpisode? = episodes.firstOrNull { it.id == episodeId } ?: sections.firstNotNullOfOrNull { section -> section.episodes.firstOrNull { it.id == episodeId } }

/** 当前集所在的那一组：正片按正片连播，花絮只在自己的分组里往下走。 */
fun BangumiSeason.group(episodeId: Long): List<BangumiEpisode> =
  if (episodes.any { it.id == episodeId }) episodes else sections.firstOrNull { section -> section.episodes.any { it.id == episodeId } }?.episodes.orEmpty()

fun BangumiSeason.next(episodeId: Long): BangumiEpisode? = group(episodeId).let { list ->
  val index = list.indexOfFirst { it.id == episodeId }
  if (index < 0) null else list.getOrNull(index + 1)
}

/** 指定的集、服务端看到的集、本机上次看的集，都没有就从第一集开始。 */
internal fun BangumiSeason.entry(requested: Long, watched: Long, local: Long): BangumiEpisode? =
  listOf(requested, watched, local).filter { it > 0 }.firstNotNullOfOrNull(::find) ?: episodes.firstOrNull() ?: sections.firstNotNullOfOrNull { it.episodes.firstOrNull() }

/** 索引的一项筛选条件。 */
internal enum class IndexFilter(val title: String) { TYPE("类型"), LANGUAGE("配音"), AREA("地区"), FINISHED("状态"), COPYRIGHT("版权"), PAYMENT("付费"), MONTH("季度"), YEAR("年份"), STYLE("风格") }

/** 只列出取值确认过的条件；没确认过的宁可不给，也不编一个传上去。 */
internal fun filtersOf(category: BangumiExploreCategory): List<IndexFilter> = when (category) {
  BangumiExploreCategory.ANIME -> IndexFilter.entries
  BangumiExploreCategory.GUOCHUANG -> listOf(IndexFilter.TYPE, IndexFilter.FINISHED, IndexFilter.COPYRIGHT, IndexFilter.PAYMENT, IndexFilter.YEAR)
  BangumiExploreCategory.VARIETY -> listOf(IndexFilter.PAYMENT)
  else -> listOf(IndexFilter.PAYMENT, IndexFilter.YEAR)
}

private fun BangumiExploreCategory.byRelease() = this == BangumiExploreCategory.MOVIE || this == BangumiExploreCategory.TV || this == BangumiExploreCategory.DOCUMENTARY

internal fun IndexFilter.options(category: BangumiExploreCategory, thisYear: Int): List<Pair<String, String>> = listOf("全部" to "-1") + when (this) {
  IndexFilter.TYPE -> listOf("正片" to "1", "电影" to "2", "其他" to "3")
  IndexFilter.LANGUAGE -> listOf("原声" to "1", "中文配音" to "2")
  IndexFilter.AREA -> listOf("日本" to "2", "美国" to "3", "其他" to (1..70).filterNot { it == 2 || it == 3 }.joinToString(","))
  IndexFilter.FINISHED -> listOf("完结" to "1", "连载" to "0")
  IndexFilter.COPYRIGHT -> listOf("独家" to "3", "其他" to "1,2,4")
  IndexFilter.PAYMENT -> listOf("免费" to "1", "付费" to "2,6", "大会员" to "4,6")
  IndexFilter.MONTH -> listOf("1月" to "1", "4月" to "4", "7月" to "7", "10月" to "10")
  IndexFilter.YEAR -> if (category.byRelease()) (thisYear downTo 2010).map { "$it" to "[$it-01-01 00:00:00,${it + 1}-01-01 00:00:00)" }
    else (thisYear downTo 2015).map { "$it" to "[$it,${it + 1})" } + listOf("2014-2010" to "[2010,2015)", "2009-2005" to "[2005,2010)", "2004-2000" to "[2000,2005)",
      "90年代" to "[1990,2000)", "80年代" to "[1980,1990)", "更早" to "[,1980)")
  IndexFilter.STYLE -> STYLES.mapIndexed { index, name -> name to "${10010 + index}" }
}

/** 编号从 10010 起连续。 */
private val STYLES = ("原创 漫画改 小说改 游戏改 特摄 布袋戏 热血 穿越 奇幻 战斗 搞笑 日常 科幻 萌系 治愈 校园 少儿 泡面 恋爱 少女 魔法 冒险 历史 架空 机战 神魔 " +
  "声控 运动 励志 音乐 推理 社团 智斗 催泪 美食 偶像 乙女 职场").split(' ')

internal fun BangumiIndexQuery.value(filter: IndexFilter, category: BangumiExploreCategory): String = when (filter) {
  IndexFilter.TYPE -> seasonVersion
  IndexFilter.LANGUAGE -> spokenLanguageType
  IndexFilter.AREA -> area
  IndexFilter.FINISHED -> isFinish
  IndexFilter.COPYRIGHT -> copyright
  IndexFilter.PAYMENT -> seasonStatus
  IndexFilter.MONTH -> seasonMonth
  IndexFilter.YEAR -> if (category.byRelease()) releaseDate else year
  IndexFilter.STYLE -> styleId
}

internal fun BangumiIndexQuery.with(filter: IndexFilter, category: BangumiExploreCategory, value: String): BangumiIndexQuery = when (filter) {
  IndexFilter.TYPE -> copy(seasonVersion = value)
  IndexFilter.LANGUAGE -> copy(spokenLanguageType = value)
  IndexFilter.AREA -> copy(area = value)
  IndexFilter.FINISHED -> copy(isFinish = value)
  IndexFilter.COPYRIGHT -> copy(copyright = value)
  IndexFilter.PAYMENT -> copy(seasonStatus = value)
  IndexFilter.MONTH -> copy(seasonMonth = value)
  IndexFilter.YEAR -> if (category.byRelease()) copy(releaseDate = value) else copy(year = value)
  IndexFilter.STYLE -> copy(styleId = value)
}
