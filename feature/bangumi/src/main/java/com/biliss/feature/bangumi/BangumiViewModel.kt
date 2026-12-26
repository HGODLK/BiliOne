package com.biliss.feature.bangumi

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.userMessage
import com.biliss.core.navigation.Route
import com.biliss.core.player.Offline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BangumiUiState(
  val season: BangumiSeason? = null,
  val episode: BangumiEpisode? = null,
  /** 每次换集加一，播放器据此重新加载。 */
  val selection: Int = 0,
  val error: String? = null,
  val related: List<FeedCard> = emptyList(),
  val online: String? = null,
)

/** 一部作品的资料、当前集和追番状态；播放由 PlayerEngine 负责。 */
class BangumiViewModel(private val route: Route.Bangumi, private val memory: SharedPreferences) : ViewModel() {
  private val _state = MutableStateFlow(BangumiUiState())
  val state = _state.asStateFlow()
  private var onlineJob: Job? = null
  private var relatedJob: Job? = null
  private var startPositionMs = 0L
  private var seasonId = route.seasonId

  init {
    load()
  }

  fun load() {
    _state.update { it.copy(error = null) }
    viewModelScope.launch {
      try {
        val requested = if (seasonId == route.seasonId) route.episodeId else 0L
        val season = withContext(Dispatchers.IO) { BiliBangumiApi.getBangumiSeason(seasonId, requested) }
        val status = if (AccountCenter.signedIn) quiet { BiliBangumiApi.getBangumiUserStatus(season.seasonId) } else null
        val watched = status?.watchProgress
        val episode = season.entry(requested, watched?.episodeId ?: 0L, memory.getLong("${season.seasonId}", 0L))
        // 服务端记的位置只对它记的那一集有效。
        startPositionMs = watched?.takeIf { it.episodeId == episode?.id }?.positionMs ?: 0L
        _state.update { BangumiUiState(season.copy(followed = status?.followed ?: season.followed), selection = it.selection) }
        if (episode == null) _state.update { it.copy(error = "这部作品暂时没有可以播放的内容") } else show(episode)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // 断网时只列出缓存过的集。
        val saved = Offline.source?.season(seasonId, route.episodeId)
        val episode = saved?.entry(route.episodeId, 0L, memory.getLong("${saved.seasonId}", 0L))
        if (saved == null || episode == null) _state.update { it.copy(error = e.userMessage("加载失败")) }
        else {
          _state.update { BangumiUiState(saved, selection = it.selection) }
          show(episode)
        }
      }
    }
  }

  fun openSeason(id: Long) {
    if (id == _state.value.season?.seasonId) return
    seasonId = id
    load()
  }

  fun play(episode: BangumiEpisode) {
    if (episode.id == _state.value.episode?.id) return
    startPositionMs = 0L
    show(episode)
  }

  private fun show(episode: BangumiEpisode) {
    _state.update { it.copy(episode = episode, selection = it.selection + 1, online = null, related = emptyList()) }
    _state.value.season?.let { memory.edit { putLong("${it.seasonId}", episode.id) } }
    relatedJob?.cancel()
    if (episode.bvid.isNotBlank()) relatedJob = viewModelScope.launch {
      quiet { BiliVideoApi.getRelated(episode.bvid) }?.let { list -> _state.update { it.copy(related = list) } }
    }
  }

  fun takeStartPosition(): Long = startPositionMs.also { startPositionMs = 0L }

  fun setActive(active: Boolean) {
    onlineJob?.cancel()
    if (!active) return
    onlineJob = viewModelScope.launch {
      while (isActive) {
        val episode = _state.value.episode
        if (episode != null) {
          val text = quiet { BiliVideoApi.getOnlineViewerText(episode.aid, episode.cid) }
          _state.update { if (it.episode?.id == episode.id) it.copy(online = text) else it }
        }
        delay(if (episode == null) 1_000L else 30_000L)
      }
    }
  }

  fun toggleFollow(tell: (String) -> Unit) {
    val season = _state.value.season ?: return
    val follow = !season.followed
    fun apply(value: Boolean) = _state.update { it.copy(season = it.season?.copy(followed = value)) }
    apply(follow)
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) { BiliBangumiApi.setBangumiFollow(season.seasonId, follow) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        apply(!follow)
        tell(e.userMessage("操作失败"))
      }
    }
  }

  fun review(stars: Int, text: String, tell: (String) -> Unit) {
    val season = _state.value.season ?: return
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) { BiliBangumiApi.postBangumiShortReview(season.mediaId, stars * 2, text) }
        _state.update { it.copy(season = it.season?.copy(userRatingScore = stars * 2)) }
        tell("短评已发布")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        tell(e.userMessage("短评发布失败"))
      }
    }
  }
}
