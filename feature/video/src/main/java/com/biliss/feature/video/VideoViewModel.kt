package com.biliss.feature.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliFollowApi
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.VideoCollection
import com.biliss.core.bili.VideoCollectionEpisode
import com.biliss.core.bili.VideoEngagement
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.design.userMessage
import com.biliss.core.navigation.Route
import com.biliss.core.player.Offline
import com.biliss.feature.video.allEpisodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VideoUiState(
  /** 当前播放的稿件；在合集里换集会替换它。 */
  val card: FeedCard,
  val page: VideoPage? = null,
  /** 用户每次主动换集加一，播放器据此重新加载。 */
  val selection: Int = 0,
  val info: VideoInfo? = null,
  val engagement: VideoEngagement = VideoEngagement(),
  val following: Boolean? = null,
  val related: List<FeedCard> = emptyList(),
  val online: String? = null,
  val error: String? = null,
) {
  val url: String
    get() = if (card.bvid.isNotBlank()) "https://www.bilibili.com/video/${card.bvid}" else "https://www.bilibili.com/video/av${card.aid}"
}

/** 要放哪一 P：指定过的优先（从底栏打开时只知道编号，资料到了补全名字），其次是卡片带的，都没有就第一 P。 */
private fun VideoInfo.pageFor(wanted: VideoPage?, cid: Long): VideoPage? =
  pages.firstOrNull { it.cid == (wanted?.cid ?: cid) } ?: wanted ?: pages.firstOrNull()

/** 下一集：先走完本稿件的分 P，再走合集。 */
sealed interface NextEpisode {
  data class Page(val page: VideoPage) : NextEpisode
  data class Episode(val episode: VideoCollectionEpisode) : NextEpisode
}

fun nextEpisode(info: VideoInfo?, page: VideoPage?): NextEpisode? {
  if (info == null) return null
  val index = info.pages.indexOfFirst { it.cid == page?.cid }
  info.pages.getOrNull(index + 1)?.takeIf { index >= 0 }?.let { return NextEpisode.Page(it) }
  val episodes = info.collection?.allEpisodes().orEmpty()
  val current = episodes.indexOfFirst { it.bvid == info.bvid || it.aid > 0 && it.aid == info.aid }
  return if (current < 0) null else episodes.getOrNull(current + 1)?.let(NextEpisode::Episode)
}

fun com.biliss.core.bili.VideoCollection.allEpisodes() = sections.flatMap { it.episodes }.ifEmpty { episodes }

internal fun VideoCollectionEpisode.toCard() = FeedCard(aid = aid, bvid = bvid, cid = cid, title = title, coverUrl = coverUrl,
  uploaderName = uploaderName, uploaderFace = uploaderFace, uploaderMid = uploaderMid, playCount = playCount,
  danmakuCount = danmakuCount, durationSeconds = durationSeconds, pubdate = publishedAt)

internal fun VideoUiState.judged(liked: Boolean, disliked: Boolean): VideoUiState {
  val change = (if (liked) 1 else 0) - (if (engagement.liked) 1 else 0)
  return copy(engagement = engagement.copy(liked = liked, disliked = disliked), info = info?.copy(likeCount = (info.likeCount + change).coerceAtLeast(0)))
}

/** 视频资料与互动状态；播放本身由 PlayerEngine 负责。 */
class VideoViewModel(route: Route.Video) : ViewModel() {
  private val _state = MutableStateFlow(VideoUiState(route.card, route.page))
  val state: StateFlow<VideoUiState> = _state.asStateFlow()
  val favorites = VideoFavorites(viewModelScope, { state.value.info?.aid }) { before, after ->
    _state.update {
      val change = if (before == after) 0 else if (after) 1 else -1
      it.copy(engagement = it.engagement.copy(favorited = after),
        info = it.info?.copy(favoriteCount = (it.info.favoriteCount + change).coerceAtLeast(0)))
    }
  }
  private var onlineJob: Job? = null
  private var loadJob: Job? = null
  private var startPositionMs = route.startPositionMs

  init {
    load()
  }

  fun load() {
    _state.update { it.copy(error = null) }
    loadJob?.cancel()
    loadJob = viewModelScope.launch {
      try {
        val card = _state.value.card
        val info = withContext(Dispatchers.IO) {
          if (card.bvid.isNotBlank()) BiliVideoApi.getVideoInfo(card.bvid) else BiliVideoApi.getVideoInfoByAid(card.aid)
        } ?: error("视频不存在或已失效")
        _state.update { it.copy(info = info, page = info.pageFor(it.page, card.cid)) }
        launch { optional { BiliVideoApi.getRelated(info.bvid) }?.let { list -> _state.update { it.copy(related = list) } } }
        if (AccountCenter.signedIn) {
          favorites.prepare(info.aid)
          launch { optional { BiliVideoApi.getVideoEngagement(info.aid) }?.let { value -> _state.update { it.copy(engagement = value) } } }
          launch { optional { BiliFollowApi.isFollowing(info.uploaderMid) }?.let { value -> _state.update { it.copy(following = value) } } }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // 断网时至少还能看缓存过的分 P。
        val card = _state.value.card
        val saved = Offline.source?.video(card.bvid, card.aid)
        if (saved == null) _state.update { it.copy(error = e.userMessage("视频资料加载失败")) }
        else _state.update { it.copy(info = saved, page = saved.pageFor(it.page, card.cid)) }
      }
    }
  }

  /** 指定的起始位置只用一次；从子页返回后改用已保存的进度。 */
  fun takeStartPosition(): Long = startPositionMs.also { startPositionMs = 0L }

  fun selectPage(page: VideoPage) {
    if (page.cid == _state.value.page?.cid) return
    _state.update { it.copy(page = page, selection = it.selection + 1, online = null) }
  }

  fun selectEpisode(episode: VideoCollectionEpisode) {
    val current = _state.value
    if (episode.bvid == current.info?.bvid) return
    // 旧资料先留着，避免选集列表闪空；新资料到达后整体替换。
    _state.update { VideoUiState(episode.toCard(), selection = it.selection + 1, info = it.info, related = it.related) }
    load()
  }

  fun play(next: NextEpisode) = when (next) {
    is NextEpisode.Page -> selectPage(next.page)
    is NextEpisode.Episode -> selectEpisode(next.episode)
  }

  /** 只在页面处于前台时轮询在线人数。 */
  fun setActive(active: Boolean) {
    onlineJob?.cancel()
    if (!active) return
    onlineJob = viewModelScope.launch {
      while (isActive) {
        val state = _state.value
        val aid = state.info?.aid
        if (aid != null) {
          val text = optional { BiliVideoApi.getOnlineViewerText(aid, state.page?.cid ?: state.info.cid) }
          _state.update { it.copy(online = text) }
          delay(30_000L)
        } else delay(1_000L)
      }
    }
  }

  fun toggleLike(onError: (String) -> Unit) {
    val info = _state.value.info ?: return
    val before = _state.value.engagement
    val liked = !before.liked
    judge(liked = liked, disliked = before.disliked && !liked)
    act({ judge(before.liked, before.disliked); onError(it) }) { BiliVideoApi.setVideoLike(info.aid, liked) }
  }

  fun toggleDislike(onError: (String) -> Unit) {
    val info = _state.value.info ?: return
    val before = _state.value.engagement
    val disliked = !before.disliked
    judge(liked = before.liked && !disliked, disliked = disliked)
    act({ judge(before.liked, before.disliked); onError(it) }) { BiliVideoApi.setVideoDislike(info.aid, disliked) }
  }

  /** 点赞和不喜欢只能有一个；点赞数跟着自己这一票走。 */
  private fun judge(liked: Boolean, disliked: Boolean) = _state.update { it.judged(liked, disliked) }

  private var sendingCoins = false

  fun coin(count: Int, alsoLike: Boolean, onDone: (String) -> Unit) {
    val info = _state.value.info ?: return
    if (sendingCoins || count !in 1..com.biliss.core.bili.remainingVideoCoins(info.copyright, state.value.engagement.coins)) return
    sendingCoins = true
    act({ sendingCoins = false; onDone(it) }, {
      sendingCoins = false
      _state.update {
        if (it.info?.aid != info.aid) return@update it
        val newlyLiked = alsoLike && !it.engagement.liked
        it.copy(engagement = it.engagement.copy(coins = it.engagement.coins + count, liked = it.engagement.liked || alsoLike, disliked = it.engagement.disliked && !alsoLike),
          info = it.info?.copy(coinCount = it.info.coinCount + count, likeCount = it.info.likeCount + if (newlyLiked) 1 else 0))
      }
      onDone("已投 $count 枚硬币")
    }) { BiliVideoApi.coinVideo(info.aid, count, alsoLike) }
  }

  fun toggleFollow(onError: (String) -> Unit) {
    val mid = _state.value.info?.uploaderMid ?: return
    val follow = _state.value.following != true
    _state.update { it.copy(following = follow) }
    act({ message -> _state.update { it.copy(following = !follow) }; onError(message) }) { BiliFollowApi.setFollowing(mid, follow) }
  }


  private fun act(onError: (String) -> Unit, onSuccess: () -> Unit = {}, block: () -> Unit) {
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) { block() }
        onSuccess()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        onError(e.userMessage("操作失败，请重试"))
      }
    }
  }

  private suspend fun <T> optional(block: () -> T): T? =
    try {
      withContext(Dispatchers.IO) { block() }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
}
