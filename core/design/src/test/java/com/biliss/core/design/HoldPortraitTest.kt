package com.biliss.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.biliss.core.motion.holdPortrait
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HoldPortraitTest {
  @get:Rule val compose = createComposeRule()

  private fun measured(covered: Boolean = true): IntSize {
    var size = IntSize.Zero
    compose.setContent { Box(Modifier.holdPortrait(covered).fillMaxSize().onSizeChanged { size = it }) }
    compose.waitForIdle()
    return size
  }

  @Test
  @Config(qualifiers = "w800dp-h360dp-land-mdpi")
  fun coveredPageKeepsPortraitOnATurnedPhone() = measured().let { assertTrue("$it", it.height > it.width) }

  @Test
  @Config(qualifiers = "w800dp-h360dp-land-mdpi")
  fun fullscreenPageItselfTurns() = measured(false).let { assertTrue("$it", it.width > it.height) }

  @Test
  @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
  fun tabletFollowsTheScreen() = measured().let { assertTrue("$it", it.width > it.height) }
}
