package com.biliss.core.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionSpecTest {
  private fun run(spec: AnimationSpec<Float>, from: Float = 0f, to: Float = 1f, velocity: Float = 0f) =
    TargetBasedAnimation(spec, Float.VectorConverter, from, to, velocity)

  private val pages = listOf(PageEnterAnimation, PageReturnAnimation, PageGestureSettlement, StageEnterAnimation, StageReturnAnimation, StageGestureSettlement)

  @Test fun 走满一屏最后一帧也不跳() {
    for (spec in pages) for (velocity in listOf(0f, 1.2f)) for (hertz in listOf(60, 90, 120)) {
      val animation = run(spec, velocity = velocity)
      val frame = 1_000_000_000L / hertz
      val last = animation.durationNanos / frame * frame
      val step = abs(1f - animation.getValueFromNanos(last - if (last == animation.durationNanos) frame else 0L)) * SCREEN
      assertTrue("$hertz 帧时最后一步 $step 像素", step <= 1f)
    }
  }

  @Test fun 固定时长照MusicOne() {
    assertEquals(420, (run(PageEnterAnimation).durationNanos / 1_000_000).toInt())
    assertEquals(320, (run(PageReturnAnimation).durationNanos / 1_000_000).toInt())
    assertEquals(480, (run(StageEnterAnimation).durationNanos / 1_000_000).toInt())
    assertEquals(360, (run(StageReturnAnimation).durationNanos / 1_000_000).toInt())
  }

  @Test fun 起步快后段长长减速() {
    val animation = run(PageEnterAnimation)
    val total = animation.durationNanos
    assertTrue(animation.getValueFromNanos(total / 3) > .6f)
    assertTrue(animation.getValueFromNanos(total * 2 / 3) > .92f)
  }

  @Test fun 曲线和MusicOne同一条() {
    val ours = run(motionTween(400))
    val ease = androidx.compose.animation.core.CubicBezierEasing(.2f, 0f, 0f, 1f)
    for (step in 0..10) assertEquals(ease.transform(step / 10f), ours.getValueFromNanos(step * 40_000_000L), .001f)
  }

  private companion object { const val SCREEN = 2_400f }
}
