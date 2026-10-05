package dev.openbili.webdemo.video

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import dev.openbili.webdemo.api.VideoPage
import dev.openbili.webdemo.feed.FeedItem
import kotlin.math.roundToInt

/** 在播放页顶层执行形变，目标严格使用评论窗格边界，避免标题入口被窗格裁掉。 */
@Composable
internal fun VideoSelectionOverlay(
  state: VideoSelectionPanelState,
  rootBounds: Rect,
  ready: Boolean,
  reduceMotion: Boolean,
  controlEnabled: Boolean,
  onPageSelected: (VideoPage) -> Unit,
  onEpisodeSelected: (FeedItem, Rect?) -> Unit,
  onClosed: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val focusManager = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  val density = LocalDensity.current
  var contentReady by remember { mutableStateOf(false) }
  val target = state.targetBounds
  val usableTarget = target.width > 1f && target.height > 1f
  LaunchedEffect(state.expanded, ready, usableTarget) {
    if (state.expanded) {
      focusManager.clearFocus(force = true)
      keyboard?.hide()
      if (!ready || !usableTarget) return@LaunchedEffect
      state.mounted = true
      contentReady = false
      state.progress.animateTo(
        1f,
        tween(if (reduceMotion) 100 else 300, easing = FastOutSlowInEasing),
      )
      contentReady = true
    } else {
      contentReady = false
      if (state.mounted) {
        state.progress.animateTo(
          0f,
          tween(if (reduceMotion) 80 else 260, easing = FastOutSlowInEasing),
        )
        state.mounted = false
        onClosed()
      } else {
        state.progress.snapTo(0f)
      }
    }
  }
  fun goBack() {
    if (!controlEnabled || !state.returnToCollection()) state.close()
  }
  BackHandler(enabled = state.visible && ready, onBack = ::goBack)
  val info = state.info ?: return
  if (!state.visible || !ready || !usableTarget) return
  Box(
    modifier
      .offset {
        IntOffset(
          (target.left - rootBounds.left).roundToInt(),
          (target.top - rootBounds.top).roundToInt(),
        )
      }
      .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
      .pointerInput(contentReady) {
        if (contentReady) {
          // 只承接空白处点按，让选集列表保留完整的滚动手势。
          detectTapGestures(onTap = {})
        } else {
          // 形变期间关闭条目交互，避免点击正在收起的旧列表。
          awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
              it.consume()
            }
          }
        }
      }
  ) {
    ReplyThreadTransitionContainer(
      sourceBounds = state.sourceBounds,
      targetBounds = target,
      progress = { state.progress.value },
      contentReady = contentReady,
      clipToPane = false,
      modifier = Modifier.fillMaxSize(),
    ) {
      VideoSelectionPanel(
        info = info,
        currentCid = state.currentCid,
        selectedGroupKey = state.selectedGroupKey,
        openingId = state.openingId,
        loading = state.loading,
        controlEnabled = controlEnabled,
        onGroupSelected = { state.selectedGroupKey = it },
        onDismiss = ::goBack,
        onPageSelected = onPageSelected,
        onEpisodeSelected = { episode ->
          val page = info.pages.firstOrNull { info.bvid == episode.bvid && it.cid == episode.cid }
          if (page != null) {
            state.showEpisodePages(episode.bvid)
            if (page.cid != state.currentCid) onPageSelected(page)
          } else {
            val item = feedItemFromCollectionEpisode(episode)
            state.showEpisodePages(episode.bvid, item.id)
            onEpisodeSelected(item, null)
          }
        },
      )
    }
  }
}
