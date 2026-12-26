package com.biliss.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.UserRow
import com.biliss.feature.dynamic.DynamicCard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 各页停着的样子。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class PagesRenderTest : RenderTest() {
  @Test @Config(qualifiers = "sw924dp-w924dp-h3000dp-port-mdpi") fun components() = shoot("components-tablet", false) { Root(Route.Components) }
  @Test @Config(qualifiers = Phone) fun componentsPhone() = shoot("components-phone", true) { Root(Route.Components) }
  @Test @Config(qualifiers = Tablet) fun home() = shoot("home-tablet", false) { Root() }
  @Test @Config(qualifiers = Tablet) fun homeDark() = shoot("home-tablet-dark", true) { Root() }
  @Test @Config(qualifiers = Phone) fun homePhone() = shoot("home-phone", false) { Root() }
  @Test @Config(qualifiers = Tablet) fun space() = shoot("space-tablet", false) { Root(space) }
  @Test @Config(qualifiers = Phone) fun spacePhone() = shoot("space-phone", true) { Root(space) }
  @Test @Config(qualifiers = Tablet) fun spaceScrolled() = shoot("space-scrolled", false, { compose.onRoot().performTouchInput { swipe(Offset(900f, 800f), Offset(900f, 200f), 400) } }) { Root(space) }
  @Test @Config(qualifiers = Tablet) fun videoPage() = shoot("video-tablet", false) { Root(video) }
  @Test @Config(qualifiers = Phone) fun videoPhone() = shoot("video-phone", true) { Root(video) }
  @Test @Config(qualifiers = Upright) fun homeUpright() = shoot("home-upright", false) { Root() }
  @Test @Config(qualifiers = Tablet) fun messages() = shoot("messages-tablet", false) { Root(Route.Messages) }
  @Test @Config(qualifiers = Phone) fun messagesPhone() = shoot("messages-phone", true) { Root(Route.Messages) }
  @Test @Config(qualifiers = Phone) fun settingsPhone() = shoot("settings-phone", false, { compose.onRoot().performTouchInput { swipe(Offset(500f, 1800f), Offset(500f, 900f), 400) } }) { Root(Route.Settings) }
  @Test @Config(qualifiers = Tablet) fun indexTablet() = shoot("index-tablet", false) { Root(Route.BangumiSearch(com.biliss.core.bili.BangumiExploreCategory.entries.first())) }
  @Test @Config(qualifiers = Tablet) fun live() = shoot("live-tablet", false) { Root(Route.Live(1, "深夜修灯塔", "https://i0.hdslb.com/bfs/archive/c2.jpg", "灯塔里的阿北")) }
  @Test @Config(qualifiers = Tablet) fun people() = shoot("people-tablet", false) {
    Stage {
      LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(4) { UserRow(it + 1L, listOf("海风与咸鱼", "机械键盘不加班", "官方小助手", "阿北")[it], "https://i0.hdslb.com/bfs/face/u$it.jpg", "在海边修灯塔，也修别的东西", "people") }
        items(4) { DynamicCard(SpaceDynamicItem(id = "d$it", commentOid = 1, commentType = 17, authorMid = it + 1L, authorName = "灯塔里的阿北", authorFace = "https://i0.hdslb.com/bfs/face/d$it.jpg", publishTimestamp = 1766000000, text = "灯塔的灯今天终于亮了。三年，谢谢每一位来看过的人。", likeCount = 1200, commentCount = 88), "test") }
      }
    }
  }
}
