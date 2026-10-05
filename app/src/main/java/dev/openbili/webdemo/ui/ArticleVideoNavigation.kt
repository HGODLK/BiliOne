package dev.openbili.webdemo.ui

import dev.openbili.webdemo.PlayerState

/** 专栏中的新视频会接管共享播放器，父视频快照继续保留到退出该专栏。 */
internal fun SuspendedArticleVideo.releaseForLinkedVideo(): SuspendedArticleVideo =
  copy(coversCurrentVideo = false, playerWasReady = false)

internal fun canEnterArticleVideo(
  phase: TransitionPhase,
  hasArticle: Boolean,
  suspendedVideoCoversCurrent: Boolean,
): Boolean =
  hasArticle &&
    (phase is TransitionPhase.Feed ||
      (phase is TransitionPhase.Video && suspendedVideoCoversCurrent))

internal fun AppRootArticleContext.prepareArticleVideoEntry(): Boolean {
  if (transitionSession != null || articleTransitionSession != null) return false
  if (
    !canEnterArticleVideo(
      transitionPhase,
      articleStack.isNotEmpty(),
      articleSuspendedVideo?.coversCurrentVideo == true,
    )
  )
    return false
  articleSuspendedVideo = articleSuspendedVideo?.releaseForLinkedVideo()
  // 复用根视频进场，来源仍由 ARTICLE 标记；被挂起的视频不占用进场门禁。
  transitionPhase = TransitionPhase.Feed
  return true
}

internal fun AppRootArticleContext.captureVideoForArticle(): Boolean {
  val current = appState.selectedVideo ?: return true
  if (transitionSession != null || transitionPhase !is TransitionPhase.Video) return false
  val entry = snapshotEntry(current)
  cacheEntry(entry)
  commitPlaybackProgress()
  val wasPlaying = playerViewModel.exoPlayer?.isPlaying == true
  val playerWasReady = playerState is PlayerState.Ready
  playerViewModel.exoPlayer?.pause()
  playerViewModel.cancelPendingLoad()
  articleSuspendedVideo =
    SuspendedArticleVideo(
      item = current,
      stack =
        videoStack.ifEmpty { listOf(StackFrame(current.id, current, PageOrigin.Other, null)) },
      retainedArticleDepth = articleStack.size,
      wasPlaying = wasPlaying,
      playerWasReady = playerWasReady,
      entry = entry,
      previous = articleSuspendedVideo,
    )
  dataCommitAllowedId = null
  playerActivationId = null
  return true
}

internal fun AppRootArticleContext.resumeArticleParentVideo() {
  val suspended = articleSuspendedVideo ?: return
  val retained = suspended.entry ?: videoEntryCache[suspended.item.id]
  val reusePlayer =
    suspended.coversCurrentVideo &&
      suspended.playerWasReady &&
      appState.selectedVideo?.id == suspended.item.id
  if (!reusePlayer) {
    // 即使子视频与父视频同 BV，也恢复独立保存的页数、评论和播放位置。
    if (retained != null) {
      cacheEntry(retained)
      restoreEntry(retained)
    } else clearVisibleVideoData()
    mainViewModel.openVideo(suspended.item)
  }
  videoStack = suspended.stack
  dataCommitAllowedId = suspended.item.id
  playerActivationId = suspended.item.id
  transitionPhase =
    TransitionPhase.Video(suspended.item, suspended.stack.lastOrNull()?.sourceCardBounds)
  articleSuspendedVideo = suspended.previous
  if (reusePlayer) {
    showEmbeddedCover = false
    if (suspended.wasPlaying) playerViewModel.exoPlayer?.play()
    else playerViewModel.exoPlayer?.pause()
  } else {
    showEmbeddedCover = true
    playerViewModel.loadVideo(
      suspended.item,
      startPositionMs = retained?.savedPositionMs ?: 0L,
      preferredStreamIndex = retained?.qualityIndex,
      preferredResolutionMode = currentPreferredResolutionMode(),
      page = retainedPlaybackPage(suspended.item.id),
      restoreSavedProgress = false,
      playWhenReady = suspended.wasPlaying,
    )
  }
}
