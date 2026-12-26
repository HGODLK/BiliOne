package com.biliss.app

import com.biliss.core.design.LocalOverlay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.design.GlassScene
import com.biliss.core.design.LocalHostBackdrop
import com.biliss.core.design.PageEdge
import com.biliss.core.design.RootBackdrop
import com.biliss.core.design.SegmentHeight
import com.biliss.core.design.FloatingGlassLayers
import com.biliss.core.design.LocalFloatingLayers
import com.biliss.core.design.LocalCardProgress
import com.biliss.core.design.aboveCards
import com.biliss.core.design.glassBackdrop
import com.biliss.core.design.rememberGlassBackdrop
import com.biliss.core.design.scrolled
import com.biliss.core.motion.holdPortrait
import com.biliss.core.navigation.LocalRootPageEdgeHandoff
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.RootPageEdgeHandoff
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.SearchSource
import com.biliss.core.navigation.SettingsSource
import com.biliss.core.navigation.UnifiedBackButton
import com.biliss.core.navigation.rememberRootPageNavigation
import com.biliss.core.navigation.rootPageSwipe
import com.biliss.feature.bangumi.BangumiScreen
import com.biliss.feature.bangumi.rememberBangumiChannels
import com.biliss.feature.home.HomeScreen
import com.biliss.feature.home.rememberHomeState
import com.biliss.feature.library.MineScreen
import kotlinx.coroutines.launch


/**
 * 根页面外壳，由下往上：根页面连同顶上一行、页面栈、底部胶囊、返回键。
 * 只有最后两样在所有页面之上：胶囊取根页面的景，返回键取底下整个屏幕的景。其余的玻璃都跟着自己那一页。
 */
@Composable
fun RootShell(stack: PageStack<Route>, pages: @Composable (root: GlassBackdrop) -> Unit) {
  val navigation = rememberRootPageNavigation(RootPage.entries.size)
  val page = RootPage.entries[navigation.pagerState.currentPage]
  val scope = rememberCoroutineScope()
  val home = rememberHomeState()
  val mine = rememberLazyGridState()
  val bangumi = rememberBangumiChannels()
  val root = rememberGlassBackdrop()
  val screen = rememberGlassBackdrop()
  val floating = remember { FloatingGlassLayers() }
  val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
  val top = insets.calculateTopPadding()
  val bottom = insets.calculateBottomPadding()
  val edge = PageEdge
  // 标题下面还有一排按钮的两页，内容从按钮下面开始。
  val tabbed = PaddingValues(edge, top + HeaderHeight + SegmentHeight + Gap.L, edge, bottom + 104.dp)
  val sink = rememberBarSink()
  LaunchedEffect(page, home.pager.target, bangumi.pager.target) { sink.rise() }
  val shown = listOf(rememberTitleShown(home::scrolled), rememberTitleShown(bangumi::scrolled) { 1f - bangumi.curtain.lifted }, rememberTitleShown(mine::scrolled))
  val toTop: () -> Unit = { scope.launch { when (page) { RootPage.HOME -> home.scrollToTop(); RootPage.BANGUMI -> bangumi.scrollToTop(); RootPage.MINE -> mine.toTop() } } }
  val swipes = { stack.frames.isEmpty() }
  val handoff = remember(navigation) { RootPageEdgeHandoff(navigation, swipes) }
  Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalFloatingLayers provides floating, LocalHostBackdrop provides screen, LocalRootPageEdgeHandoff provides handoff) {
      Box(Modifier.fillMaxSize().aboveCards(floating).glassBackdrop(screen)) {
        GlassScene(Modifier.holdPortrait().fillMaxSize().drawWithContent { if (!stack.hidden(null)) drawContent() }.nestedScroll(sink.scroll)
          .glassBackdrop(stack.rootScene, enabled = LocalOverlay.current.samples(stack.rootScene)), backdrop = root, over = {
          val card = stack.cardAbove(null)
          CompositionLocalProvider(LocalCardProgress provides card?.let { { it.coverage } }) {
            PrimaryPageHeader({ navigation.position }, shown, page, { page != RootPage.BANGUMI || bangumi.curtain.lifted >= 1f }, toTop, {
              when (page) {
                RootPage.HOME -> stack.open(Route.Search(), SearchSource)
                RootPage.BANGUMI -> stack.open(Route.BangumiSearch(bangumi.category), SettingsSource)
                RootPage.MINE -> stack.open(Route.Settings, SettingsSource)
              }
            }, Modifier.padding(top = top), home)
          }
        }) {
          RootBackdrop(Modifier.fillMaxSize())
          HorizontalPager(navigation.pagerState, Modifier.fillMaxSize().rootPageSwipe(navigation, swipes), beyondViewportPageCount = 1, userScrollEnabled = false) { index ->
            when (RootPage.entries[index]) {
              RootPage.HOME -> HomeScreen(home, PaddingValues(edge, top + HeaderHeight + Gap.S, edge, bottom + 104.dp))
              RootPage.MINE -> MineScreen(mine, PaddingValues(edge, top + HeaderHeight + Gap.S, edge, bottom + 104.dp))
              RootPage.BANGUMI -> BangumiScreen(bangumi, tabbed, top + HeaderHeight)
            }
          }
        }
        pages(root)
      }
      BottomNavigationCapsule(navigation, screen, sink.sunk, stack::coverage, toTop, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 10.dp))
      UnifiedBackButton(stack, screen)
    }
    StartupMask(home.ready)
  }
}

private suspend fun LazyGridState.toTop() {
  if (firstVisibleItemIndex > 1) scrollToItem(1)
  animateScrollToItem(0)
}
