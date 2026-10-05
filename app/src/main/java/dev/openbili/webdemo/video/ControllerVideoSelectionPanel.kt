package dev.openbili.webdemo.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** 控制器侧栏复用触屏选集的加载与切集状态，页面壳只负责播放器控制。 */
@Composable
internal fun ControllerVideoSelectionPanel(
  state: VideoSelectionPanelState,
  onAction: (ControllerPlaybackActionItem) -> Unit,
  onBack: () -> Unit,
) {
  val info = state.info ?: return
  val groups = remember(info) { controllerVideoSelectionGroups(info) }
  val selectedKeys = buildSet {
    info.pages.firstOrNull { it.cid == state.currentCid }?.let { add("page:${it.page}") }
    val episodes = info.collection?.episodes.orEmpty()
    episodes.getOrNull(collectionSelectedIndex(episodes, info.bvid, state.currentCid))?.let {
      add("collection:${it.bvid}:${it.cid}")
    }
  }
  ControllerPlaybackSelectionPanel(
    selectionItems = emptyList(),
    selectionGroups = groups,
    preferredGroupKey = state.selectedGroupKey,
    groupRequestId = state.pageNavigationId,
    selectedKeys = selectedKeys,
    loading = state.loading,
    pageCounts = rememberCollectionPageCounts(info),
    onItemClick = { action ->
      if (action.collectionBvid() != null) {
        val episode =
          info.collection?.episodes?.firstOrNull { "collection:${it.bvid}:${it.cid}" == action.key }
        if (episode != null) {
          val page = info.pages.firstOrNull { info.bvid == episode.bvid && it.cid == episode.cid }
          state.showEpisodePages(
            episode.bvid,
            if (page == null) feedItemFromCollectionEpisode(episode).id else null,
          )
          if (page != null) {
            if (page.cid != state.currentCid)
              onAction(ControllerPlaybackActionItem("page:${page.page}", page.part))
          } else onAction(action)
        }
      } else if (action.key !in selectedKeys) onAction(action)
    },
    onBack = onBack,
  )
}
