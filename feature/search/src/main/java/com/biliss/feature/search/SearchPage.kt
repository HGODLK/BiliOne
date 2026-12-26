package com.biliss.feature.search

import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.motion.pageReveal
import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SearchUser
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.CardCells
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.PageEdge
import com.biliss.core.design.Panes
import com.biliss.core.design.PanesState
import com.biliss.core.design.scrolled
import com.biliss.core.design.PosterCells
import com.biliss.core.design.RowCells
import com.biliss.core.design.SegmentGrid
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import com.biliss.core.design.TitleTabs
import com.biliss.core.design.UnderTabs
import com.biliss.core.design.anchored
import com.biliss.core.design.formatCount
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPanes
import com.biliss.core.design.rememberSegment
import com.biliss.core.design.sortable
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.restoreMotion
import com.biliss.core.navigation.ArticleRow
import com.biliss.core.navigation.FeedVideoCard
import com.biliss.core.navigation.LocalPageFrame
import com.biliss.core.navigation.PageBack
import com.biliss.core.navigation.PageBarHeight
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PosterCard
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.UserRow
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.route
import com.biliss.feature.live.LiveCard
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 右上角的搜索按钮往左长成一块玻璃菜单，提交以后同一块玻璃再铺满全屏出结果，返回原路缩回。
 * 放大镜、输入框、玻璃从头到尾各只有一个。
 */
@Composable
fun SearchPage(route: Route.Search) {
  val app = LocalContext.current.applicationContext as Application
  val retain = LocalAppSettings.current.retainLastSearchQuery
  val model = viewModel { SearchViewModel(app, route.query, if (retain) RecentSearch.word else "") }
  val state by model.state.collectAsStateWithLifecycle()
  val stack = requireStack()
  @Suppress("UNCHECKED_CAST") val frame = checkNotNull(LocalPageFrame.current) as PageFrame<Route>
  val focus = remember { FocusRequester() }
  val keyboard = LocalFocusManager.current
  val submit = { word: String -> keyboard.clearFocus(); model.submit(word) }
  val motion = frame.motion
  val submitted = state.submitted.isNotEmpty()
  val full = remember { Animatable(if (submitted) 1f else 0f) }
  // 铺满停稳了才把结果放进来，缩回到菜单才拆。
  var ready by remember { mutableStateOf(submitted) }
  var growing by remember { mutableStateOf(false) }
  LaunchedEffect(submitted) {
    if (submitted == (full.value == 1f) && !growing) return@LaunchedEffect
    growing = true
    withFrameNanos { }
    full.animateTo(if (submitted) 1f else 0f, motionTween(if (submitted) Pace.SEARCH_OPEN else Pace.SEARCH_CLOSE))
    withFrameNanos { }
    ready = submitted
    growing = false
  }
  DisposableEffect(frame) {
    frame.covering = { motion.value * full.value }
    onDispose { }
  }
  DisposableEffect(submitted) {
    // 从结果退回菜单，再退才收回按钮。
    frame.interceptBack = if (!submitted) null else { { model.leave(); true } }
    onDispose { frame.interceptBack = null }
  }
  // 键盘等玻璃长好再弹，不和展开抢帧。
  val shown = motion.phase == MotionPhase.SHOWN && !submitted && !growing
  LaunchedEffect(shown) {
    if (!shown) return@LaunchedEffect
    withFrameNanos { }
    focus.requestFocus()
  }
  val insets = WindowInsets.safeDrawing.asPaddingValues()
  val top = insets.calculateTopPadding()
  // 参考 MusicOne PrimaryPageHeader.kt 68–72 行。输入和分类共用同一滚动量，
  // 分页期间按当前两页的权重交接，菜单自身不受结果列表位置影响。
  val pager = androidx.compose.runtime.key(ready) { rememberPanes { SearchCategory.entries.size } }
  val grids = androidx.compose.runtime.key(ready) { SearchCategory.entries.map { rememberLazyGridState() } }
  val travel = with(LocalDensity.current) { (top + PageBarHeight + ControlSize.Normal).toPx() }
  val scroll = {
    var distance = 0f
    for (index in grids.indices) {
      val weight = pager.weightOf(index)
      if (weight > 0f) distance += minOf(travel, grids[index].scrolled()) * weight
    }
    distance.coerceIn(0f, travel)
  }
  // 结果开始滚动时收掉光标和选区手柄，避免手柄独自浮在卡片上。
  LaunchedEffect(grids, submitted, keyboard) {
    if (submitted) snapshotFlow { grids.any { it.isScrollInProgress } }.collect { moving ->
      if (moving) keyboard.clearFocus()
    }
  }
  frame.PageBack(top)
  // 菜单大小时框里自己有返回箭头，铺满全屏才换成全局那一颗。
  SideEffect { frame.back.shown = submitted }
  val asking = state.query.isNotBlank()
  val row = maxOf(48f, 20f * LocalDensity.current.fontScale + 28f)
  val desired = if (asking) 12f + maxOf(1, state.suggestions.size) * row
    else (if (state.history.isEmpty()) 0f else 40f + HistoryRows(state.history.size) * 48f + 12f) + (if (state.hot.isEmpty()) 0f else 48f + state.hot.size * row) + 12f
  Box(Modifier.fillMaxSize().then(if (motion.wantsOpen && !submitted) Modifier.pointerInput(frame) { detectTapGestures { stack.close(frame) } } else Modifier)) {
    SearchGlass({ frame.origin?.bounds }, { motion.value }, { full.value }, submitted || growing, top, desired.coerceAtLeast(148f).dp, state.query, model::type, focus,
      scroll = scroll, onSubmit = { submit(state.query) }, onClose = { stack.close(frame) },
      menu = { SearchWords(state, model, PaddingValues(bottom = 12.dp), submit) },
      results = {
        val word = remember { mutableStateOf("") }
        if (submitted) word.value = state.submitted
        val padding = PaddingValues(top = top + PageBarHeight, bottom = insets.calculateBottomPadding() + 24.dp)
        if (ready && word.value.isNotEmpty()) {
          val arrived = remember { Animatable(0f) }
          LaunchedEffect(Unit) { arrived.animateTo(1f, restoreMotion()) }
          // 改词的时候联想盖在结果上面，提交或清掉就露回来。
          // 联想淡出期间保留最后一份联想，避免清空输入时在结果页短暂画出热搜。
          val askingResults = submitted && state.query.isNotBlank() && state.suggestions.isNotEmpty()
          val lastSuggestions = remember { mutableStateOf(state) }
          if (askingResults) SideEffect { lastSuggestions.value = state }
          val asks by animateFloatAsState(if (askingResults) 1f else 0f, motionTween(Pace.TOUCH), label = "asks")
          Box(Modifier.fillMaxSize().graphicsLayer { alpha = arrived.value * (1f - asks) }) { Results(model, word.value, padding, pager, grids, scroll) }
          if (asks > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = asks }.pointerInput(Unit) { detectTapGestures { } }) {
            SearchWords(if (askingResults) state else lastSuggestions.value, model, PaddingValues(start = PageEdge - 20.dp, end = PageEdge - 20.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()), submit)
          }
        }
      })
  }
}

private fun HistoryRows(count: Int) = if (count > 3) 2 else 1

/** 没打字时是搜过的和大家在搜，打了字换成联想；换的时候上下错开着淡过去。 */
@Composable
private fun SearchWords(state: SearchState, model: SearchViewModel, padding: PaddingValues, submit: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val hotEntrance = rememberEntityDataEntrance(state.hot.isNotEmpty())
  AnimatedContent(state.query.isNotBlank(), transitionSpec = {
    (fadeIn(motionTween(Pace.MENU_GROW)) + slideInVertically(motionTween(Pace.PART)) { it / 5 }) togetherWith
      (fadeOut(motionTween(Pace.STEP_OUT)) + slideOutVertically(motionTween(Pace.MENU_GROW)) { -it / 5 })
  }, label = "searchWords") { asking ->
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
      if (asking) {
        items(state.suggestions, key = { it }) { word ->
          Row(sortable().fillMaxWidth().pressable(pressedScale = .98f) { submit(word) }.heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Text(word, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.pressable { model.type(word) }.size(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.NorthWest, "填入搜索框", Modifier.size(18.dp), tint = colors.onSurfaceVariant) }
          }
        }
        if (state.suggestions.isEmpty()) item(key = "ask") {
          Text("搜索“${state.query.trim()}”", Modifier.fillMaxWidth().pressable(pressedScale = .98f) { submit(state.query) }.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return@LazyColumn
      }
      if (state.history.isNotEmpty()) item(key = "history") {
        Column(Modifier.padding(bottom = 12.dp)) {
          Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("搜过", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text("清空", Modifier.pressable { model.forget(null) }.padding(8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
          }
          LazyHorizontalGrid(GridCells.Fixed(HistoryRows(state.history.size)), Modifier.fillMaxWidth().height((HistoryRows(state.history.size) * 48).dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(state.history, key = { it }) { word ->
              Row(Modifier.height(48.dp).animateItem(motionTween(Pace.STEP_OUT), motionTween(), motionTween(Pace.TOUCH)), verticalAlignment = Alignment.CenterVertically) {
                Text(word, Modifier.widthIn(max = 160.dp).pressable { submit(word) }.padding(start = 8.dp, top = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.pressable { model.forget(word) }.size(34.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "删除“$word”", Modifier.size(14.dp), tint = colors.onSurfaceVariant) }
              }
            }
          }
        }
      }
      if (state.hot.isNotEmpty()) item(key = "hot") {
        Text("大家在搜", Modifier.pageReveal(hotEntrance).padding(start = 20.dp, top = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge)
      }
      itemsIndexed(state.hot, key = { index, _ -> "h$index" }) { index, item ->
        Row(Modifier.fillMaxWidth().pageReveal(hotEntrance).pressable(pressedScale = .98f) { submit(item.keyword) }.heightIn(min = 48.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          Text("${index + 1}", Modifier.width(24.dp), color = if (index < 3) colors.onSurface else colors.onSurfaceVariant.copy(alpha = .6f),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          Text(item.displayName.ifBlank { item.keyword }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

/** 分类左右翻页；换排序是左右换一份，换词只交叉渐变，旧的都留到新的取到为止。 */
@Composable
private fun Results(model: SearchViewModel, word: String, padding: PaddingValues,
  pager: PanesState, grids: List<LazyGridState>, scroll: () -> Float) {
  val scope = rememberCoroutineScope()
  val overlay = LocalOverlay.current
  val state by model.state.collectAsStateWithLifecycle()
  val top = padding.calculateTopPadding()
  UnderTabs({
    // 参考 MusicOne MainSourceSearchMotion.kt 89–113 行。排序占位按实测宽度和分页进度一起收放。
    val sorted = SearchCategory.entries.filter { it.sorts.isNotEmpty() }
    val current = sorted.maxBy { pager.weightOf(it.ordinal) }
    val reveal = { sorted.sumOf { pager.weightOf(it.ordinal).toDouble() }.toFloat().coerceIn(0f, 1f) }
    Row(Modifier.fillMaxWidth().padding(start = PageEdge, end = PageEdge, top = top), Arrangement.Start, Alignment.CenterVertically) {
      TitleTabs(SearchCategory.entries.map { it.label }, pager.position, { scope.launch { pager.slideTo(it) } },
        Modifier.weight(1f).height(ControlSize.Normal).graphicsLayer {
          val distance = scroll()
          translationY = -distance
          alpha = (1f - distance / (top.toPx() + size.height)).coerceIn(0f, 1f)
        }, spacing = Gap.M, panes = pager)
      if (reveal() > 0f) {
        val chosen = state.sorts[current] ?: current.sorts.first()
        // 手机上六个标签已经占满一行，排序收成图标，改过排序时亮起来。
        val compact = LocalConfiguration.current.screenWidthDp < 600
        val changed = chosen != current.sorts.first()
        com.biliss.core.design.FloatingGlass(Modifier.graphicsLayer {
          // 排序与分类一起上移，抵达返回键所在行时独立停靠。
          translationY = -minOf(scroll(), ((PageBarHeight + ControlSize.Normal) / 2).toPx())
        }.clipToBounds().layout { measurable, constraints ->
          val button = measurable.measure(constraints)
          val width = (button.width * reveal()).roundToInt()
          layout(width, button.height) { button.placeRelative(0, 0) }
        }.padding(start = Gap.S)) {
          Box(Modifier.anchored { at ->
            overlay.menu("排序", at, current.sorts.map { MenuOption(it.label, selected = it == chosen) { model.sort(current, it) } })
          }.height(ControlSize.Normal).glass(CircleShape, GlassTone.BAR).padding(horizontal = if (compact) 14.dp else 18.dp), contentAlignment = Alignment.Center) {
            if (compact) Icon(Icons.AutoMirrored.Rounded.Sort, "排序：${chosen.label}", Modifier.size(20.dp), tint = if (changed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(chosen.label, style = MaterialTheme.typography.titleSmall)
          }
        }
      }
    }
    // 底色只在结果下方，排序玻璃从滚过的结果取样，标题行不铺背景。
  }, body = Modifier.background(MaterialTheme.colorScheme.background)) {
    Panes(pager, Modifier.fillMaxSize()) { index ->
      val category = SearchCategory.entries[index]
      val cells = when (category) {
        SearchCategory.VIDEO, SearchCategory.LIVE -> CardCells
        SearchCategory.BANGUMI, SearchCategory.DRAMA -> PosterCells
        SearchCategory.USER, SearchCategory.ARTICLE -> RowCells
      }
      val segment = rememberSegment(SearchKey(word, state.sorts[category] ?: category.sorts.firstOrNull()),
        { from, to -> if (from.word == to.word) category.sorts.indexOf(to.sort) - category.sorts.indexOf(from.sort) else 0 },
        { back -> if (back.word == word) back.sort?.let { model.sort(category, it) } }) { model.loader(category, it) }
      SegmentGrid(segment, PageEdge.let { PaddingValues(it, top + ControlSize.Normal + Gap.M, it, padding.calculateBottomPadding()) }, ::resultId, grids[index], cells,
        empty = "没有找到相关${category.label}", refreshable = false) { Result(it) }
    }
  }
}

@Composable
private fun Result(item: Any) {
  when (item) {
    is FeedCard -> FeedVideoCard(item, "search")
    is SpaceContentCard -> PosterCard(item.title, item.coverUrl, item.subtitle, "search", item.route())
    is LiveSearchRoom -> LiveCard(item, "search")
    is ArticleItem -> ArticleRow(item, "search")
    is SearchUser -> UserRow(item.mid, item.name, item.face, listOf("${formatCount(item.fans)}粉丝", "${item.videoCount}个视频", item.sign).filter { it.isNotBlank() }.joinToString("  ·  "), "search", verification = item.officialVerification)
  }
}
