package com.biliss.core.design

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class UnfoldTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var open by mutableStateOf(false)

  private fun show(full: Int) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.fillMaxSize().background(Color.White)) {
        Unfold(open, short = { Box(Modifier.fillMaxWidth().height(60.dp).background(Color.Black)) }) { Box(Modifier.fillMaxWidth().height(full.dp).background(Color.Black)) }
      }
    }
    compose.mainClock.advanceTimeBy(100)
  }

  /** 中间那一列从上到下的明暗，0 是黑。 */
  private fun column(): List<Int> = compose.activity.window.decorView.let { view ->
    val at = IntArray(2).also { compose.activity.findViewById<android.view.View>(android.R.id.content).getLocationInWindow(it) }[1]
    val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    List(300) { shot.getPixel(200, at + it) and 255 }
  }

  @Test fun 本来看得见的几行从头到尾不淡() {
    show(200)
    var soft = 0
    for (target in listOf(true, false)) {
      open = target
      repeat(24) {
        compose.mainClock.advanceTimeByFrame()
        val light = column()
        assertEquals("第 $it 帧", 0, light.take(59).max())
        soft += light.count { value -> value in 20..235 }
      }
    }
    assertTrue("新露出的边缘应当化开", soft > 40)
  }

  @Test fun 前后一样高就完全不动() {
    show(60)
    val before = column()
    open = true
    repeat(24) { compose.mainClock.advanceTimeByFrame(); assertEquals(before, column()) }
  }
}
