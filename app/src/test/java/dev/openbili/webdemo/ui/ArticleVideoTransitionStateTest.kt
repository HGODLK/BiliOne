package dev.openbili.webdemo.ui

import dev.openbili.webdemo.feed.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleVideoTransitionStateTest {
  private val item = FeedItem("BV1", "视频", "", "", null, null, null)

  @Test
  fun articleMayOpenVideoFromFeedOrSuspendedVideoButNotDuringTransition() {
    assertTrue(canEnterArticleVideo(TransitionPhase.Feed, true, false))
    assertTrue(canEnterArticleVideo(TransitionPhase.Video(item, null), true, true))
    assertFalse(canEnterArticleVideo(TransitionPhase.Video(item, null), true, false))
    assertFalse(canEnterArticleVideo(TransitionPhase.Feed, false, false))
    assertFalse(canEnterArticleVideo(TransitionPhase.ToVideo(item, null), true, true))
    assertFalse(canEnterArticleVideo(TransitionPhase.ToFeed(item, null), true, true))
  }

  @Test
  fun linkedVideoHidesRetainedArticleUntilReturningToIt() {
    assertFalse(shouldShowArticleFrame(true, false, 0, 0, suspendedVideoCoversCurrent = false))
    assertTrue(shouldShowArticleFrame(true, true, 0, 0, suspendedVideoCoversCurrent = false))
    assertTrue(shouldShowArticleFrame(false, false, 0, 0, suspendedVideoCoversCurrent = false))
    assertFalse(shouldShowArticleFrame(true, true, 2, 1, suspendedVideoCoversCurrent = false))
  }

  @Test
  fun linkedVideoPreservesParentRouteButInvalidatesSharedPlayerEvenForSameVideo() {
    val original =
      SuspendedArticleVideo(
        item,
        listOf(StackFrame(item.id, item, PageOrigin.Home, null)),
        retainedArticleDepth = 0,
        wasPlaying = false,
        playerWasReady = true,
      )
    val released = original.releaseForLinkedVideo()
    assertEquals(original.item, released.item)
    assertEquals(original.stack, released.stack)
    assertFalse(released.wasPlaying)
    assertFalse(released.playerWasReady)
    assertFalse(released.coversCurrentVideo)
    val child =
      SuspendedArticleVideo(
        item,
        listOf(StackFrame(item.id, item, PageOrigin.Article, null)),
        retainedArticleDepth = 1,
        wasPlaying = true,
        playerWasReady = true,
        previous = released,
      )
    assertTrue(isReturningToSuspendedVideo(child.retainedArticleDepth, 1))
    assertSame(released, child.releaseForLinkedVideo().previous)
    assertTrue(isReturningToSuspendedVideo(released.retainedArticleDepth, 0))
  }

  @Test
  fun articleOpenedFromVideoOnlyShowsFramesAboveRetainedDepth() {
    assertFalse(
      shouldShowArticleFrame(
        showVideo = true,
        returningVideoToArticle = false,
        retainedArticleDepth = 2,
        frameIndex = 1,
      )
    )
    assertTrue(
      shouldShowArticleFrame(
        showVideo = true,
        returningVideoToArticle = false,
        retainedArticleDepth = 2,
        frameIndex = 2,
      )
    )
  }

  @Test
  fun ordinaryArticleVisibilityStillFollowsVideoLayer() {
    assertTrue(
      shouldShowArticleFrame(
        showVideo = false,
        returningVideoToArticle = false,
        retainedArticleDepth = null,
        frameIndex = 0,
      )
    )
    assertFalse(
      shouldShowArticleFrame(
        showVideo = true,
        returningVideoToArticle = false,
        retainedArticleDepth = null,
        frameIndex = 0,
      )
    )
    assertTrue(
      shouldShowArticleFrame(
        showVideo = true,
        returningVideoToArticle = true,
        retainedArticleDepth = null,
        frameIndex = 0,
      )
    )
  }

  @Test
  fun suspendedVideoIsRestoredAtItsArticleStackBoundary() {
    assertFalse(isReturningToSuspendedVideo(retainedArticleDepth = null, remainingArticleDepth = 0))
    assertFalse(isReturningToSuspendedVideo(retainedArticleDepth = 2, remainingArticleDepth = 3))
    assertTrue(isReturningToSuspendedVideo(retainedArticleDepth = 2, remainingArticleDepth = 2))
  }

  @Test
  fun onlyArticlesOpenedAboveSuspendedVideoCoverThePlayer() {
    assertFalse(articleCoversSuspendedVideo(articleDepth = 0, retainedArticleDepth = 0))
    assertTrue(articleCoversSuspendedVideo(articleDepth = 1, retainedArticleDepth = 0))
    assertFalse(articleCoversSuspendedVideo(articleDepth = 1, retainedArticleDepth = 1))
    assertTrue(articleCoversSuspendedVideo(articleDepth = 2, retainedArticleDepth = 1))
  }

  @Test
  fun restoredVideoIsNotCoveredWhenSuspensionSnapshotIsCleared() {
    assertFalse(articleCoversSuspendedVideo(articleDepth = 3, retainedArticleDepth = null))
  }
}
