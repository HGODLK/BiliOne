package com.biliss.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.Panes
import com.biliss.core.design.PanesState
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.scrolled
import com.biliss.core.navigation.rootPageEdgeSwipe
import com.biliss.core.settings.SettingsStore
import com.biliss.feature.dynamic.DynamicFeed
import com.biliss.feature.live.LiveHome

/** 列表滚过这么多像素，标题和标签早就出了屏幕；再多不算，换标签时才不会从很远处甩进来。 */
private const val HeaderGone = 900f

enum class HomeTab(val label: String) { RECOMMEND("推荐"), DYNAMIC("动态"), POPULAR("热门"), LIVE("直播") }

/** 首页的页码与各列表位置；标题栏在外层常驻，因此由外层持有。 */
@Stable
class HomeState internal constructor(
  val pager: PanesState,
  internal val recommend: LazyGridState,
  internal val dynamic: LazyStaggeredGridState,
  internal val popular: LazyGridState,
  internal val live: LazyGridState,
) {
  val position: () -> Float = pager.position
  val tab: HomeTab
    get() = HomeTab.entries[pager.current]

  /** 顶上的标题和标签看当前列表滚了多少；左右滑动时在两个标签之间连续。滚得再远也只算到标签完全看不见。 */
  fun scrolled(): Float {
    var offset = 0f
    for (index in HomeTab.entries.indices) {
      val weight = pager.weightOf(index)
      if (weight > 0f) offset += scrolled(index) * weight
    }
    return offset
  }

  private fun scrolled(index: Int): Float = minOf(HeaderGone, when (HomeTab.entries[index]) {
    HomeTab.RECOMMEND -> recommend.scrolled()
    HomeTab.DYNAMIC -> dynamic.scrolled()
    HomeTab.POPULAR -> popular.scrolled()
    HomeTab.LIVE -> live.scrolled()
  })

  /** 当前标签已经有内容可看，启动画面据此揭开。 */
  val ready: Boolean
    get() = when (tab) {
      HomeTab.RECOMMEND -> recommend.layoutInfo.totalItemsCount
      HomeTab.DYNAMIC -> dynamic.layoutInfo.totalItemsCount
      HomeTab.POPULAR -> popular.layoutInfo.totalItemsCount
      HomeTab.LIVE -> live.layoutInfo.totalItemsCount
    } > 1

  /** 点未选中的标签切过去；点已选中的回到顶部。 */
  suspend fun select(index: Int) {
    if (index == pager.target) scrollToTop() else pager.slideTo(index)
  }

  suspend fun scrollToTop() {
    // 离得太远时先跳近再滚，避免长时间飞掠大量封面。
    when (tab) {
      HomeTab.RECOMMEND -> recommend.toTop()
      HomeTab.DYNAMIC -> {
        if (dynamic.firstVisibleItemIndex > 12) dynamic.scrollToItem(12)
        dynamic.animateScrollToItem(0)
      }
      HomeTab.POPULAR -> popular.toTop()
      HomeTab.LIVE -> live.toTop()
    }
  }

  private suspend fun LazyGridState.toTop() {
    if (firstVisibleItemIndex > 18) scrollToItem(18)
    animateScrollToItem(0)
  }
}

@Composable
fun rememberHomeState(): HomeState {
  val first = LocalAppSettings.current.homeDefaultTab.coerceIn(0, HomeTab.entries.lastIndex)
  val pager = rememberPanes(first) { HomeTab.entries.size }
  val recommend = rememberLazyGridState()
  val dynamic = rememberLazyStaggeredGridState()
  val popular = rememberLazyGridState()
  val live = rememberLazyGridState()
  return remember { HomeState(pager, recommend, dynamic, popular, live) }
}

@Composable
fun HomeScreen(home: HomeState, padding: PaddingValues) = Box(Modifier.fillMaxSize()) {
  Panes(home.pager, Modifier.fillMaxSize().rootPageEdgeSwipe { home.pager.scroll }) { index ->
    when (HomeTab.entries[index]) {
      HomeTab.RECOMMEND -> {
        val store = SettingsStore.get(LocalContext.current)
        val model = viewModel { FeedViewModel(hidden = { store.state.value.hiddenUploaders }) }
        val state by model.state.collectAsStateWithLifecycle()
        VideoGrid("recommend", state, home.recommend, padding, model::refresh, model::loadMore, dismissed = model.dismissed.toSet(),
          onDismiss = { model.dismissed += it.aid },
          onRestore = { card ->
            model.dismissed -= card.aid
            store.update { it.copy(hiddenUploaders = it.hiddenUploaders - card.uploaderMid) }
          },
          onHideUploader = { card -> store.update { it.copy(hiddenUploaders = it.hiddenUploaders + card.uploaderMid) } },
          hiddenUploaders = LocalAppSettings.current.hiddenUploaders)
      }
      HomeTab.DYNAMIC -> DynamicFeed(home.dynamic, padding, active = home.pager.settled == index)
      HomeTab.POPULAR -> PopularTab(home.popular, padding)
      HomeTab.LIVE -> LiveHome(home.live, padding, active = home.pager.settled == index)
    }
  }
}
