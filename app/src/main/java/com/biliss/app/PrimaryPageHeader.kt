package com.biliss.app

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import com.biliss.core.design.TitleTabs
import com.biliss.core.design.FloatingGlass
import com.biliss.feature.home.HomeState
import com.biliss.feature.home.HomeTab
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import com.biliss.core.motion.MotionPhase
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.biliss.core.design.BigTitle
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassIconButton
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.PageEdge
import com.biliss.core.design.StatusCapsule
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.SearchSource
import com.biliss.core.navigation.SettingsSource
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.pageTitleMotion
import com.biliss.core.navigation.requireStack
import kotlin.math.abs

internal val HeaderHeight = 68.dp

/** 标题往下滚这么远就完全淡掉。 */
private val TitleGone = 48.dp
/** 换页面时标题和右上角图标横着错开的距离。 */
private val PageShift = 32.dp

/** 这一页的标题还剩几分：列表滚走 48dp 就没了，[covered] 是本来就被别的东西盖着。 */
@Composable
internal fun rememberTitleShown(shift: () -> Float, covered: () -> Float = { 0f }): () -> Float {
  val far = with(LocalDensity.current) { TitleGone.toPx() }
  val moved by rememberUpdatedState(shift)
  val under by rememberUpdatedState(covered)
  return remember { { (1f - moved() / far).coerceIn(0f, 1f) * (1f - under()) } }
}

/**
 * 三个根页面共用的顶上一行：左边大标题随列表往上淡掉，原位换成回到顶部；
 * 换页面时标题跟着横移交替。右边始终一颗按钮，到“我的”时放大镜原位换成齿轮。
 *
 * 参考 MusicOne PrimaryPageHeader.kt 60-122 行、RootPageNavigation.kt 27-33 行。
 * 改动：三页；它画在根页面自己那一层，打开页面时被长开的底色盖住，不用另外往上收。
 */
@Composable
internal fun PrimaryPageHeader(position: () -> Float, shown: List<() -> Float>, page: RootPage, awake: () -> Boolean, onTop: () -> Unit, onAction: () -> Unit, modifier: Modifier, home: HomeState) {
  val edge = PageEdge
  val stack = requireStack()
  val search = stack.frames.lastOrNull { it.sourceKey == SearchSource }
  // 参考 MusicOne MainSourceSearchMotion.kt 89–113 行。以玻璃左边缘的实际位移推开时间、电量。
  val push = {
    val left = search?.origin?.bounds?.left
    if (left == null) 0f else ((search.searchBounds?.invoke()?.left ?: left) - left).coerceAtMost(0f)
  }
  Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).clipToBounds().height(HeaderHeight).padding(horizontal = edge)) {
    val room = remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    RootPage.entries.forEach { entry ->
      val title = Modifier.align(Alignment.CenterStart).semantics { if (entry != page) hideFromAccessibility() }.graphicsLayer {
        val motion = pageTitleMotion(entry.ordinal, position())
        val left = shown[entry.ordinal]()
        translationX = motion.offsetFraction * PageShift.toPx()
        translationY = -12.dp.toPx() * (1f - left)
        alpha = motion.alpha * left
      }
      if (entry != RootPage.HOME) Text(entry.label, title, style = BigTitle, maxLines = 1)
      else if (position() < 1f && shown[entry.ordinal]() > 0f) {
        val end = with(LocalDensity.current) { room.intValue.toDp() }
        Box(title.padding(end = end)) {
          TitleTabs(HomeTab.entries.map { it.label }, home.position, { scope.launch { home.select(it) } },
            Modifier.height(HeaderHeight), spacing = Gap.M, panes = home.pager)
        }
      }
    }
    // 大字淡完了按钮才出来，停在半路也不会叠在一起。
    val gone by remember(page) { derivedStateOf { awake() && shown[page.ordinal]() <= 0f } }
    val back = animateFloatAsState(if (gone) 1f else 0f, motionTween(Pace.TOUCH), label = "back")
    val here by remember { derivedStateOf { back.value > 0f } }
    FloatingGlass(Modifier.matchParentSize()) {
      if (here) Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = back.value }) { GlassIconButton(Icons.Rounded.VerticalAlignTop, "回到顶部", onTop) }
      Row(Modifier.align(Alignment.CenterEnd).onSizeChanged { room.intValue = it.width }, Arrangement.spacedBy(Gap.M), Alignment.CenterVertically) {
        StatusCapsule(Modifier.graphicsLayer { translationX = push() })
        ActionButton(position, page, onAction)
      }
    }
  }
}

@Composable
private fun ActionButton(position: () -> Float, page: RootPage, onClick: () -> Unit) {
  val stack = requireStack()
  val corner = with(LocalDensity.current) { (ControlSize.Normal / 2).toPx() }
  val last = RootPage.MINE.ordinal
  Box(Modifier.pageSource(SearchSource, corner).drawWithContent {
    // 准备阶段仍画原按钮，搜索层从完全相同的圆形接手，不在入栈时挖空图标。
    val search = stack.frames.lastOrNull { it.sourceKey == SearchSource }
    if (search?.searchBounds == null || search.motion.phase == MotionPhase.PREPARING ||
      search.motion.phase == MotionPhase.HIDDEN) drawContent()
  }.pressable(pressedScale = if (page == RootPage.HOME) 1f else .94f, onClick = onClick).size(ControlSize.Normal).pageSource(SettingsSource, corner).glass(CircleShape, GlassTone.CONTROL)
    .semantics { contentDescription = if (page == RootPage.MINE) "设置" else "搜索" }, contentAlignment = Alignment.Center) {
    // 1 是“我的”。首页和番剧之间换，放大镜不动。
    val at = { (position() - (last - 1)).coerceIn(0f, 1f) }
    @Composable fun Glyph(icon: ImageVector, offset: () -> Float) = Icon(icon, null, Modifier.size(IconSize.Normal + 2.dp).graphicsLayer {
      translationX = offset() * PageShift.toPx()
      alpha = (1f - abs(offset())).coerceIn(0f, 1f)
    }, tint = MaterialTheme.colorScheme.onSurface)
    Box(Modifier.size(ControlSize.Normal).clip(CircleShape), contentAlignment = Alignment.Center) {
      // 搜索菜单自己带着同一颗放大镜，这里先让开。
      Glyph(Icons.Rounded.Search) { -at() }
      Glyph(Icons.Rounded.Settings) { 1f - at() }
    }
  }
}
