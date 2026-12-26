package com.biliss.core.navigation

import com.biliss.core.motion.artistPullRegionAllowed
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.AccountCenter
import com.biliss.core.design.BigTitle
import com.biliss.core.design.CollapseState
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassScene
import com.biliss.core.design.GlassTone
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.glass
import com.biliss.core.design.scrolled
import com.biliss.core.motion.Pace
import com.biliss.core.motion.PlaylistContentActivation
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.playlistPullGesture
import com.biliss.core.motion.rememberPlaylistContentActivation
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

val PageBarHeight = 72.dp
val BackSize = 48.dp

/**
 * 普通二级页的骨架。左上角给返回键留位置，页名写在页面里，往下看时淡掉；[tabs] 排在页名下面，滚起来就停到页名那一行。
 * 正文和压在它上面的按钮在同一块 [GlassScene] 里，跟着页面同一条进度显出、上浮；只有返回键单独滑。
 * [atTop] 返回真时才允许下拉关闭，否则交给列表滚动。要先滚回顶部再返回的页面用 [ReturnToTop]，其余的用 [FollowTitle]。
 */
@Composable
fun PageScaffold(
  title: String,
  modifier: Modifier = Modifier,
  atTop: () -> Boolean = { false },
  actions: (@Composable RowScope.() -> Unit)? = null,
  overlay: @Composable BoxScope.() -> Unit = {},
  /** 代替页名，和返回键同一行，例如聊天对象。 */
  heading: (@Composable RowScope.() -> Unit)? = null,
  /** 页名下面的一排：标签或搜索框。 */
  tabs: (@Composable () -> Unit)? = null,
  /** 起飞前就把正文排好：有主角要飞的，或者内容全在本机的。其余的停稳了才挂。 */
  early: Boolean = false,
  /** 标题和返回都写在页面里、跟着滚，不要悬浮的那一颗。 */
  ownBack: Boolean = false,
  content: @Composable (PaddingValues) -> Unit,
) {
  val stack = requireStack()
  val frame = stack.frameOf(LocalPageFrame.current)
  val motion = frame.motion
  val activation = rememberPlaylistContentActivation(motion)
  val entityPage = frame.menu != null
  val wideThreshold = with(LocalDensity.current) { 840.dp.toPx() }
  val insets = WindowInsets.safeDrawing.asPaddingValues()
  val top = insets.calculateTopPadding()
  val padding = PaddingValues(top = top + PageBarHeight + if (tabs != null) ControlSize.Normal + Gap.M else 0.dp, bottom = insets.calculateBottomPadding() + 24.dp)
  if (!ownBack) frame.PageBack(top)
  CompositionLocalProvider(LocalPageActivation provides activation) {
    GlassScene(
      modifier.fillMaxSize().playlistPullGesture(motion, frame.pull, { stack.close(frame) }, entityPage) { point, size ->
        // 参考 MusicOne ArtistScreen.kt 157–165 行。横屏双栏的右侧列表保留自己的滚动。
        val wide = entityPage && size.width >= wideThreshold
        stack.top === frame && (wide || atTop()) && artistPullRegionAllowed(wide, point.x, size.width)
      }.pageClip().pageBody(),
      under = LocalGlassBackdrop.current,
      over = {
        com.biliss.core.design.FloatingGlass(Modifier.fillMaxWidth()) {
          Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(top = top).height(PageBarHeight).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Spacer(Modifier.size(BackSize))
            if (heading != null) heading() else Spacer(Modifier.weight(1f))
            if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
          }
          if (tabs != null) PageTabs(frame, top, tabs)
        }
        overlay()
      },
    ) {
      if (early) content(padding)
      else if (activation.mounted) Box(Modifier.fillMaxSize().pageReveal(activation.progress)) { content(padding) }
      if (heading == null && title.isNotBlank()) PageTitle(title, frame, top)
    }
  }
}

/** 写在页面里的页名，和首页标题同一套：列表往下看时往上淡掉。参考 MusicOne PrimaryPageHeader.kt 70-74 行。 */
@Composable
private fun PageTitle(title: String, frame: PageFrame<*>, top: Dp) {
  Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).graphicsLayer {
    val left = (1f - frame.scrolled() / TitleGone.toPx()).coerceIn(0f, 1f)
    alpha = left
    translationY = -12.dp.toPx() * (1f - left)
  }.padding(start = TitleStart, top = top, end = 16.dp).height(PageBarHeight), contentAlignment = Alignment.CenterStart) {
    Text(title, Modifier.pagePart(CardPart.TITLE, BigTitle.fontSize), style = BigTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** 页名滚走以后，这一排跟着升到返回键旁边停住。 */
@Composable
private fun PageTabs(frame: PageFrame<*>, top: Dp, tabs: @Composable () -> Unit) {
  Box(Modifier.layout { measurable, constraints ->
    val bar = PageBarHeight.toPx()
    val lifted = (frame.scrolled() / bar).coerceIn(0f, 1f)
    val start = motionLerp(16.dp.toPx(), TitleStart.toPx(), lifted).roundToInt()
    val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - start - 16.dp.roundToPx()).coerceAtLeast(0)))
    val low = top.toPx() + bar
    val high = top.toPx() + (bar - ControlSize.Normal.toPx()) / 2
    layout(constraints.maxWidth, constraints.maxHeight) { child.place(start, motionLerp(low, high, lifted).roundToInt()) }
  }) { tabs() }
}

private val TitleStart = 16.dp + BackSize + 14.dp
private val TitleGone = 48.dp

/** 贴着底边的输入框离屏幕底多远；键盘不算在内，由输入框自己跟着升。 */
@Composable
fun pageBottom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp

/** 只让页名跟着列表走，返回时停在哪就从哪退。 */
@Composable
fun FollowTitle(grid: LazyGridState) {
  LocalPageFrame.current?.scrolled = grid::scrolled
}

@Composable
fun FollowTitle(list: LazyListState) {
  LocalPageFrame.current?.scrolled = list::scrolled
}

/** 返回前要先滚回顶部的列表；平板左右两栏的页面只登记左边的正文。 */
@Composable
fun ReturnToTop(list: LazyListState) = ReturnToTop({ list.canScrollBackward }, list::scrolled) {
  list.rewind(list.firstVisibleItemIndex == 0, list.firstVisibleItemScrollOffset, list.layoutInfo.viewportSize.height) { list.scrollToItem(0) }
}

@Composable
fun ReturnToTop(grid: LazyGridState) = ReturnToTop({ grid.canScrollBackward }, grid::scrolled) {
  grid.rewind(grid.firstVisibleItemIndex == 0, grid.firstVisibleItemScrollOffset, grid.layoutInfo.viewportSize.height) { grid.scrollToItem(0) }
}

/** 列表上面还压着一块会收起的页头时，两样一起回去。 */
@Composable
fun ReturnToTop(grid: LazyGridState, collapse: CollapseState) = ReturnToTop({ grid.canScrollBackward || collapse.offset > 0f }, { 0f }) {
  coroutineScope {
    launch { collapse.expand(Pace.TOUCH) }
    if (grid.canScrollBackward) grid.rewind(grid.firstVisibleItemIndex == 0, grid.firstVisibleItemScrollOffset, grid.layoutInfo.viewportSize.height) { grid.scrollToItem(0) }
  }
}

@Composable
fun ReturnToTop(scroll: ScrollState) = ReturnToTop({ scroll.value > 0 }, { scroll.value.toFloat() }) {
  if (scroll.value > scroll.viewportSize) scroll.scrollTo(scroll.viewportSize)
  scroll.animateScrollTo(0, motionTween(Pace.TOUCH))
}

@Composable
private fun ReturnToTop(away: () -> Boolean, scrolled: () -> Float, run: suspend () -> Unit) {
  val frame = LocalPageFrame.current ?: return
  val go by rememberUpdatedState(run)
  val moved by rememberUpdatedState(away)
  frame.scrolled = scrolled
  DisposableEffect(frame) {
    val own: () -> (suspend () -> Unit)? = { if (moved()) { { go() } } else null }
    frame.rewind = own
    onDispose { if (frame.rewind === own) frame.rewind = null }
  }
}

/** 离得远时先跳到离顶不到一屏的地方，再滑完剩下的，多长的页面都是同样的时间。 */
private suspend fun ScrollableState.rewind(near: Boolean, offset: Int, viewport: Int, top: suspend () -> Unit) {
  val left = if (near && offset <= viewport) offset.toFloat() else {
    top()
    scrollBy(viewport * .9f)
  }
  animateScrollBy(-left, motionTween(Pace.TOUCH))
}

val LocalPageActivation = staticCompositionLocalOf<PlaylistContentActivation?> { null }

/** 返回键在普通页面上的位置。 */
@Composable
fun PageFrame<*>.PageBack(top: Dp) = with(LocalDensity.current) {
  // 参考老 BiliOne HomeHubScreen.kt 798、1101 行。只偏移控件，页面背景仍铺满。
  val left = WindowInsets.safeDrawing.getLeft(this, androidx.compose.ui.platform.LocalLayoutDirection.current)
  SideEffect { back.rect = Rect(Offset(left + 16.dp.toPx(), (top + (PageBarHeight - BackSize) / 2).toPx()), Size(BackSize.toPx(), BackSize.toPx())) }
}

/** 顶上的页名：一块和内容等宽的玻璃，列表从它底下滚过去。页面里的大标题滚走了才沉下来。 */
@Composable
fun RowScope.TitleCapsule(title: String, modifier: Modifier = Modifier, visible: Boolean = true) {
  val shown = animateFloatAsState(if (visible) 1f else 0f, motionTween(), label = "title")
  Box(modifier.weight(1f).graphicsLayer {
    alpha = shown.value
    translationY = -12.dp.toPx() * (1f - shown.value)
  }) {
    if (title.isNotBlank()) Box(Modifier.height(BackSize).glass(CircleShape, GlassTone.BAR).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
      Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
    }
  }
}

@Composable
fun requireStack(): PageStack<Route> = checkNotNull(LocalPageStack.current) { "缺少 LocalPageStack" }

@Suppress("UNCHECKED_CAST")
private fun PageStack<Route>.frameOf(frame: PageFrame<*>?): PageFrame<Route> =
  checkNotNull(frame) { "PageScaffold 只能用在页面栈里" } as PageFrame<Route>

/** 需要登录的动作统一从这里走：未登录时打开登录页并返回 false。 */
fun PageStack<Route>.requireLogin(): Boolean {
  if (AccountCenter.signedIn) return true
  openPlain(Route.Login)
  return false
}

/** 运营位标题常带整对书名号，去掉后和页面里的标题是同一句话。 */
fun plainTitle(title: String): String {
  val text = title.trim()
  return if (text.startsWith("《") && text.endsWith("》") && text.indexOf("》") == text.lastIndex) text.substring(1, text.length - 1) else text
}
