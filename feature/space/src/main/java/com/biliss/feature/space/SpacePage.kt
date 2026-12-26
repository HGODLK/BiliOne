package com.biliss.feature.space

import com.biliss.core.motion.Pace
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.BiliSpaceApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.bili.SpaceVideoOrder
import com.biliss.core.design.CardCells
import com.biliss.core.design.ControlSize
import com.biliss.core.design.CoverCard
import com.biliss.core.design.CoverCardCorner
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassScene
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.OverlayState
import com.biliss.core.design.PageSearch
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedGrid
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.Panes
import com.biliss.core.design.PanesState
import com.biliss.core.design.PosterCells
import com.biliss.core.design.RoundAction
import com.biliss.core.design.RowCells
import com.biliss.core.design.SegmentGrid
import com.biliss.core.design.Sinking
import com.biliss.core.design.StatusCapsule
import com.biliss.core.design.anchored
import com.biliss.core.design.collapseUnder
import com.biliss.core.design.glass
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.rememberCollapse
import com.biliss.core.design.rememberPageSearch
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.top
import com.biliss.core.design.userMessage
import com.biliss.core.motion.LocalPageMotion
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.awaitSettled
import com.biliss.core.motion.collectSettled
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.CoverPage
import com.biliss.core.navigation.FeedVideoCard
import com.biliss.core.navigation.FeedVideoRow
import com.biliss.core.navigation.FlyingPlaylistArtwork
import com.biliss.core.navigation.LocalPageActivation
import com.biliss.core.navigation.PageBarHeight
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.PosterCard
import com.biliss.core.navigation.ReturnToTop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.feedKey
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSharedArtwork
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.route
import com.biliss.feature.dynamic.DynamicCard
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 个人空间：头图铺满上沿，头像压在它下边；宽屏左边一块玻璃菜单，窄屏是头图下的一条标签。 */
@Composable
fun SpacePage(route: Route.Space) {
  val model = viewModel { SpaceViewModel(route.mid) }
  val state by model.state.collectSettled()
  val face = state.profile?.face?.ifBlank { null } ?: route.face
  val colors = rememberCardColors(face)
  val flight = rememberSharedArtwork()
  val motion = LocalPageMotion.current
  var landed by remember { mutableStateOf(motion?.phase == MotionPhase.SHOWN) }
  LaunchedEffect(motion) { motion?.awaitSettled(); landed = true }
  val pager = rememberPanes { SpaceTab.entries.size }
  val grids = SpaceTab.entries.map { rememberLazyGridState() }
  val collapse = rememberCollapse()
  val scope = rememberCoroutineScope()
  val wanted by model.wanted.collectAsStateWithLifecycle()
  val search = rememberPageSearch(wanted.word) { word ->
    model.wanted.update { it.copy(word = word) }
    if (word.isNotEmpty() && pager.current != 0) scope.launch { pager.slideTo(0, Pace.ARTIST_TAB) }
  }
  // 照 MusicOne：资料和头图到齐以后，头像以外的整块一起淡入一次；位置从一开始就留好。
  var pictured by remember { mutableStateOf(false) }
  val banner = state.profile?.banner.orEmpty()
  LaunchedEffect(state.profile != null) { if (state.profile != null) { delay(BannerWait); pictured = true } }
  val arrived = rememberEntityDataEntrance(state.error != null || state.profile != null && (pictured || banner.isBlank()))
  val position = pager.position
  val select: (Int) -> Unit = { scope.launch { pager.slideTo(it, Pace.ARTIST_TAB) } }
  ReturnToTop(grids[pager.current], collapse)
  PageScaffold("", atTop = { collapse.offset <= 0f && !grids[pager.current].canScrollBackward }, early = true,
    overlay = {
      // 飞来时是卡片上那张小图；停稳以后换成清楚的，下拉、返回带走的就是眼前这张。
      FlyingPlaylistArtwork(flight, face, if (landed) 420 else 160, if (landed) 420 else 160)
      PageSearch(search, "搜投稿") { Filters(model, pager.current) }
    }) { padding ->
    BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(collapse.connection)) {
      val frame = spaceFrame(maxWidth >= 840.dp, padding.calculateTopPadding() - PageBarHeight)
      val density = LocalDensity.current
      var info by rememberSaveable { mutableIntStateOf(0) }
      // 收起以后仍占着的高度：玻璃条，窄屏再加一条标签。
      val pinned = frame.top + PageBarHeight + if (frame.wide) 0.dp else ControlSize.Normal + Gap.S
      val tabs = if (frame.wide) 0.dp else ControlSize.Normal + Gap.S
      val header = info + with(density) { tabs.toPx() }
      // 头图、资料、列表在下面，菜单、标签和收起后的玻璃条压在上面，都跟着这一页走。
      GlassScene(Modifier.fillMaxSize(), under = LocalGlassBackdrop.current, over = {
        if (frame.wide) com.biliss.core.design.FloatingGlass(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)), side = true) {
          SpaceMenu(position, select, frame, padding.calculateBottomPadding() - 18.dp, Modifier)
        }
        // 标签的位置要等资料排好才定得下来，和资料一起露面，不会先摆一处再跳一下。
        else com.biliss.core.design.FloatingGlass(Modifier.offset { IntOffset(0, maxOf(info - collapse.offset, (frame.top + PageBarHeight).toPx()).roundToInt()) }.padding(horizontal = 14.dp).pageReveal(arrived)) { SpaceTabBar(position, select) }
        com.biliss.core.design.FloatingGlass(Modifier.fillMaxWidth()) {
          SpaceIdentity(route, state, face, colors, frame, collapse, flight, landed, arrived)
        }
        com.biliss.core.design.FloatingGlass(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(top = frame.barTop, end = 16.dp)) { StatusCapsule() }
      }) {
        SpaceBanner(banner, colors, frame, collapse, arrived) { pictured = true }
        SpacePanes(model, pager, grids, PaddingValues(frame.start, pinned, frame.end, padding.calculateBottomPadding() + ControlSize.Normal), frame.wide, arrived,
          Modifier.collapseUnder(collapse, header, with(density) { pinned.toPx() }))
        SpaceProfileInfo(route, state, model, frame, collapse, arrived, Modifier.onSizeChanged { info = it.height })
      }
    }
  }
}

/** 头图最多等这么久，再久就先让资料出来。 */
private const val BannerWait = 900L

/** 搜索按钮上面的排序和筛选，只在用得上的标签里出现。 */
@Composable
private fun Filters(model: SpaceViewModel, tab: Int) {
  val overlay = LocalOverlay.current
  val wanted by model.wanted.collectAsStateWithLifecycle()
  val order = wanted.order
  val filter by model.bangumiFilter.collectAsStateWithLifecycle()
  val current = SpaceTab.entries[tab]
  // 滑出去的路上还是原来那几个字。
  val last = remember { arrayOf(SpaceTab.VIDEOS) }
  val useful = current == SpaceTab.VIDEOS || current == SpaceTab.BANGUMI
  if (useful) last[0] = current
  val bangumi = last[0] == SpaceTab.BANGUMI
  Sinking(useful) {
    Row(Modifier.anchored { at ->
      if (bangumi) overlay.menu("显示", at, BangumiFilters.mapIndexed { index, label -> MenuOption(label, selected = index == filter) { model.bangumiFilter.value = index } })
      else overlay.menu("排序", at, SpaceVideoOrder.entries.map { MenuOption(it.label, selected = it == order) { model.wanted.update { now -> now.copy(order = it) } } })
    }.height(ControlSize.Normal).glass(CircleShape, GlassTone.BAR).padding(horizontal = 18.dp), Arrangement.spacedBy(Gap.S), Alignment.CenterVertically) {
      Icon(if (bangumi) Icons.Rounded.FilterList else Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(IconSize.Small))
      Text(if (bangumi) BangumiFilters[filter] else order.label, style = MaterialTheme.typography.titleSmall)
    }
  }
}

private val BangumiFilters = listOf("全部", "追番", "追剧")

@Composable
private fun SpacePanes(model: SpaceViewModel, pager: PanesState, grids: List<LazyGridState>, padding: PaddingValues, wide: Boolean, arrived: () -> Float, modifier: Modifier) {
  val activation = LocalPageActivation.current ?: return
  if (!activation.mounted) return
  val filter by model.bangumiFilter.collectAsStateWithLifecycle()
  val wanted by model.wanted.collectAsStateWithLifecycle()
  // 参考 MusicOne ArtistScreen.kt 65、172–182 行。相邻页提前排版，首批数据的入场由 PagedGrid 统一控制。
  Panes(pager, modifier.fillMaxSize().pageReveal { minOf(arrived(), activation.progress()) }, beyondViewportPageCount = 1) { index ->
    val grid = grids[index]
    val cards = if (wide) GridCells.Fixed(3) else CardCells
    when (SpaceTab.entries[index]) {
      SpaceTab.VIDEOS -> SegmentGrid(rememberSegment(wanted, { from, to -> to.order.ordinal - from.order.ordinal }, { model.wanted.value = it }, model::videos), padding, FeedCard::bvid, grid, cards, "没有找到投稿", refreshable = false) { FeedVideoCard(it, "space") }
      SpaceTab.DYNAMICS -> PagedGrid(model.dynamics, padding, SpaceDynamicItem::id, grid = grid, cells = RowCells, empty = "还没有动态", refreshable = false) { Dynamic(it, model) }
      SpaceTab.COLLECTIONS -> PagedGrid(model.collections, padding, SpaceContentCard::id, grid = grid, cells = cards, empty = "没有公开的合集", refreshable = false) { CollectionCard(model.mid, it) }
      SpaceTab.BANGUMI -> SegmentGrid(rememberSegment(filter, { from, to -> to - from }, { model.bangumiFilter.value = it }, model::bangumi), padding, SpaceContentCard::id, grid, PosterCells, "没有公开的追番追剧", refreshable = false) {
        PosterCard(it.title, it.coverUrl, it.subtitle, "space", it.route())
      }
    }
  }
}

@Composable
private fun Dynamic(item: SpaceDynamicItem, model: SpaceViewModel) {
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  DynamicCard(item, "space", onMore = if (!model.mine) null else { at ->
    overlay.menu(null, at, listOf(
      MenuOption(if (item.pinned) "取消置顶" else "置顶") { scope.attempt(overlay) { model.pinDynamic(item) } },
      MenuOption("删除", destructive = true) {
        overlay.confirm("删除这条动态？", "删除后无法恢复。", "删除", destructive = true) { model.viewModelScope.attempt(overlay) { model.deleteDynamic(item) } }
      }))
  })
}

@Composable
private fun CollectionCard(mid: Long, item: SpaceContentCard) {
  val stack = requireStack()
  val key = rememberSourceKey("collection", item.id)
  CoverCard(item.coverUrl, item.title, if (item.collectionTotal > 0) "${item.collectionTotal} 个视频" else item.subtitle, { stack.open(Route.Collection(mid, item), key) }, anchors = cardAnchors(key, CoverCardCorner))
}

/** 合集或系列的视频列表。 */
@Composable
fun CollectionPage(route: Route.Collection) {
  val model = viewModel { CollectionViewModel(route) }
  val stack = requireStack()
  val state by model.videos.state.collectAsStateWithLifecycle()
  val first = state.items.firstOrNull()
  val firstKey = first?.let { feedKey("collection", it) }
  val card = route.card
  val owner = rememberSourceKey("collection-owner", route.mid.toString())
  CoverPage(card.title, if (card.collectionTotal > 0) "合集  ·  ${card.collectionTotal} 个视频" else card.subtitle, card.coverUrl, model.videos, FeedCard::bvid, "合集里没有视频", actions = {
    RoundAction(Icons.Rounded.Person, "UP 主", { stack.open(Route.Space(route.mid), owner) }, Modifier.pageSource(owner, with(LocalDensity.current) { (ControlSize.Normal / 2).toPx() }))
    InkButton("播放", { if (first != null) stack.open(Route.Video(first), firstKey) }, Modifier.weight(1f), Icons.Rounded.PlayArrow, enabled = first != null)
    RoundAction(Icons.Rounded.Refresh, "刷新", { model.videos.refresh() })
  }) { FeedVideoRow(it, "collection") }
}

class CollectionViewModel(route: Route.Collection) : ViewModel() {
  val videos = PagedLoader(viewModelScope, 1, FeedCard::bvid) { page: Int ->
    BiliSpaceApi.getSpaceCollectionVideos(route.mid, route.card, page).let { PageSlice(it.cards, (page + 1).takeIf { _ -> it.hasMore }) }
  }
}

/** 执行一次写操作，失败时给出提示。 */
internal fun CoroutineScope.attempt(overlay: OverlayState, block: suspend () -> Unit) = launch {
  try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    overlay.toast(e.userMessage("操作失败"))
  }
}
