package com.biliss.feature.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.BiliSearchApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.HotSearchItem
import com.biliss.core.bili.SearchUser
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.SpaceContentKind
import com.biliss.core.bili.live.BiliLiveApi
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SortOption(val label: String, val value: String)

/** 一份结果：搜的词和排序。 */
internal data class SearchKey(val word: String, val sort: SortOption?)

private val VideoSorts = listOf(SortOption("综合排序", "totalrank"), SortOption("最多播放", "click"), SortOption("最新发布", "pubdate"),
  SortOption("最多弹幕", "dm"), SortOption("最多收藏", "stow"))
private val ArticleSorts = listOf(SortOption("综合排序", "totalrank"), SortOption("最新发布", "pubdate"), SortOption("最多点击", "click"),
  SortOption("最多喜欢", "attention"), SortOption("最多评论", "scores"))

enum class SearchCategory(val label: String, val sorts: List<SortOption> = emptyList()) {
  VIDEO("视频", VideoSorts), BANGUMI("番剧"), DRAMA("影视"), USER("用户"), LIVE("直播"), ARTICLE("专栏", ArticleSorts)
}

data class SearchState(
  val query: String = "",
  /** 已提交的关键词；为空时显示历史和热搜。 */
  val submitted: String = "",
  val history: List<String> = emptyList(),
  val hot: List<HotSearchItem> = emptyList(),
  val suggestions: List<String> = emptyList(),
  val sorts: Map<SearchCategory, SortOption> = emptyMap(),
)

/** 本次运行里最后搜的词，只在设置里打开“保留上次的词”时使用。 */
internal object RecentSearch {
  var word = ""
  var hot: List<HotSearchItem> = emptyList()
}

class SearchViewModel(application: Application, initial: String, kept: String = "") : AndroidViewModel(application) {
  private val prefs = application.getSharedPreferences("search_history", 0)
  private val _state = MutableStateFlow(SearchState(initial.ifBlank { kept }, history = readHistory(), hot = RecentSearch.hot))
  val state = _state.asStateFlow()
  /** 每个分类、每个词、每种排序各留一份，切回来不用重新等。 */
  private val loaders = mutableMapOf<SearchCategory, LoaderShelf<SearchKey, Any>>()
  private var suggestJob: Job? = null

  init {
    if (initial.isNotBlank()) submit(initial)
    // 参考 MusicOne PlaylistLoadedContent.kt 10–34 行。菜单打开期间保持热搜快照，更新留给下次打开。
    viewModelScope.launch {
      val hot = quiet { BiliSearchApi.getHotSearch() }?.takeIf { it.isNotEmpty() } ?: return@launch
      RecentSearch.hot = hot
      _state.update { if (it.hot.isEmpty()) it.copy(hot = hot) else it }
    }
  }

  fun type(text: String) {
    _state.update { it.copy(query = text, submitted = if (text.isBlank()) "" else it.submitted, suggestions = if (text.isBlank()) emptyList() else it.suggestions) }
    suggestJob?.cancel()
    if (text.isBlank()) return
    suggestJob = viewModelScope.launch {
      delay(220)
      val list = quiet { BiliSearchApi.getSearchSuggestions(text.trim()) } ?: return@launch
      _state.update { if (it.query == text) it.copy(suggestions = list) else it }
    }
  }

  fun submit(text: String = _state.value.query) {
    val word = text.trim()
    if (word.isEmpty()) return
    suggestJob?.cancel()
    RecentSearch.word = word
    val history = mergeHistory(word, _state.value.history)
    saveHistory(history)
    _state.update { it.copy(query = word, submitted = word, history = history, suggestions = emptyList()) }
  }

  /** 从结果退回菜单，输入框里的词留着。 */
  fun leave() = _state.update { it.copy(submitted = "", suggestions = emptyList()) }

  internal fun loader(category: SearchCategory, key: SearchKey): PagedLoader<*, Any> = loaders.getOrPut(category) {
    LoaderShelf { PagedLoader(viewModelScope, 1, ::resultId) { page -> load(category, it, page) } }
  }[key]

  /** 控制器模式用：按眼前选的排序取 [word] 的结果。 */
  fun loader(category: SearchCategory, word: String): PagedLoader<*, Any> = loader(category, SearchKey(word, sortOf(category)))

  fun sort(category: SearchCategory, option: SortOption) {
    if (sortOf(category) == option) return
    _state.update { it.copy(sorts = it.sorts + (category to option)) }
  }

  fun sortOf(category: SearchCategory): SortOption? = _state.value.sorts[category] ?: category.sorts.firstOrNull()

  fun forget(word: String?) {
    val history = if (word == null) emptyList() else _state.value.history - word
    saveHistory(history)
    _state.update { it.copy(history = history) }
  }

  private fun load(category: SearchCategory, key: SearchKey, page: Int): PageSlice<Int, Any> {
    val word = key.word
    val order = key.sort?.value ?: "totalrank"
    fun next(more: Boolean) = if (more) page + 1 else null
    return when (category) {
      SearchCategory.VIDEO -> BiliSearchApi.searchVideos(word, page, order).cards.let { PageSlice(it, next(it.isNotEmpty())) }
      SearchCategory.BANGUMI -> BiliSearchApi.searchBangumi(word, page, SpaceContentKind.BANGUMI).let { PageSlice(it.cards, next(it.hasMore)) }
      SearchCategory.DRAMA -> BiliSearchApi.searchBangumi(word, page, SpaceContentKind.DRAMA).let { PageSlice(it.cards, next(it.hasMore)) }
      SearchCategory.USER -> BiliSearchApi.searchUsers(word, page).let { PageSlice(it, next(it.isNotEmpty())) }
      SearchCategory.LIVE -> BiliLiveApi.searchRooms(word, page).let { PageSlice(it.rooms, next(it.hasMore)) }
      SearchCategory.ARTICLE -> BiliSearchApi.searchArticles(word, page, order).let { PageSlice(it.items, next(it.hasMore)) }
    }
  }

  private fun readHistory(): List<String> = prefs.getString("items", "").orEmpty().split('\n').filter { it.isNotBlank() }

  private fun saveHistory(items: List<String>) = prefs.edit().putString("items", items.joinToString("\n")).apply()

  private suspend fun <T> quiet(block: () -> T): T? = try {
    withContext(Dispatchers.IO) { block() }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    null
  }
}

internal fun mergeHistory(word: String, history: List<String>): List<String> =
  (listOf(word.replace('\n', ' ')) + history.filterNot { it.equals(word, true) }).take(20)

internal fun resultId(item: Any): Any = when (item) {
  is FeedCard -> "v${item.bvid.ifBlank { item.aid.toString() }}"
  is SpaceContentCard -> "b${item.seasonId}/${item.episodeId}/${item.id}"
  is SearchUser -> "u${item.mid}"
  is LiveSearchRoom -> "l${item.roomId}"
  is ArticleItem -> "a${item.id}"
  else -> item
}
