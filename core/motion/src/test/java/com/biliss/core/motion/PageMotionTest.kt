package com.biliss.core.motion

import org.junit.Assert.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test

class PageMotionTest {
    @Test fun resizingPlayerDuringReturnPreservesTheAnimationAndRetargetsSnapshots() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280,
            sharedAnchorKeys = setOf("cover"))
        motion.updateHost(Rect(0f, 0f, 1000f, 2000f))
        motion.sources["cover"] = MotionAnchor(Rect(100f, 100f, 300f, 300f))
        motion.targets["cover"] = MotionAnchor(Rect(200f, 400f, 800f, 1000f))
        motion.request(false)
        repeat(4) { yield(); clock.sendFrame(it * 16_000_000L) }
        val phase = motion.phase
        val progress = motion.value
        motion.updateHost(Rect(0f, 0f, 500f, 1000f))
        yield()
        assertEquals(phase, motion.phase)
        assertEquals(progress, motion.value, 0f)
        assertEquals(Rect(50f, 50f, 150f, 150f), motion.sourceSnapshot["cover"]?.bounds)
        repeat(100) { yield(); clock.sendFrame((it + 4) * 16_000_000L) }
        assertEquals(MotionPhase.HIDDEN, motion.phase)
        coroutineContext.cancelChildren()
    }

    @Test fun openingDragRetainsDistanceDuringPreparationAndCanSettleImmediately() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 480, 360,
            StageReturnAnimation, StageEnterAnimation, StageGestureSettlement)
        motion.updateHost(Rect(0f, 0f, 1000f, 2000f))
        assertTrue(motion.beginOpeningDrag())
        motion.dragTo(.4f)
        assertEquals(0f, motion.value)
        assertEquals(.4f, motion.dragProgress)
        motion.releaseDragWithVelocity(3f, maxVelocity = 6f)
        motion.request(true)
        motion.targets["cover"] = MotionAnchor(Rect(0f, 0f, 300f, 300f))
        repeat(150) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertEquals(MotionPhase.SHOWN, motion.phase)
        assertEquals(1f, motion.value)
        coroutineContext.cancelChildren()
    }

    @Test fun 打开手势准备结束后从起点追上手指不瞬移() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 480, 360,
            StageReturnAnimation, StageEnterAnimation, StageGestureSettlement)
        motion.updateHost(Rect(0f, 0f, 1000f, 2000f))
        assertTrue(motion.beginOpeningDrag())
        motion.dragTo(.3f)
        motion.targets["cover"] = MotionAnchor(Rect(0f, 0f, 300f, 300f))
        var frame = 0L
        suspend fun pump() { yield(); clock.sendFrame(frame * 16_000_000L); frame++; yield() }
        while (motion.phase != MotionPhase.DRAGGING && frame < 30) pump()
        assertEquals(MotionPhase.DRAGGING, motion.phase)
        assertEquals(0f, motion.value, .001f)
        var previous = motion.value
        repeat(12) {
            pump()
            assertTrue(motion.value >= previous)
            assertTrue(motion.value - previous < .12f)
            previous = motion.value
        }
        assertEquals(.3f, motion.value, .001f)
        // 追上后一比一跟手。
        motion.dragTo(.5f)
        assertEquals(.5f, motion.value, .001f)
        coroutineContext.cancelChildren()
    }

    @Test fun 追赶途中松手从当前画面位置继续() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 480, 360,
            StageReturnAnimation, StageEnterAnimation, StageGestureSettlement)
        motion.updateHost(Rect(0f, 0f, 1000f, 2000f))
        assertTrue(motion.beginOpeningDrag())
        motion.dragTo(.3f)
        motion.targets["cover"] = MotionAnchor(Rect(0f, 0f, 300f, 300f))
        var frame = 0L
        suspend fun pump() { yield(); clock.sendFrame(frame * 16_000_000L); frame++; yield() }
        while (motion.phase != MotionPhase.DRAGGING && frame < 30) pump()
        repeat(3) { pump() }
        val shown = motion.value
        assertTrue(shown < .3f)
        motion.request(true)
        assertEquals(shown, motion.value, .001f)
        pump()
        assertTrue(motion.value < .3f)
        coroutineContext.cancelChildren()
    }

    @Test fun 准备期内快速上划从起点带速度出发() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 480, 360,
            StageReturnAnimation, StageEnterAnimation, StageGestureSettlement)
        motion.updateHost(Rect(0f, 0f, 1000f, 2000f))
        assertTrue(motion.beginOpeningDrag())
        motion.dragTo(.4f)
        motion.releaseDragWithVelocity(3f, maxVelocity = 6f)
        motion.request(true)
        yield()
        assertEquals(MotionPhase.MOVING, motion.phase)
        assertEquals(0f, motion.value, .001f)
        coroutineContext.cancelChildren()
    }

    @Test fun cancelledOpeningPreparationDoesNotReappearAfterTargetLayout() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 480, 360)
        assertTrue(motion.beginOpeningDrag())
        motion.dragTo(.2f)
        motion.request(false, rebound = true)
        yield()
        assertEquals(MotionPhase.HIDDEN, motion.phase)
        motion.targets["cover"] = MotionAnchor(Rect(0f, 0f, 300f, 300f))
        repeat(10) { yield(); clock.sendFrame(it * 16_000_000L) }
        assertEquals(MotionPhase.HIDDEN, motion.phase)
        assertFalse(motion.wantsOpen)
        coroutineContext.cancelChildren()
    }

    @Test fun playerReversalsPreserveVelocityAndCompleteOnlyLatestRequest() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280,
            StageReturnAnimation, StageEnterAnimation)
        var time = 0L
        suspend fun frames(count: Int) {
            repeat(count) {
                yield()
                time += 16_666_667L
                clock.sendFrame(time)
                yield()
            }
        }
        var hidden = 0
        motion.onHidden = { hidden++ }
        motion.request(false)
        frames(8)
        repeat(6) { index ->
            val position = motion.value
            val velocity = motion.progress.velocity
            motion.request(index % 2 == 0)
            assertEquals(position, motion.value, .0001f)
            frames(1)
            assertEquals(velocity, motion.progress.velocity, .001f)
            frames(5)
        }
        motion.request(true)
        frames(100)
        assertEquals(MotionPhase.SHOWN, motion.phase)
        assertEquals(0, hidden)
        motion.request(false)
        frames(100)
        assertEquals(MotionPhase.HIDDEN, motion.phase)
        assertEquals(1, hidden)
        coroutineContext.cancelChildren()
    }

    @Test fun closingKeepsPageMountedUntilAnimationFinishes() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280)
        var hidden = 0
        motion.onHidden = { hidden++ }
        motion.request(false)
        assertTrue(motion.mounted)
        assertTrue(motion.targetContentHandoff)
        repeat(30) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertFalse(motion.mounted)
        assertFalse(motion.targetContentHandoff)
        assertEquals(1, hidden)
        coroutineContext.cancelChildren()
    }

    @Test fun reversingExitContinuesFromCurrentProgress() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280)
        var hidden = false
        motion.onHidden = { hidden = true }
        motion.request(false)
        repeat(8) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        val middle = motion.value
        assertTrue(middle > 0f && middle < 1f)
        motion.request(true)
        assertEquals(middle, motion.value)
        repeat(70) { yield(); clock.sendFrame((it + 8) * 16_000_000L) }
        yield()
        assertEquals(MotionPhase.SHOWN, motion.phase)
        assertFalse(hidden)
        coroutineContext.cancelChildren()
    }

    @Test fun closingDuringPreparationCannotReopenFromLateTarget() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 320, 280)
        motion.updateHost(Rect(0f, 0f, 1000f, 800f))
        motion.request(true)
        yield()
        assertEquals(MotionPhase.PREPARING, motion.phase)
        motion.request(false)
        motion.targets["cover"] = MotionAnchor(Rect(0f, 0f, 300f, 300f))
        repeat(10) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertEquals(MotionPhase.HIDDEN, motion.phase)
        coroutineContext.cancelChildren()
    }

    @Test fun duplicateOpenRequestKeepsCurrentPreparation() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), false, 320, 280)
        motion.updateHost(Rect(0f, 0f, 1000f, 800f))
        motion.request(true)
        val preparingJob = motion.phase
        motion.request(true)

        assertEquals(MotionPhase.PREPARING, preparingJob)
        assertEquals(MotionPhase.PREPARING, motion.phase)
        coroutineContext.cancelChildren()
    }

    @Test fun cancelledDragReturnsToOpenState() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 420, 340)
        assertTrue(motion.beginDrag())
        assertTrue(motion.targetContentHandoff)
        motion.dragTo(.65f)
        assertEquals(.65f, motion.value)
        motion.request(true, rebound = true)
        repeat(100) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertEquals(MotionPhase.SHOWN, motion.phase)
        assertEquals(1f, motion.value)
        assertFalse(motion.targetContentHandoff)
        coroutineContext.cancelChildren()
    }

    @Test fun playlistReturnKeepsDragVelocityAndNonlinearFinish() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280, PageReturnAnimation)
        assertTrue(motion.beginDrag())
        motion.dragTo(.3f)
        motion.releaseDragWithVelocity(-.4f)
        motion.request(false)
        repeat(8) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertTrue(motion.mounted)
        assertTrue(motion.value > 0f)
        repeat(100) { yield(); clock.sendFrame((it + 8) * 16_000_000L) }
        yield()
        assertFalse(motion.mounted)
        coroutineContext.cancelChildren()
    }

    @Test fun customExitAnimationAlsoAppliesWithoutDrag() = runBlocking {
        val clock = BroadcastFrameClock()
        val motion = PageMotion(CoroutineScope(coroutineContext + clock), true, 320, 280, tween(1000))
        motion.request(false)
        repeat(30) { yield(); clock.sendFrame(it * 16_000_000L) }
        yield()
        assertTrue(motion.mounted)
        repeat(50) { yield(); clock.sendFrame((it + 30) * 16_000_000L) }
        yield()
        assertFalse(motion.mounted)
        coroutineContext.cancelChildren()
    }

    @Test fun playerGestureSettlementClosesSmoothlyWithoutEndJumping() = runBlocking {
        listOf(16_666_667L, 8_333_333L).forEach { frameNanos ->
            val clock = BroadcastFrameClock()
            val motion = PageMotion(
                CoroutineScope(coroutineContext + clock),
                true,
                480,
                360,
                StageReturnAnimation,
                StageEnterAnimation,
                StageGestureSettlement,
            )
            val host = Rect(0f, 0f, 1200f, 2000f)
            val miniCover = Rect(24f, 1850f, 124f, 1950f)
            val playerCover = Rect(100f, 200f, 1100f, 1200f)
            motion.updateHost(host)
            motion.sources["cover"] = MotionAnchor(miniCover)
            motion.targets["cover"] = MotionAnchor(playerCover)

            var hiddenCount = 0
            motion.onHidden = { hiddenCount++ }

            assertTrue(motion.beginDrag())
            motion.dragTo(.65f)
            motion.releaseDragWithVelocity(-.4f)
            motion.request(false)

            var timeNanos = 0L
            val frames = mutableListOf<Rect>()
            while (motion.phase != MotionPhase.HIDDEN && frames.size < 600) {
                yield()
                timeNanos += frameNanos
                clock.sendFrame(timeNanos)
                yield()
                frames.add(motionRect(miniCover, playerCover, motion.value))
            }

            assertEquals(MotionPhase.HIDDEN, motion.phase)
            assertEquals(1, hiddenCount)
            assertTrue(frames.isNotEmpty())

            fun residual(rect: Rect): Float = maxOf(
                kotlin.math.abs(rect.left - miniCover.left),
                kotlin.math.abs(rect.top - miniCover.top),
                kotlin.math.abs(rect.right - miniCover.right),
                kotlin.math.abs(rect.bottom - miniCover.bottom),
            )

            val residualFrames = frames.filter { residual(it) > 0.0001f }
            assertTrue(residualFrames.isNotEmpty())
            val lastResidualFrame = residualFrames.last()
            val maxError = residual(lastResidualFrame)
            assertTrue(
                "Last residual frame error should be < 0.5px, but was $maxError px",
                maxError < 0.5f,
            )
            coroutineContext.cancelChildren()
        }
    }
}
