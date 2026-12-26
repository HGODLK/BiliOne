package com.biliss.app

import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.navigation.Route
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 返回以后：什么都不留下，什么都不跳。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ReturnTest : RenderTest() {
  private val every by lazy {
    listOf(video, space, Route.Folder(com.biliss.core.bili.FavoriteFolder(7, "灯塔合集", 20), "https://i0.hdslb.com/bfs/archive/c4.jpg"), Route.Dynamic(SpaceDynamicItem("1", "灯亮了", 1766000000, 22, "灯塔里的阿北", "https://i0.hdslb.com/bfs/face/f0.jpg", commentOid = 1, commentType = 17)),
      Route.Live(1, "深夜修灯塔", "https://i0.hdslb.com/bfs/archive/c2.jpg", "灯塔里的阿北"), Route.Bangumi(100, 0, "深海来信", "https://i0.hdslb.com/bfs/bangumi/poster0.jpg"),
      Route.BangumiSearch(BangumiExploreCategory.entries.first()), Route.Messages, Route.Chat(3, "官方小助手", "https://i0.hdslb.com/bfs/face/m2.jpg"), Route.Article(ArticleItem(1, "灯塔日记")),
      Route.Login, Route.History, Route.WatchLater, Route.Following, Route.Offline, Route.Settings)
  }

  private fun allPages(state: Network) = shoot("return-${state.name}", false, {
    network = state
    val before = calm()
    every.forEach { route ->
      compose.activityRule.scenario.onActivity { pages.openPlain(route) }
      if (state == Network.SLOW) repeat(8) { step(150) } else settle()
      val name = route.toString().substringBefore('(').substringAfterLast('.')
      assertTrue("$name 没有打开", pages.frames.size == 1)
      save("return-${state.name}-$name")
      leave("$name（${state.name}）")
      val rest = before.differs(calm())
      assertTrue("$name（${state.name}）返回后还留着东西 ${rest * 100}%", rest < .004f)
    }
  }) { Root() }

  @Test @Config(qualifiers = Phone) fun full() = allPages(Network.FULL)
  @Test @Config(qualifiers = Phone) fun empty() = allPages(Network.EMPTY)
  @Test @Config(qualifiers = Phone) fun broken() = allPages(Network.BROKEN)
  @Test @Config(qualifiers = Tablet) fun slow() = allPages(Network.SLOW)
}
