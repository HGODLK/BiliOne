package com.biliss.core.navigation

import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.bili.VideoPage
import kotlinx.coroutines.flow.drop

/** 从小小一块走满整屏的目的地，用时长一些。 */
interface StageRoute

/** 带播放舞台的目的地。 */
interface PlayerRoute : StageRoute


/** 从整张卡片展开、文字和图各走各的目的地；只有图文动态。 */
interface PartsRoute

/** 不铺满整屏、自己画一块玻璃的目的地；底下那页照常显示。 */
interface FloatingRoute

/**
 * 从一张封面或头像长成的页面，动法和 MusicOne 的歌单一样：卡片上的字先淡掉，页面排好才起飞，只有封面在飞；
 * 正文跟着页面显出、上浮，返回原路倒走，封面落稳以后字再显出来。
 */
interface CoverRoute

/** 所有可以叠进页面栈的目的地。新增页面只加一个类型，并在 app 的 AppRoot 里接上。 */
sealed interface Route {
  /** [page] 非空时直接播放指定分 P；[startPositionMs] 大于 0 时覆盖历史进度。 */
  data class Video(
    val card: FeedCard,
    val page: VideoPage? = null,
    val startPositionMs: Long = 0L,
    val comment: CommentNavigationTarget? = null,
  ) : Route, PlayerRoute, CoverRoute {
    val url: String
      get() = if (card.bvid.isNotBlank()) "https://www.bilibili.com/video/${card.bvid}"
        else "https://www.bilibili.com/video/av${card.aid}"
  }

  /** 番剧、电影、电视剧等；季和集至少给一个。 */
  data class Bangumi(val seasonId: Long, val episodeId: Long = 0L, val title: String = "", val coverUrl: String = "") : Route, PlayerRoute, CoverRoute

  data class Live(val roomId: Long, val title: String = "", val coverUrl: String = "", val anchor: String = "", val face: String = "") : Route, PlayerRoute, CoverRoute

  data class Space(val mid: Long, val name: String = "", val face: String = "", val vip: Boolean? = null) : Route, CoverRoute

  data class Article(val item: ArticleItem, val comment: CommentNavigationTarget? = null) : Route, CoverRoute

  /** [item] 只有编号（作者为空）时由页面自己取；[comment] 是进去就展开的那条评论。 */
  data class Dynamic(val item: SpaceDynamicItem, val comment: CommentNavigationTarget? = null) : Route, PartsRoute

  data class Search(val query: String = "") : Route, FloatingRoute

  /** 番剧自己的搜索页，没输字就是逛全部。 */
  data class BangumiSearch(val category: BangumiExploreCategory) : Route, StageRoute

  data class Chat(val mid: Long, val name: String, val face: String, val fromSession: Boolean = false) : Route, CoverRoute

  /** 合集或系列里的全部视频。 */
  data class Collection(val mid: Long, val card: SpaceContentCard) : Route, CoverRoute

  data class Folder(val folder: FavoriteFolder, val coverUrl: String = "") : Route, CoverRoute

  data object History : Route

  data object WatchLater : Route

  data object Following : Route

  data object Messages : Route

  data object Offline : Route

  data object Settings : Route, StageRoute

  /** 公共组件的样板页，从设置的“关于”进。 */
  data object Components : Route

  data object Login : Route
}

/** 只知道 BV/av 号时的占位卡片，其余资料由视频页自行补齐。 */
fun videoStub(id: String, title: String = "", coverUrl: String = "", cid: Long = 0L): FeedCard =
  FeedCard(
    aid = if (id.startsWith("av", true)) id.drop(2).toLongOrNull() ?: 0L else 0L,
    bvid = if (id.startsWith("BV")) id else "", cid = cid, title = title, coverUrl = coverUrl, uploaderName = "",
    uploaderFace = "", uploaderMid = 0L, playCount = 0L, danmakuCount = 0L, durationSeconds = 0L, pubdate = 0L)
