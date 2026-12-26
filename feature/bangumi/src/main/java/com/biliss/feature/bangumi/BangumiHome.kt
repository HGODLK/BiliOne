package com.biliss.feature.bangumi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BangumiExploreCardStyle
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.BangumiExploreItem
import com.biliss.core.bili.BangumiExploreSection
import com.biliss.core.bili.BangumiExploreSectionKind
import com.biliss.core.bili.BangumiTimetableDay
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.Corner
import com.biliss.core.design.HeroCard
import com.biliss.core.design.KeepPlace
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PageEdge
import com.biliss.core.design.Panes
import com.biliss.core.design.PanesState
import com.biliss.core.design.Pill
import com.biliss.core.design.PosterCells
import com.biliss.core.design.SegmentRow
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.StayAtTop
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.scrolled
import com.biliss.core.design.sortable
import com.biliss.core.motion.appears
import com.biliss.core.navigation.BangumiCard
import com.biliss.core.navigation.OnReturned
import com.biliss.core.navigation.PosterCard
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.WatchingCard
import com.biliss.core.navigation.bangumiPanel
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.rootPageEdgeSwipe
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 番剧页：最上面一层是整屏的本期推荐，推走以后是六个频道，各记各的位置。 */
@Stable
class BangumiChannels internal constructor(val pager: PanesState, internal val grids: List<LazyGridState>, internal val featured: PanesState, internal val count: MutableIntState, val curtain: CoverCurtain) {
  val position: () -> Float = pager.position

  /** 当前频道，索引从它的筛选打开。 */
  val category: BangumiExploreCategory
    get() = BangumiExploreCategory.entries[pager.current]

  /** 顶上的标题看当前列表滚了多少；左右滑动时在两个频道之间连续。 */
  fun scrolled(): Float {
    val at = position().coerceIn(0f, grids.lastIndex.toFloat())
    fun one(index: Int) = grids[index.coerceAtMost(grids.lastIndex)].scrolled().coerceAtMost(HeaderGone)
    val from = one(at.toInt())
    return from + (one(at.toInt() + 1) - from) * (at - at.toInt())
  }

  suspend fun select(index: Int) {
    if (index == pager.target) scrollToTop() else pager.slideTo(index)
  }

  suspend fun scrollToTop() {
    val grid = grids[pager.current]
    if (grid.firstVisibleItemIndex > 18) grid.scrollToItem(18)
    grid.animateScrollToItem(0)
  }

  companion object {
    val labels = BangumiExploreCategory.entries.map { it.label }
  }
}

@Composable
fun rememberBangumiChannels(): BangumiChannels {
  val pager = rememberPanes { BangumiChannels.labels.size }
  val grids = BangumiChannels.labels.map { rememberLazyGridState() }
  val count = rememberSaveable { mutableIntStateOf(1) }
  val featured = rememberPanes { count.intValue }
  val opened = rememberSaveable { mutableStateOf(false) }
  return remember { BangumiChannels(pager, grids, featured, count, CoverCurtain(opened)) }
}

/** [tabs] 是频道按钮离屏幕顶多远；它们属于底下的频道页，封面盖着时在封面后面。 */
@Composable
fun BangumiScreen(channels: BangumiChannels, padding: PaddingValues, tabs: Dp) {
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val model = viewModel(key = "bangumi/${user.mid}") { BangumiHomeViewModel(user.mid, context) }
  val state by model.state.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  val curtain = channels.curtain
  // 看完回来时进度刚上报，稍等一下再取。首次由模型自己取，不重复。
  val home = requireStack().frames.isEmpty()
  var left by remember { mutableStateOf(false) }
  LaunchedEffect(model, home) {
    if (!home) left = true
    else if (left) { delay(800); model.refreshWatching() }
  }
  // 没有下拉刷新：打开番剧页、封面盖回来时各更新一次。
  LaunchedEffect(model) { model.enter(); model.renew(channels.category) }
  LaunchedEffect(curtain.open) { if (!curtain.open) model.renew(channels.category) }
  if (home && curtain.open) BackHandler { curtain.settle(scope, open = false) }
  val away by remember { derivedStateOf { curtain.lifted >= 1f } }
  Box(Modifier.fillMaxSize().onSizeChanged { curtain.height = it.height.coerceAtLeast(1).toFloat() }
    .rootPageEdgeSwipe { if (curtain.lifted < 1f) channels.featured.scroll else channels.pager.scroll }.curtainGesture(curtain, scope) { !channels.grids[channels.pager.current].canScrollBackward }) {
    Panes(channels.pager, Modifier.fillMaxSize()) { index -> ChannelPane(BangumiExploreCategory.entries[index], state, model, channels.grids[index], padding) }
    SegmentRow(BangumiChannels.labels, channels.pager.target, { scope.launch { channels.select(it) } }, Modifier.offset { IntOffset(0, -channels.scrolled().roundToInt()) }.padding(top = tabs), PageEdge)
    if (away) return@Box
    // 封面盖着时下面稍暗，推上去就慢慢亮起来。
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .18f * (1f - curtain.lifted)) })
    val items = state.featured
    channels.count.intValue = items.size.coerceAtLeast(1)
    BangumiCover(items, channels.featured, state, !curtain.moving, { curtain.lifted }, WindowInsets.safeDrawing.asPaddingValues(),
      model::enter,
      Modifier.graphicsLayer { translationY = -curtain.lifted * size.height })
  }
}

@Composable
private fun ChannelPane(category: BangumiExploreCategory, state: BangumiHomeState, model: BangumiHomeViewModel, grid: LazyGridState, padding: PaddingValues) {
  LaunchedEffect(model, category) { model.open(category) }
  val channel = state.channels[category] ?: ChannelState(refreshing = true)
  val page = channel.page
  val layout = remember(page) { page?.let(::layoutOf) }
  val following = remember(state.watching) { state.watching(category) }
  val poster = layout?.feed?.items?.firstOrNull()?.style != BangumiExploreCardStyle.LANDSCAPE
  if (layout == null) {
    if (channel.error != null) MessagePane(channel.error, Modifier.fillMaxSize()) { model.open(category, force = true) } else LoadingPane(Modifier.fillMaxSize())
    return
  }
  StayAtTop(grid, following.isEmpty(), channel.timetable.isEmpty())
  BoxWithConstraints(Modifier.fillMaxSize().appears()) {
    // 头图只占三分之一屏，底下的内容一眼就能看到。
    val wide = maxWidth > maxHeight
    val hero = (maxHeight * if (wide) .38f else .34f).coerceIn(220.dp, 420.dp)
    LazyVerticalGrid(if (poster) PosterCells else CardCells, Modifier.fillMaxSize(), grid, padding, horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardGap)) {
      layout.hero?.let { item(key = "hero", span = { GridItemSpan(maxLineSpan) }) { ChannelHero(it, category, wide, hero) } }
      watching(following, state, model, category.name)
      if (channel.timetable.isNotEmpty()) shelf("timetable") { Timetable(channel.timetable, category) }
      layout.shelves.forEach { section -> shelf(section.stableId) { SectionShelf(section, category) } }
      if (category == BangumiExploreCategory.MOVIE) MovieGenres.forEach { (name, style) ->
        shelf("genre-$style") {
          LaunchedEffect(style) { model.genre(category, style) }
          GenreShelf(name, channel.genres[style], category)
        }
      }
      layout.feed?.let { feed ->
        shelf("feed") { ShelfTitle(feed.title) }
        items(feed.items, key = { it.stableId }) { WorkCard(it, category, "feed") }
      }
    }
  }
}

private fun LazyGridScope.shelf(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) {
  Column(Modifier.padding(top = ShelfGap - CardGap)) { content() }
}

private fun LazyGridScope.watching(cards: List<SpaceContentCard>, state: BangumiHomeState, model: BangumiHomeViewModel, place: String) {
  if (cards.isEmpty()) return
  item(key = "watching", span = { GridItemSpan(maxLineSpan) }) {
    OnReturned("bangumi-watching-$place", model::watched)
    val row = rememberLazyListState()
    KeepPlace(row, cards.map { it.id })
    Shelf("正在追", row) {
      items(cards, key = { it.id }) { WatchingCard(it, it.title, state.latest[it.seasonId] ?: it.subtitle, "bangumi-watching-$place", sortable().width(212.dp)) }
    }
  }
}

@Composable
private fun ShelfTitle(title: String) = Text(title, style = MaterialTheme.typography.titleLarge)

@Composable
internal fun Shelf(title: String, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
  ShelfTitle(title)
  ShelfRow(state = state, content = content)
}

@Composable
private fun ChannelHero(item: BangumiExploreItem, category: BangumiExploreCategory, wide: Boolean, height: Dp) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey("bangumi-hero-$category", item.stableId)
  val route = item.route().copy(coverUrl = item.heroCoverUrl)
  val note = item.tags.joinToString("  ·  ")
  HeroCard(item.heroCoverUrl, route.title, (if (item.highlight(category) == item.score()) item.score() else item.update).ifBlank { item.score() }, note, item.subtitle, wide, { stack.open(route, key) }, Modifier.fillMaxWidth().height(height),
    cardAnchors(key, Corner.Panel), { overlay.bangumiPanel(route, note, stack) })
}

/** 新番时间表：上面选哪一天，下面是那天更新的，第几话最醒目。 */
@Composable
private fun Timetable(days: List<BangumiTimetableDay>, category: BangumiExploreCategory) {
  var chosen by rememberSaveable { mutableIntStateOf(days.indexOfFirst { it.today }.coerceAtLeast(0)) }
  val day = days[chosen.coerceIn(days.indices)]
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ShelfTitle("新番时间表")
    ShelfRow(gap = 4.dp) { itemsIndexed(days, key = { _, it -> it.date }) { index, it -> Pill(it.name(), index == chosen) { chosen = index } } }
    if (day.episodes.isEmpty()) Text("这天没有更新", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    else ShelfRow(state = rememberSaveable(chosen, saver = LazyListState.Saver) { LazyListState() }) {
      items(day.episodes, key = { "${it.seasonId}/${it.episodeId}" }) { episode ->
        // 还没放出来的集不能直接指过去，先进这部作品。
        BangumiCard(episode.title, episode.coverUrl, episode.delayReason.ifBlank { if (episode.published) "${episode.time} 已更新" else "${episode.time} 更新" }, "bangumi-timetable-$category",
          Route.Bangumi(episode.seasonId, if (episode.published) episode.episodeId else 0L, episode.title, episode.coverUrl), Modifier.width(212.dp), highlight = episode.index)
      }
    }
  }
}

@Composable
private fun SectionShelf(section: BangumiExploreSection, category: BangumiExploreCategory) = Shelf(section.title) {
  val ranked = section.kind == BangumiExploreSectionKind.RANKING
  itemsIndexed(section.items, key = { _, item -> item.stableId }) { index, item -> WorkCard(item, category, section.stableId, if (ranked) index + 1 else null, itemWidth(item.style)) }
}

@Composable
private fun GenreShelf(name: String, works: List<IndexEntry>?, category: BangumiExploreCategory) {
  if (works != null && works.isEmpty()) return
  Shelf(name) {
    if (works == null) item { LoadingPane(Modifier.fillParentMaxWidth().height(244.dp)) }
    else items(works, key = { it.id }) { PosterCard(it.title, it.cover, it.note, "bangumi-genre-$category-$name", it.route, Modifier.width(152.dp), highlight = it.corner) }
  }
}

private fun itemWidth(style: BangumiExploreCardStyle) = Modifier.width(if (style == BangumiExploreCardStyle.POSTER) 152.dp else 224.dp)

@Composable
private fun WorkCard(item: BangumiExploreItem, category: BangumiExploreCategory, section: String, rank: Int? = null, modifier: Modifier = Modifier) {
  val highlight = item.highlight(category)
  val corner = if (highlight == item.score()) "" else item.score()
  val note = item.subtitle.ifBlank { item.tags.joinToString(" ") }
  if (item.style == BangumiExploreCardStyle.POSTER) PosterCard(item.title, item.coverUrl, note, "bangumi-$category-$section", item.route(), modifier, corner, highlight = highlight, rank = rank)
  else BangumiCard(item.title, item.coverUrl, note, "bangumi-$category-$section", item.route(), modifier, corner, highlight)
}

private val ShelfGap = 26.dp

/** 滚过这么多像素，标签早就出了屏幕，再多不算。 */
private const val HeaderGone = 900f
