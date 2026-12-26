package com.biliss.feature.video

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.VideoEngagement
import com.biliss.core.bili.VideoInfo
import com.biliss.core.design.BilissTheme
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 四个操作图标；设了 SHOTS 时存图，对着官方客户端看样子。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h360dp-xxhdpi")
class ActionMarksTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var done by mutableStateOf(false)

  private fun picture(): Bitmap = compose.activity.window.decorView.let { view -> Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }

  private fun save(name: String) {
    val folder = System.getenv("SHOTS") ?: return
    File(folder, "$name.png").outputStream().use { picture().compress(Bitmap.CompressFormat.PNG, 90, it) }
  }

  private fun show(dark: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      BilissTheme(AppSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 40.dp), Arrangement.spacedBy(24.dp)) {
          for (on in listOf(false, done, true)) Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            ThumbMark(on, true, markInk(on))
            ThumbMark(on, true, markInk(on), down = true)
            CoinMark(if (on) 1 else 0, markInk(on))
            CoinMark(if (on) 2 else 0, markInk(on))
            StarMark(on, true, markInk(on))
          }
        }
      }
    }
    compose.mainClock.advanceTimeBy(800)
  }

  private fun walk(tag: String, dark: Boolean) {
    show(dark)
    save("$tag-0")
    compose.runOnUiThread { done = true; Snapshot.sendApplyNotifications() }
    compose.mainClock.advanceTimeByFrame()
    repeat(5) { compose.mainClock.advanceTimeBy(80); save("$tag-${it + 1}") }
    compose.mainClock.advanceTimeBy(800)
    // 做完以后停下来的样子，和进页面时本来就做过的一样。
    val shot = picture()
    val scale = 3
    for (x in 0 until shot.width step 5) for (y in 0 until 23 * scale step 5) {
      val top = (40 + 47) * scale + y
      assertEquals(shot.getPixel(x, top), shot.getPixel(x, top + 47 * scale))
    }
    save("$tag-6")
  }

  @Test fun light() = walk("marks-light", false)
  @Test fun dark() = walk("marks-dark", true)

  private val info = VideoInfo("BV2", 2, 11, "", "", "", "", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, "", emptyList(), null)
  private fun state(liked: Boolean, disliked: Boolean) = VideoUiState(FeedCard.fromJson(org.json.JSONObject("""{"id":2,"bvid":"BV2","title":"","pic":"","duration":0,"owner":{"mid":1,"name":"","face":""},"stat":{"view":0,"danmaku":0}}""")), info = info.copy(likeCount = 10), engagement = VideoEngagement(liked = liked, disliked = disliked))

  @Test fun 点赞和不喜欢只能有一个() {
    val disliked = state(true, false).judged(liked = false, disliked = true)
    assertEquals(9L, disliked.info!!.likeCount.toLong())
    assertTrue(disliked.engagement.disliked && !disliked.engagement.liked)
    val back = disliked.judged(liked = true, disliked = false)
    assertEquals(10L, back.info!!.likeCount.toLong())
    assertEquals("不喜欢没有数字，撤回不影响点赞数", 10L, state(false, true).judged(false, false).info!!.likeCount.toLong())
  }
}
