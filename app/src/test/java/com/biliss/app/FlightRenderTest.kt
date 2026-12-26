package com.biliss.app

import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import com.biliss.core.navigation.videoPanel
import com.biliss.core.design.LocalOverlay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertTrue
import com.biliss.core.bili.SpaceDynamicVideo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SpaceDynamicImage
import com.biliss.core.bili.SpaceDynamicItem
import com.biliss.core.design.CoverCard
import com.biliss.core.design.CoverCardCorner
import com.biliss.core.navigation.FeedVideoRow
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.requireStack
import com.biliss.feature.dynamic.DynamicCard
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 卡片长成页面、再收回去的路上。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class FlightRenderTest : RenderTest() {
  private val dynamic = com.biliss.core.bili.SpaceDynamicItem("1", "今天把灯塔的旋转楼梯刷完了，一共一百四十二级。", 1766000000, 22, "灯塔里的阿北", "https://i0.hdslb.com/bfs/face/f0.jpg",
    images = List(3) { com.biliss.core.bili.SpaceDynamicImage("https://i0.hdslb.com/bfs/new_dyn/p$it.jpg", 800, 600) }, commentOid = 1, commentType = 17)

  @Test @Config(qualifiers = Tablet) fun 菜单进空间的头像和菜单各有自己的边界() {
    val card = FeedCard.fromJson(JSONObject(video(3))).copy(uploaderMid = 123L, uploaderName = "日落之前")
    lateinit var menuOwner: com.biliss.core.design.OverlayState
    shoot("menu-space", false, {
      settle()
      assertTrue("弹窗必须绑定原列表", menuOwner.samples(pages.rootScene))
      compose.onNodeWithText(card.title).assertDoesNotExist()
      compose.onNodeWithText(" 的空间").performTouchInput { click() }
      settle()
      val frame = checkNotNull(pages.top)
      assertTrue(frame.route is Route.Space)
      assertTrue("个人主页不可成为自己的玻璃来源", menuOwner.samples(pages.rootScene) && !menuOwner.samples(frame.scene))
      val menu = checkNotNull(frame.surface).bounds
      val avatar = checkNotNull(frame.origin).bounds
      assertTrue(menu.width > avatar.width)
      compose.onRoot().performTouchInput { swipe(Offset(width * .8f, 170f), Offset(width * .8f, 350f), 300) }
      settle()
      assertTrue("右栏滚动不应退出空间", pages.top === frame && frame.motion.wantsOpen)
      compose.onRoot().performTouchInput {
        down(Offset(width * .25f, 180f))
        moveBy(Offset(35f, 170f), 170)
      }
      step(16)
      assertTrue("左栏下拉应沿菜单路径收回", frame.pull.active && frame.surface?.bounds == menu)
      val target = androidx.compose.ui.geometry.Rect(150f, 180f, 230f, 260f)
      assertTrue(frame.artworkBounds(target) == com.biliss.core.motion.motionRect(avatar, target, frame.motion.value))
      compose.onRoot().performTouchInput { up() }
      val deadline = System.nanoTime() + 3_000_000_000L
      while (pages.frames.isNotEmpty() && System.nanoTime() < deadline) {
        step(16)
        Thread.sleep(16)
      }
      assertTrue(pages.frames.isEmpty())
      settle()
      compose.onNodeWithText(" 的空间").assertExists()
      assertTrue("返回应恢复原菜单取景", menuOwner.samples(pages.rootScene))
    }) {
      Stage {
        val overlay = LocalOverlay.current
        val stack = requireStack()
        LaunchedEffect(Unit) {
          menuOwner = overlay
          overlay.videoPanel(card, stack)
        }
      }
    }
  }

  @Test @Config(qualifiers = Phone) fun 动态详情收回同一张卡() = shoot("dynamic-return", false, {
    compose.onAllNodesWithText(dynamic.authorName).onFirst().performTouchInput { click(Offset(width * .8f, 30f)) }
    settle()
    val frame = checkNotNull(pages.top)
    assertTrue(frame.route is Route.Dynamic)
    val card = checkNotNull(frame.surface).bounds
    pages.back()
    step(96)
    assertTrue(frame.motion.value > 0f && frame.motion.value < 1f)
    assertTrue(frame.surface?.bounds == card)
    settle()
    assertTrue(pages.frames.isEmpty())
  }) {
    Stage { Box(Modifier.fillMaxSize().padding(top = 300.dp, start = 16.dp, end = 16.dp)) { DynamicCard(dynamic, "test") } }
  }

  @Test @Config(qualifiers = Phone) fun dynamicFlight() = fly("fly-dynamic", dynamic.authorName, tap = { click(Offset(width * .8f, 30f)) }, content = {
    Stage { Box(Modifier.fillMaxSize().padding(top = 300.dp, start = 16.dp, end = 16.dp)) { com.biliss.feature.dynamic.DynamicCard(dynamic, "test") } }
  })
  @Test @Config(qualifiers = Phone) fun 视频动态点击标题从封面起飞() = videoPost(false)
  @Test @Config(qualifiers = Upright) fun 视频动态有正文时也能从封面起飞() = videoPost(true)

  private fun videoPost(spoken: Boolean) {
    val card = FeedCard.fromJson(JSONObject(video(3)))
    val post = dynamic.copy(images = emptyList(), text = if (spoken) dynamic.text else "",
      video = SpaceDynamicVideo(card.aid, card.bvid, card.title, coverUrl = card.coverUrl))
    shoot("video-post-$spoken", false, {
      compose.onAllNodesWithText(card.title).onFirst().performTouchInput { click() }
      repeat(6) { step(48) }
      val frame = checkNotNull(pages.top)
      assertTrue(frame.route is Route.Video)
      val from = checkNotNull(frame.origin).bounds
      val cardBounds = checkNotNull(frame.surface).bounds
      assertTrue("标题必须在展开边界内", cardBounds.top < from.top)
      val to = from.translate(0f, -from.top)
      assertTrue(frame.artworkBounds(to).top in (to.top + .1f)..(from.top - .1f))
      val current = frame.motion.value
      pages.back()
      step(48)
      assertTrue(frame.motion.value < current)
      assertTrue(frame.surface != null)
      settle()
      assertTrue(pages.frames.isEmpty())
    }) {
      Stage {
        Box(Modifier.fillMaxSize().padding(top = 300.dp, start = 16.dp, end = 16.dp)) { DynamicCard(post, "test") }
      }
    }
  }

  @Test @Config(qualifiers = Phone) fun rowFlight() = fly("fly-row", titles[3], content = {
    Stage { Box(Modifier.fillMaxSize().padding(top = 420.dp, start = 16.dp, end = 16.dp)) {
      com.biliss.core.navigation.FeedVideoRow(com.biliss.core.bili.FeedCard.fromJson(org.json.JSONObject(video(3))), "test")
    } }
  })

  @Test @Config(qualifiers = Phone) fun folderFlight() = fly("fly-folder", "灯塔合集", content = {
    val folder = FavoriteFolder(7, "灯塔合集", 12)
    val cover = "https://i0.hdslb.com/bfs/archive/c3.jpg"
    Stage { Box(Modifier.fillMaxSize().padding(top = 420.dp, start = 16.dp, end = 220.dp)) {
      val stack = requireStack()
      CoverCard(cover, folder.title, "12 个内容", { stack.open(Route.Folder(folder, cover), "folder/7") }, anchors = cardAnchors("folder/7", CoverCardCorner, fullVideo = true))
    } }
  })

  @Test @Config(qualifiers = Tablet) fun 平板横屏换片后再次点击从预览打开() = checkPanel()
  @Test @Config(qualifiers = Upright) fun 平板竖屏换片后再次点击从预览打开() = checkPanel()

  private fun checkPanel() {
    val route = Route.Folder(FavoriteFolder(7, "灯塔合集", 20), video.card.coverUrl)
    shoot("folder-preview", false, {
      compose.onNodeWithText("灯塔合集").performTouchInput { click() }
      settle()
      val folder = checkNotNull(pages.top)
      val home = checkNotNull(folder.origin).bounds
      compose.onNodeWithContentDescription("下一个").assertExists()
      compose.onNodeWithContentDescription("上一个").assertExists()
      for (i in listOf(0, 1, 1)) {
        compose.onAllNodesWithText(titles[i]).onFirst().performTouchInput { click() }
        step(96)
        if (i == 0) assertTrue(pages.top?.route == route)
      }
      val page = checkNotNull(pages.top)
      val opened = page.route as Route.Video
      assertTrue("打开的视频编号为 ${opened.card.aid}", opened.card.aid == 101L)
      val source = checkNotNull(page.origin).bounds
      assertTrue(source.center.x < compose.onRoot().fetchSemanticsNode().boundsInRoot.center.x)
      assertTrue(page.returnKey != null && page.returnKey == page.sourceKey)
      settle()
      pages.back()
      step(96)
      assertTrue(page.origin?.bounds == source)
      settle()
      assertTrue(pages.top === folder)
      compose.onRoot().performTouchInput { click(source.center) }
      step(96)
      assertTrue("直接点击预览也应打开播放页", pages.top?.route is Route.Video)
      settle()
      pages.back()
      settle()
      compose.onAllNodesWithText(titles[2]).onFirst().performTouchInput { click() }
      step(96)
      compose.onRoot().performTouchInput {
        swipe(source.center, Offset(source.center.x, height * .85f), 320)
      }
      step(32)
      assertTrue("换片后从预览下拉必须进入返回动画", folder.pull.active && !folder.motion.wantsOpen)
      assertTrue(folder.origin?.bounds == home)
      // 松手弹簧取 System.nanoTime，推进虚拟帧时钟不能代替真实时间。
      val deadline = System.nanoTime() + 3_000_000_000L
      while (pages.frames.isNotEmpty() && System.nanoTime() < deadline) {
        step(16)
        Thread.sleep(16)
      }
      assertTrue("返回后还留着 " + pages.frames.map { "${it.route.javaClass.simpleName} ${it.motion.phase} ${it.motion.value} ${it.motion.wantsOpen}" }, pages.frames.isEmpty())
    }) {
      Stage {
        val stack = requireStack()
        Box(Modifier.width(230.dp).padding(top = 150.dp)) {
          CoverCard(route.coverUrl, route.folder.title, "20 个内容", { stack.open(route, "folder/7") },
            anchors = cardAnchors("folder/7", CoverCardCorner, fullVideo = true))
        }
      }
    }
  }
}
