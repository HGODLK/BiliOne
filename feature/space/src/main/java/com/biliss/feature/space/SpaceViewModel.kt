package com.biliss.feature.space

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.bili.BiliFollowApi
import com.biliss.core.bili.BiliSpaceApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.FollowingGroup
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.bili.SpaceProfile
import com.biliss.core.bili.SpaceVideoOrder
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SpaceState(val profile: SpaceProfile? = null, val error: String? = null, val groups: List<FollowingGroup> = emptyList())

/** 投稿的排序和搜索词。 */
data class SpaceVideos(val order: SpaceVideoOrder = SpaceVideoOrder.NEWEST, val word: String = "")

/** 追番和追剧是两个接口，按类型依次翻完。 */
internal data class BangumiCursor(val type: Int, val page: Int)

class SpaceViewModel(val mid: Long) : ViewModel() {
  private val _state = MutableStateFlow(SpaceState())
  val state = _state.asStateFlow()
  val mine: Boolean
    get() = mid == AccountCenter.mid

  /** 投稿按排序和搜索词各留一份，换回来不用重新等。 */
  private val shelf = LoaderShelf<SpaceVideos, FeedCard> { key ->
    PagedLoader(viewModelScope, 1, FeedCard::bvid) { page: Int ->
      BiliSpaceApi.getSpaceVideos(mid, page, key.order, key.word).let { PageSlice(it.cards, (page + 1).takeIf { _ -> it.hasMore }) }
    }
  }
  /** 正在看的是哪一份投稿。 */
  val wanted = MutableStateFlow(SpaceVideos())
  /** 追番追剧的筛选：0 全部、1 追番、2 追剧。 */
  val bangumiFilter = MutableStateFlow(0)

  internal fun videos(key: SpaceVideos) = shelf[key]

  val dynamics = PagedLoader(viewModelScope, "", SpaceDynamicItem::id) { offset: String ->
    BiliSpaceApi.getSpaceDynamics(mid, offset).let { PageSlice(it.items, it.offset.takeIf { next -> it.hasMore && next.isNotBlank() }) }
  }
  val collections = PagedLoader(viewModelScope, 1, SpaceContentCard::id) { _: Int -> PageSlice(BiliSpaceApi.getSpaceCollections(mid), null) }
  private val bangumiLoaders = mutableMapOf<Int, PagedLoader<*, SpaceContentCard>>()

  init {
    load()
  }

  fun bangumi(filter: Int): PagedLoader<*, SpaceContentCard> = bangumiLoaders.getOrPut(filter) {
    PagedLoader(viewModelScope, BangumiCursor(if (filter == 2) 2 else 1, 1), SpaceContentCard::id) { at: BangumiCursor ->
      val result = BiliBangumiApi.getSpaceBangumi(mid, at.type, at.page)
      val next = when {
        result.hasMore -> at.copy(page = at.page + 1)
        filter == 0 && at.type == 1 -> BangumiCursor(2, 1)
        else -> null
      }
      // 追番为空时直接接上追剧，不能给出空的一页让列表误以为到底。
      if (result.cards.isEmpty() && next?.type == 2 && at.type == 1) {
        val drama = BiliBangumiApi.getSpaceBangumi(mid, 2, 1)
        PageSlice(drama.cards, BangumiCursor(2, 2).takeIf { drama.hasMore })
      } else PageSlice(result.cards, next)
    }
  }

  fun load() {
    _state.update { it.copy(error = null) }
    viewModelScope.launch {
      try {
        val profile = io { BiliSpaceApi.getSpaceProfile(mid) }
        _state.update { it.copy(profile = profile) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _state.update { it.copy(error = e.userMessage("资料加载失败")) }
      }
    }
  }

  suspend fun toggleFollow() {
    val profile = _state.value.profile ?: return
    val next = !profile.followed
    fun show(value: Boolean) = _state.update { it.copy(profile = it.profile?.copy(followed = value)) }
    show(next)
    try {
      io { BiliFollowApi.setFollowing(mid, next) }
    } catch (e: Exception) {
      show(!next)
      throw e
    }
  }

  suspend fun groups(): List<FollowingGroup> {
    if (_state.value.groups.isEmpty()) io { BiliFollowApi.getFollowingGroups() }.let { list -> _state.update { it.copy(groups = list) } }
    return _state.value.groups
  }

  suspend fun moveTo(group: FollowingGroup) = io { BiliFollowApi.setFollowingGroup(mid, group.id) }

  suspend fun deleteDynamic(item: SpaceDynamicItem) {
    io { BiliSpaceApi.deleteDynamic(item.id) }
    dynamics.edit { list -> list.filterNot { it.id == item.id } }
  }

  suspend fun pinDynamic(item: SpaceDynamicItem) {
    io { BiliSpaceApi.setDynamicPinned(item.id, !item.pinned) }
    dynamics.refresh()
  }

  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}
