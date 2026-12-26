package com.biliss.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.biliss.core.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 每一排切换按钮，整块都要点得动：上、下、左、右、中间各点一次，按手指真正落下的位置算，不许被藏着的东西挡住。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class TabHitTest : RenderTest() {
  private class Tab(val name: String, val bounds: Rect, val on: Boolean)

  private fun tabs(): List<Tab> {
    val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
    fun name(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()
    return compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().map { Tab(name(it), it.boundsInRoot, it.config.getOrNull(SemanticsProperties.Selected) == true) }
      .filter { it.name.isNotBlank() && it.bounds.width > 8f && it.bounds.height > 8f && it.bounds.left >= screen.left && it.bounds.right <= screen.right }
  }

  private fun tap(at: Offset) {
    compose.onRoot().performTouchInput { click(at) }
    repeat(4) { step(150) }
  }

  /** [names] 是同一排的几颗。 */
  private fun check(vararg names: String) {
    names.forEach { name ->
      val place = tabs().lastOrNull { it.name.startsWith(name) }
      assertTrue("找不到“$name”，现在有 ${tabs().map { it.name }}", place != null)
      val other = names.first { it != name }
      val r = place!!.bounds
      mapOf("上" to Offset(r.center.x, r.top + 2), "下" to Offset(r.center.x, r.bottom - 3), "左" to Offset(r.left + 6, r.center.y), "右" to Offset(r.right - 7, r.center.y), "中" to r.center).forEach { (side, _) ->
        tabs().last { it.name.startsWith(other) }.let { tap(it.bounds.center) }
        // 换过去以后那一排可能滚回来了，按现在的位置点。
        val now = tabs().last { it.name.startsWith(name) }.bounds
        tap(when (side) { "上" -> Offset(now.center.x, now.top + 2); "下" -> Offset(now.center.x, now.bottom - 3); "左" -> Offset(now.left + 6, now.center.y); "右" -> Offset(now.right - 7, now.center.y); else -> now.center })
        assertEquals("“$name”的${side}边点不动", true, tabs().last { it.name.startsWith(name) }.on)
      }
    }
  }

  private fun drag() {
    compose.onRoot().performTouchInput { swipe(Offset(width * .5f, height * .8f), Offset(width * .5f, height * .5f), 300) }
    settle()
  }

  /** 标签跟着列表滚走了，拉回来以后照样每一处都点得到。 */
  private fun dragBack() {
    drag()
    compose.onRoot().performTouchInput { swipe(Offset(width * .5f, height * .4f), Offset(width * .5f, height * .8f), 300) }
    settle()
  }

  private fun page(name: String, before: () -> Unit = {}, content: @Composable () -> Unit, vararg names: String) = shoot("hit-$name", false, { before(); check(*names) }, content)

  @Test @Config(qualifiers = Phone) fun homePhone() = page("home-phone", {}, { Root() }, "推荐", "动态", "热门", "直播")
  @Test @Config(qualifiers = Phone) fun homePhoneScrolled() = page("home-phone-down", ::dragBack, { Root() }, "推荐", "动态", "热门", "直播")
  @Test @Config(qualifiers = Tablet) fun homeTablet() = page("home-tablet", ::dragBack, { Root() }, "推荐", "动态", "热门", "直播")
  @Test @Config(qualifiers = Phone) fun roots() = page("roots", {}, { Root() }, "首页", "番剧", "我的")
  @Test @Config(qualifiers = Phone) fun messages() = page("messages", {}, { Root(Route.Messages) }, "私信", "回复和@", "收到的赞")
  @Test @Config(qualifiers = Phone) fun videoPhone() = page("video-phone", {}, { Root(video) }, "简介", "评论")
  @Test @Config(qualifiers = Tablet) fun videoTablet() = page("video-tablet", {}, { Root(video) }, "评论", "选集")
  @Test @Config(qualifiers = Tablet) fun bangumiTablet() = page("bangumi-tablet", {}, { Root(Route.Bangumi(100, 0, "深海来信", "")) }, "选集", "评论")
  @Test @Config(qualifiers = Phone) fun space() = page("space", {}, { Root(space) }, "投稿", "动态", "合集")
  @Test @Config(qualifiers = Phone) fun login() = page("login", {}, { Root(Route.Login) }, "扫码登录", "短信登录")
  @Test @Config(qualifiers = Tablet) fun live() = page("live", {}, { Root(Route.Live(1, "深夜修灯塔", "", "灯塔里的阿北")) }, "聊天", "榜单")
  @Test @Config(qualifiers = Tablet) fun bangumiSearch() = page("bangumi-search", {}, { Root(Route.BangumiSearch(com.biliss.core.bili.BangumiExploreCategory.entries.first())) }, "番剧", "国创", "电影")
  @Test @Config(qualifiers = Phone) fun channels() = page("channels", {
    compose.onAllNodes(hasText("番剧") or hasContentDescription("番剧")).onLast().performClick()
    settle()
    // 先把本期推荐往上推开。
    drag()
  }, { Root() }, "国创", "电影", "电视剧")
}
