package dev.openbili.webdemo.video

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import dev.openbili.webdemo.api.VideoInfo

/** 选集面板独立持有展开状态；只有面板发起的原位切集可以跨视频保留它。 */
@Stable
internal class VideoSelectionPanelState(private var itemId: String) {
  var expanded by mutableStateOf(false)
    private set

  var mounted by mutableStateOf(false)
  val visible: Boolean
    get() = expanded || mounted

  val progress = Animatable(0f)
  var sourceBounds by mutableStateOf(Rect.Zero)
  var targetBounds by mutableStateOf(Rect.Zero)
  var info by mutableStateOf<VideoInfo?>(null)
    private set

  var currentCid by mutableStateOf(0L)
    private set

  var loading by mutableStateOf(false)
    private set

  var selectedGroupKey by mutableStateOf<String?>(null)
  var openingId by mutableStateOf(0)
    private set

  var pageNavigationId by mutableStateOf(0)
    private set

  private var pendingItemId: String? = null
  private var pendingPagesBvid: String? = null

  fun update(itemId: String, info: VideoInfo?, cid: Long) {
    loading = info == null
    if (this.itemId != itemId) {
      if (pendingItemId != itemId) {
        expanded = false
        mounted = false
        this.info = null
        pendingPagesBvid = null
      }
      this.itemId = itemId
      pendingItemId = null
    }
    if (info != null) {
      val changedVideo = this.info?.bvid != info.bvid
      val changedPage = currentCid != cid
      this.info = info
      currentCid = cid
      val groups = videoSelectionGroups(info.bvid, info.pages, info.collection)
      val collectionGroupActive =
        groups.firstOrNull { it.key == selectedGroupKey }?.episodes?.isNotEmpty() == true
      if (pendingPagesBvid == info.bvid && info.pages.isNotEmpty()) {
        selectedGroupKey = "pages:${info.bvid}"
        pendingPagesBvid = null
        pageNavigationId++
      } else if (
        changedVideo ||
          groups.none { it.key == selectedGroupKey } ||
          (changedPage && collectionGroupActive)
      ) {
        selectedGroupKey = currentVideoSelectionGroup(groups, info.bvid, cid)
      }
    }
  }

  fun open() {
    val current = info ?: return
    selectedGroupKey =
      currentVideoSelectionGroup(
        videoSelectionGroups(current.bvid, current.pages, current.collection),
        current.bvid,
        currentCid,
      )
    openingId += 1
    expanded = true
  }

  fun close() {
    expanded = false
    pendingItemId = null
    pendingPagesBvid = null
  }

  fun toggle() {
    if (expanded) close() else open()
  }

  fun returnToCollection(): Boolean {
    val current = info ?: return false
    if (current.collection == null || selectedGroupKey != "pages:${current.bvid}") return false
    val groups = videoSelectionGroups(current.bvid, current.pages, current.collection)
    val currentKey = currentVideoSelectionGroup(groups, current.bvid, currentCid)
    val collectionGroup =
      groups.firstOrNull { it.key == currentKey && it.episodes.isNotEmpty() }
        ?: groups.firstOrNull { it.episodes.isNotEmpty() }
        ?: return false
    pendingPagesBvid = null
    selectedGroupKey = collectionGroup.key
    return true
  }

  fun showEpisodePages(bvid: String, nextItemId: String? = null) {
    pendingItemId = nextItemId
    pendingPagesBvid = bvid
    if (info?.bvid == bvid && info?.pages?.isNotEmpty() == true) {
      selectedGroupKey = "pages:$bvid"
      pendingPagesBvid = null
      pageNavigationId++
    }
  }
}

@Composable
internal fun rememberVideoSelectionPanelState(
  itemId: String,
  info: VideoInfo?,
  currentCid: Long,
): VideoSelectionPanelState {
  val state = remember {
    VideoSelectionPanelState(itemId).apply { update(itemId, info, currentCid) }
  }
  LaunchedEffect(itemId, info, currentCid) { state.update(itemId, info, currentCid) }
  return state
}
