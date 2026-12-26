package com.biliss.core.motion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGestureIntentTest {
    @Test fun 拖过一半就关闭() = assertTrue(shouldDismissPage(.6f, 0f, true, distanceDp = 300f))
    @Test fun 轻拖未过线保持打开() = assertFalse(shouldDismissPage(.05f, 0f, true, distanceDp = 30f))
    @Test fun 快速下划直接关闭() = assertTrue(shouldDismissPage(.08f, 900f, true, distanceDp = 40f))
    @Test fun 向上甩动不会关闭() = assertFalse(shouldDismissPage(.2f, -900f, true, distanceDp = 60f))
    @Test fun 拉回原侧撤销关闭() = assertFalse(shouldDismissPage(.2f, 0f, true, 120f, reverseDistanceDp = 40f))
    @Test fun 手势被系统取消时回到原状态() = assertFalse(shouldDismissPage(.6f, 0f, false, distanceDp = 300f))
}

/** 下拉关闭整页：[progress] 为已关闭比例，[velocityY] 向下为正（dp/s）。 */
private fun shouldDismissPage(progress: Float, velocityY: Float, releasedNormally: Boolean,
                      distanceDp: Float = 24f, reverseDistanceDp: Float = 0f): Boolean =
    pageGestureTarget(1f - progress, -velocityY, -distanceDp, true, releasedNormally,
        threshold = .5f, reverseDistanceDp = reverseDistanceDp,
        flingDistanceDp = 32f, flingVelocityDp = 650f).not()
