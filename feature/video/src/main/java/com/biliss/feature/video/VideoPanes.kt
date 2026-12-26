package com.biliss.feature.video

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.biliss.core.design.PanesState
import com.biliss.core.design.rememberPanes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.biliss.core.bili.VideoInfo
import com.biliss.feature.comment.CommentViewModel

enum class VideoTab(val label: String) { INTRO("简介"), COMMENTS("评论"), EPISODES("选集") }

internal fun hasEpisodes(info: VideoInfo?) = info != null && (info.pages.size > 1 || (info.collection?.allEpisodes()?.size ?: 0) > 1)

internal fun videoTabs(info: VideoInfo?): List<VideoTab> =
  if (hasEpisodes(info)) VideoTab.entries else listOf(VideoTab.INTRO, VideoTab.COMMENTS)

/** 播放器下方（竖屏）或右侧（横屏平板）的标签页。横屏时简介固定在左侧，不占标签。 */
@Stable
internal class VideoPanes(
  val pager: PanesState,
  val intro: LazyGridState,
  val comments: LazyListState,
  val episodes: LazyListState,
) {
  var all: List<VideoTab> = emptyList()
  var wide = false
  val tabs: List<VideoTab>
    get() = if (wide) all - VideoTab.INTRO else all

  suspend fun show(tab: VideoTab) {
    val index = tabs.indexOf(tab)
    if (index >= 0) pager.slideTo(index)
  }

  /** 当前可见列表是否停在顶部，决定下拉是返回还是滚动。 */
  fun atTop(model: CommentViewModel?): Boolean {
    if (wide) return intro.isTop()
    return when (tabs.getOrNull(pager.current)) {
      VideoTab.INTRO -> intro.isTop()
      VideoTab.COMMENTS -> model?.floor?.value == null && comments.isTop()
      VideoTab.EPISODES -> episodes.isTop()
      null -> true
    }
  }
}

private fun LazyGridState.isTop() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

private fun LazyListState.isTop() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

@Composable
internal fun rememberVideoPanes(tabs: List<VideoTab>, intro: LazyGridState, comments: LazyListState, episodes: LazyListState): VideoPanes {
  val holder = remember { arrayOfNulls<VideoPanes>(1) }
  val pager = rememberPanes { holder[0]?.tabs?.size?.coerceAtLeast(1) ?: 2 }
  val panes = remember { VideoPanes(pager, intro, comments, episodes).also { holder[0] = it } }
  panes.all = tabs
  return panes
}
