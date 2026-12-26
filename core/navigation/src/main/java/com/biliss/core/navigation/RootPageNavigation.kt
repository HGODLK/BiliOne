package com.biliss.core.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class RootPagerAnchor(val page: Int, val offsetFraction: Float)

data class PageTitleMotion(val offsetFraction: Float, val alpha: Float)

/** 换页时两页标题一起横移、交替显隐。参考 MusicOne RootPageNavigation.kt 27-33 行，没有改动。 */
fun pageTitleMotion(page: Int, pagerPosition: Float): PageTitleMotion {
  val offset = page - pagerPosition
  return PageTitleMotion(offset, (1f - abs(offset)).coerceIn(0f, 1f))
}

internal fun rootPagerAnchorForPosition(position: Float, lastPage: Int): RootPagerAnchor {
  val clamped = position.coerceIn(0f, lastPage.toFloat())
  val lower = floor(clamped).toInt()
  if (lower >= lastPage) return RootPagerAnchor(lastPage, 0f)
  val fraction = clamped - lower
  return if (fraction <= .5f) RootPagerAnchor(lower, fraction) else RootPagerAnchor(lower + 1, fraction - 1f)
}

/**
 * 根页面唯一的位置：手指在页面上滑、在胶囊上拖、点胶囊，改的都是它，页面、标题、胶囊选中块读同一个数。
 *
 * 参考 MusicOne RootPageNavigation.kt 48-85 行。改动：页数由外面给，我们有三页；没有换页前要收拾的编辑面板。
 */
@Stable
class RootPageNavigation internal constructor(val pagerState: PagerState, private val scope: CoroutineScope, val lastPage: Int) {
  private var animationJob: Job? = null

  val position: Float
    get() = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, lastPage.toFloat())

  fun animateTo(page: Int) {
    animationJob?.cancel()
    animationJob = scope.launch { pagerState.animateScrollToPage(page.coerceIn(0, lastPage), animationSpec = motionTween(Pace.SWITCH)) }
  }

  fun dragTo(position: Float) {
    animationJob?.cancel()
    val anchor = rootPagerAnchorForPosition(position, lastPage)
    pagerState.requestScrollToPage(anchor.page, anchor.offsetFraction)
  }
}

@Composable
fun rememberRootPageNavigation(count: Int): RootPageNavigation {
  val pager = rememberPagerState { count }
  val scope = rememberCoroutineScope()
  return remember(pager, scope) { RootPageNavigation(pager, scope, count - 1) }
}
