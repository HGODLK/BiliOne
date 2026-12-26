package com.biliss.core.motion

import kotlinx.coroutines.*
import org.junit.Assert.*
import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import org.junit.Test

class GestureReleaseVelocityTest {
    @Test fun highRefreshRateTinyContinuousMovesKeepTheirActualMomentum() {
        for (density in listOf(1f, 3f)) {
            val release = GestureReleaseVelocity(0L, density, stablePlayerSettlement = true)
            for (time in 8L..200L step 8L) release.moved(time, .4f * density)
            assertEquals(50f, release.settlingVelocity(201L, 0f, true) / density, .001f)
            assertEquals(0f, release.settlingVelocity(400L, 0f, true), 0f)
        }
    }

    @Test fun finalLiftNoiseIsRejectedButRealReversalAndOrdinaryCallersRemainAvailable() {
        val release = GestureReleaseVelocity(0L, stablePlayerSettlement = true)
        release.moved(20L, 20f)
        assertEquals(0f, release.finalDelta(30L, -2f), 0f)
        assertEquals(0f, release.finalDelta(30L, 100f), 0f)
        assertEquals(10f, release.finalDelta(30L, 10f), 0f)
        assertEquals(-16f, release.finalDelta(40L, -16f), 0f)
        assertEquals(-2f, GestureReleaseVelocity(0L).finalDelta(30L, -2f), 0f)
    }

    @Test fun playerSettlementRejectsLiftSpikesWithoutChangingIntentOrOtherCallers() {
        val player = GestureReleaseVelocity(0L, stablePlayerSettlement = true)
        val ordinary = GestureReleaseVelocity(0L)
        listOf(player, ordinary).forEach { release ->
            release.moved(20L, 20f)
            release.moved(40L, 20f)
            release.moved(60L, 20f)
        }
        assertEquals(1000f, player.settlingVelocity(65L, 7000f, true), .001f)
        assertEquals(7000f, player.released(65L, 7000f, true), .001f)
        assertEquals(7000f, ordinary.settlingVelocity(65L, 7000f, true), .001f)
    }

    @Test fun playerSettlementKeepsSparseMomentumAndDistinguishesNoiseFromRealReversal() {
        listOf(1f, 2f, 3f).forEach { density ->
            val release = GestureReleaseVelocity(0L, density, stablePlayerSettlement = true)
            release.moved(20L, -32f * density)
            release.moved(30L, 3f * density)
            assertEquals(-1600f, release.settlingVelocity(35L, 500f * density, true) / density, .001f)
            assertEquals(0f, release.settlingVelocity(180L, -2000f * density, true), 0f)
            release.moved(200L, 12f * density)
            assertTrue(release.settlingVelocity(205L, -2000f * density, true) > 0f)
            assertEquals(0f, release.settlingVelocity(205L, 2000f * density, false), 0f)
        }
    }

    @Test fun playerSettlementRespondsToRecentDeceleration() {
        val release = GestureReleaseVelocity(0L, stablePlayerSettlement = true)
        release.moved(20L, 40f)
        release.moved(40L, 20f)
        release.moved(60L, 10f)
        release.moved(80L, 5f)
        assertTrue(release.settlingVelocity(85L, 8000f, true) in 250f..1000f)
    }

    @Test fun stoppedFingerAndCancelledGestureDiscardResidualVelocity() {
        val release = GestureReleaseVelocity(100)
        release.moved(120, 8f)
        assertEquals(0f, release.released(250, 1500f, true), 0f)
        assertEquals(0f, release.released(140, 1500f, false), 0f)
        assertEquals(1500f, release.released(140, 1500f, true), 0f)
    }

    @Test fun liftNoiseCannotReverseTheLastMeaningfulDirection() {
        val release = GestureReleaseVelocity(100)
        release.moved(120, 10f)
        release.moved(130, -.2f)
        assertEquals(500f, release.released(140, -30f, true), 0f)
        release.moved(145, -8f)
        assertEquals(-1200f, release.released(160, -1200f, true), 0f)
    }

    @Test fun pauseDecaysAndMeaningfulReversalUsesTheNewDirection() {
        val release = GestureReleaseVelocity(100)
        release.moved(120, 24f)
        assertEquals(1200f, release.released(140, 1200f, true), 0f)
        assertTrue(release.released(180, 1200f, true) in 0f..900f)
        assertEquals(0f, release.released(230, 1200f, true), 0f)
        release.moved(260, -30f)
        assertTrue(release.released(270, 0f, true) < 0f)
    }

    @Test fun releaseAnimationKeepsShortPauseMomentumWithoutKeepingStoppedFingerMomentum() {
        val release = GestureReleaseVelocity(100)
        release.moved(120, 24f)
        val intent = release.released(180, 1200f, true)
        val settling = release.settlingVelocity(180, 1200f, true)
        assertTrue(settling > intent)
        assertEquals(1200f, settling, .001f)
        assertEquals(0f, release.settlingVelocity(280, 1200f, true), 0f)
        assertEquals(0f, release.settlingVelocity(140, 1200f, false), 0f)
    }

    @Test fun diagonalFirstSamplesKeepListeningForVerticalIntent() {
        assertEquals(0, verticalSlopIntent(9f, 8f, 8f))
        assertEquals(1, verticalSlopIntent(10f, 15f, 8f))
        assertEquals(0, verticalSlopIntent(10f, 11f, 8f))
        assertEquals(-1, verticalSlopIntent(30f, 8f, 8f))
    }

    @Test fun playerDragReleaseAndReversalKeepPositionAndVelocity() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280,
            StageReturnAnimation, StageEnterAnimation, motionSpring(stiffness = 320f),
            immediateGestureHandoff = true).apply { waitForTarget = false }
        var time = 0L
        suspend fun frames(count: Int) {
            repeat(count) { yield(); time += 16_666_667L; clock.sendFrame(time); yield() }
        }
        assertTrue(motion.beginDrag())
        motion.dragTo(.6f)
        motion.releaseDragWithVelocity(-1.2f, releaseTimeNanos = time)
        motion.request(false)
        yield()
        assertEquals(.6f, motion.value, .0001f)
        assertEquals(-1.2f, motion.progress.velocity, .001f)
        frames(1)
        assertTrue("松手后的首个有效动画帧应继续移动", motion.value < .6f)
        frames(3)
        assertTrue(motion.value < .6f)
        val position = motion.value
        val velocity = motion.progress.velocity
        motion.request(true)
        assertEquals(position, motion.value, .0001f)
        frames(1)
        assertEquals(velocity, motion.progress.velocity, .001f)
        frames(120)
        assertEquals(MotionPhase.SHOWN, motion.phase)
        coroutineContext.cancelChildren()
    }
}
