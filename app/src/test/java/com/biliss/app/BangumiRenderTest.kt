package com.biliss.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.biliss.core.navigation.Route
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 番剧的频道页和播放页。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class BangumiRenderTest : RenderTest() {
  private fun channel(tag: String, name: String? = null, dark: Boolean = false) = shoot("bangumi-$tag-low", dark, {
    compose.onAllNodes(hasText("番剧") or hasContentDescription("番剧")).onLast().performClick()
    settle()
    if (name != null) { compose.onAllNodesWithText(name).onLast().performClick(); settle() }
    save("bangumi-$tag")
    compose.onRoot().performTouchInput { swipe(Offset(width * .5f, height * .8f), Offset(width * .5f, height * .25f), 300) }
    settle()
  }) { Root() }

  /** 点开本期推荐，逐帧看起飞那一下抖不抖。 */
  private fun hero(tag: String) = shoot("$tag-back", false, {
    compose.onAllNodes(hasText("番剧") or hasContentDescription("番剧")).onLast().performClick()
    calm()
    save("$tag-rest")
    compose.onAllNodesWithText("本期推荐").onFirst().performTouchInput { click() }
    film(48)
    settle()
    save("$tag-shown")
  }) { Root() }

  @Test @Config(qualifiers = Phone) fun heroPhone() = hero("hero-phone")
  @Test @Config(qualifiers = Tablet) fun heroTablet() = hero("hero-tablet")

  @Test @Config(qualifiers = Tablet) fun featured() = channel("featured")
  @Test @Config(qualifiers = Tablet) fun guochuang() = channel("guochuang", "国创")
  @Test @Config(qualifiers = Tablet) fun movie() = channel("movie", "电影", dark = true)
  @Test @Config(qualifiers = Phone) fun featuredPhone() = channel("featured-phone")
  @Test @Config(qualifiers = Phone) fun animePhone() = channel("guochuang-phone", "国创")
  @Test @Config(qualifiers = Upright) fun featuredUpright() = channel("featured-upright")

  private fun play(type: Int) = Route.Bangumi(type * 100L, 0, "深海来信", "https://i0.hdslb.com/bfs/bangumi/poster0.jpg")

  @Test @Config(qualifiers = Tablet) fun page() = shoot("bangumi-page", false) { Root(play(1)) }
  /** 点简介原地展开，再点原路缩回。 */
  @Test @Config(qualifiers = Tablet) fun unfold() = shoot("bangumi-fold-back", false, {
    val text = compose.onAllNodesWithText("灯塔熄灭的那个晚上", substring = true)
    text.onFirst().performClick()
    repeat(5) { step(64); save("bangumi-fold$it") }
    settle()
    save("bangumi-fold-open")
    compose.onAllNodesWithText("演员").onFirst().performClick()
    settle()
  }) { Root(play(1)) }

  @Test @Config(qualifiers = Phone) fun episodesPhone() = shoot("bangumi-episodes-phone", false, {
    compose.onAllNodesWithText("全部 12").onFirst().performClick()
  }) { Root(play(1)) }

  @Test @Config(qualifiers = Phone) fun pagePhone() = shoot("bangumi-page-phone", true) { Root(play(1)) }
  @Test @Config(qualifiers = Tablet) fun moviePage() = shoot("bangumi-page-movie", false) { Root(play(2)) }
}
