package com.biliss.app

import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.geometry.Offset
import com.biliss.core.motion.MotionPhase
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.biliss.core.design.CardPart
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.biliss.core.navigation.Route
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 从首页点开视频、再返回的路上。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class HomeFlightRenderTest : RenderTest() {
  @Test @Config(qualifiers = Phone) fun 评论风控只发出一次请求() {
    val paths = mutableListOf<String>()
    commentReply = { path ->
      paths.add(path)
      """{"code":-412,"message":"request was banned"}"""
    }
    shoot("comment-blocked", false, {
      val result = runCatching {
        com.biliss.core.bili.BiliCommentApi.getComments(100)
      }
      assertTrue("评论风控响应异常，共收到 ${paths.size} 次请求，异常类型 ${result.exceptionOrNull()?.javaClass?.simpleName}", (result.exceptionOrNull() as? com.biliss.core.bili.CommentException)?.code == -412)
      assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("接口 -412"))
      assertTrue(paths == listOf("/x/v2/reply"))
    }) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier) }
  }

  @Test @Config(qualifiers = Tablet) fun cardFlight() = fly("fly-card", titles[3])
  @Test @Config(qualifiers = Tablet) fun featureFlight() = fly("fly-feature", titles[0])
  @Test @Config(qualifiers = Phone) fun phoneFlight() = fly("fly-phone", titles[1], dark = true)
  @Test @Config(qualifiers = Phone) fun featurePhoneFlight() = fly("fly-featurephone", titles[0])

  @Test @Config(qualifiers = Tablet) fun 同屏大卡和普通卡统一展开() = checkCards(listOf(0, 1, 2, 3))
  @Test @Config(qualifiers = Phone) fun 手机同屏卡片统一展开() = checkCards(listOf(0, 1, 2), phone = true)

  // 手动时钟只推进布局。录制一次绘制指令，检查两个文字图层实际尺寸，不导出图像。
  private fun drawFrame() {
    compose.activityRule.scenario.onActivity {
      val view = it.window.decorView
      val node = android.graphics.RenderNode("card")
      view.draw(node.beginRecording(view.width, view.height))
      node.endRecording()
      node.discardDisplayList()
    }
  }

  @Test @Config(qualifiers = Tablet) fun 视频下拉恢复自由跟手并在松手后归位() = shoot("video-pull", false, {
    compose.onAllNodesWithText(titles[3]).onFirst().performTouchInput { click() }
    settle()
    val page = checkNotNull(pages.top)
    val source = checkNotNull(page.surface).bounds
    compose.onRoot().performTouchInput { swipe(Offset(width * .33f, 100f), Offset(width * .33f, 274f), 300) }
    step(16)
    assertTrue("下拉未启动返回", page.motion.phase == MotionPhase.MOVING && !page.motion.wantsOpen)
    assertTrue("视频详情应自由跟手", page.pull.active && page.pull.released && page.pull.displacement.y > 100f)
    assertTrue("落点仍是来源卡片", page.surface?.bounds == source)
    val target = androidx.compose.ui.geometry.Rect(0f, 0f, 640f, 360f)
    assertTrue("松手后从手指位置收回", page.artworkBounds(target).top > target.top)
    val deadline = System.nanoTime() + 3_000_000_000L
    while (pages.frames.isNotEmpty() && System.nanoTime() < deadline) {
      step(16)
      Thread.sleep(16)
    }
    assertTrue(pages.frames.isEmpty())
  }) { Root() }

  @Test @Config(qualifiers = Tablet) fun 普通网格进入并在简介滚远后接回标题() = shoot("grid-return", false, {
    // 四列时前五张属于顶部组合区，从下面第一排的封面点开。
    val root = compose.onRoot()
    root.performTouchInput { click(Offset(width * .12f, height * .83f)) }
    step(256)
    drawFrame()
    val page = checkNotNull(pages.top)
    assertTrue(page.sourceKey?.contains("/recommend/") == true)
    assertTrue(page.hasCardGradient() && page.hasRecordedPair(CardPart.TITLE))
    settle()
    root.performTouchInput { swipe(Offset(width * .37f, height * .96f), Offset(width * .37f, height * .15f), 320) }
    settle()
    drawFrame()
    assertTrue(!page.shares(CardPart.TITLE))
    pages.back()
    repeat(6) { step(48) }
    drawFrame()
    assertTrue(page.motion.phase == MotionPhase.MOVING && !page.motion.wantsOpen)
    assertTrue(page.hasRecordedPair(CardPart.TITLE) && page.hasRecordedPair(CardPart.NAME))
    settle()
    assertTrue(pages.frames.isEmpty())
  }) { Root() }

  @Test @Config(qualifiers = Upright) fun 竖屏平板普通卡片和大卡片() = checkCards(listOf(0, 1))

  @Test @Config(qualifiers = Phone) fun 收藏夹退出后首页整卡和标题仍可往返() =
    checkCards(listOf(1, 0, 2), phone = true, afterFolder = true)

  @Test @Config(qualifiers = Tablet) fun 平板收藏夹预览进播放再回首页() =
    checkCards(listOf(0, 3, 1), afterFolder = true)

  private fun checkCards(indices: List<Int>, phone: Boolean = false, afterFolder: Boolean = false) = shoot("card-boundaries", false, {
    if (afterFolder) {
      signIn()
      compose.onNodeWithContentDescription("我的").performTouchInput { click() }
      settle()
      compose.onNodeWithText("灯塔合集").performTouchInput { click() }
      settle()
      val folder = checkNotNull(pages.top)
      assertTrue(folder.route is Route.Folder)
      // 首页也有同名视频，选栈顶收藏夹里的那一行。平板首次点击仅预览。
      repeat(if (phone) 1 else 2) {
        compose.onAllNodesWithText(titles[1]).onLast().performTouchInput { click() }
        settle()
      }
      assertTrue("没有进入收藏夹播放页", pages.top?.route is Route.Video)
      pages.back()
      settle()
      assertTrue(pages.top === folder)
      pages.back()
      settle()
      assertTrue(pages.frames.isEmpty())
      compose.onNodeWithContentDescription("首页").performTouchInput { click() }
      settle()
    }
    for (i in indices) {
      compose.onAllNodesWithText(titles[i]).onFirst().performTouchInput { click() }
      repeat(6) { step(48) }
      val page = checkNotNull(pages.top)
      drawFrame()
      val cover = checkNotNull(page.origin) { "第 $i 张失去封面，来源 "+page.sourceKey+"，整卡 "+page.surface }.bounds
      val card = checkNotNull(page.surface).bounds
      if (i > 0) {
        val expected = if (phone) 4f / 3f else 16f / 9f
        assertTrue("封面窗口比例错误", kotlin.math.abs(cover.width / cover.height - expected) < .02f)
      }
      assertTrue("第 $i 张卡片没有渐变", page.hasCardGradient())
      assertTrue("第 $i 张卡片没有名字交接", page.shares(CardPart.NAME))
      assertTrue("第 $i 张卡片名字图层没有内容", page.hasRecordedPair(CardPart.NAME))
      assertTrue("第 $i 张卡片没有标题交接", page.shares(CardPart.TITLE) && page.hasRecordedPair(CardPart.TITLE))
      assertTrue("第 $i 张卡片没有整体展开", card.height > cover.height || i == 0)
      settle()
      pages.back()
      step(96)
      drawFrame()
      assertTrue(page.surface != null && page.shares(CardPart.TITLE) && page.hasRecordedPair(CardPart.NAME))
      settle()
    }
  }) { Root() }
}
