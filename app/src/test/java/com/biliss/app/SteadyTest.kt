package com.biliss.app

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.navigation.Route
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 八层都记得住位置；几处容易闪的动画逐帧看。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class SteadyTest : RenderTest() {
  /** 开满八层，每层都往下滚一段；一层层退回来，画面要和离开时一样。 */
  @Test @Config(qualifiers = Phone) fun eightDeep() = shoot("return-deep", false, {
    val left = ArrayList<Glance>()
    fun scroll(by: Float) {
      compose.onRoot().performTouchInput { swipe(Offset(width * .5f, height * .85f), Offset(width * .5f, height * .85f - by), 300) }
      settle()
    }
    calm()
    scroll(400f)
    left += calm()
    repeat(8) { depth ->
      compose.activityRule.scenario.onActivity { pages.openPlain(listOf(space, Route.History, video, Route.Settings)[depth % 4]) }
      settle()
      scroll(160f + depth * 40f)
      if (depth < 7) left += calm()
    }
    assertTrue("应该有八层", pages.frames.size == 8)
    left.reversed().forEachIndexed { back, seen ->
      compose.activityRule.scenario.onActivity { pages.back() }
      val now = calm()
      val off = seen.differs(now)
      save("deep-$back")
      if (off >= .02f) {
        // 按画面高度分成十段，区分控件或图片变化与整列滚动偏移。
        val bands = seen.light.indices.filter { kotlin.math.abs(seen.light[it] - now.light[it]) > 24 }
          .groupingBy { (it / seen.width) * 10 / seen.height }.eachCount()
        println("第 ${7 - back} 层各段亮度变化像素数 $bands")
      }
      assertTrue("退回第 ${8 - back - 1} 层时位置变了 ${off * 100}%", off < .02f)
    }
    assertTrue(pages.frames.isEmpty())
  }) { Root() }

  /** 只看右端的发送按钮；左边的图标跟着输入框移动，本来就在变。 */
  @Test @Config(qualifiers = Phone) fun danmakuButton() = shoot("return-danmaku", false, {
    signIn()
    calm()
    tapPlayer()
    compose.onNodeWithText("发弹幕").performClick()
    val opening = film(26)
    compose.onNode(hasSetTextAction()).performTextInput("前方高能")
    settle()
    compose.onNodeWithContentDescription("发送弹幕").performClick()
    val sending = film(26)
    listOf("展开" to opening, "发送" to sending).forEach { (name, frames) -> blink(frames, .85f).let { assertTrue("${name}时发送按钮闪了一下 ${it * 100}%", it < .0002f) } }
  }) { Root(video) }

  @Test @Config(qualifiers = Tablet) fun indexPage() = shoot("return-index", false, {
    calm()
    compose.onAllNodesWithText("国创").onLast().performClick()
    val frames = film(40)
    flash(frames).let { assertTrue("切换分类闪了一下 ${it * 100}%", it < .04f) }
  }) { Root(Route.BangumiSearch(BangumiExploreCategory.entries.first())) }

  /** 搜索展开、收起时后面不压暗：菜单够不着的下半屏从头到尾一点不变。 */
  @Test @Config(qualifiers = Phone) fun lens() = shoot("return-lens", false, {
    val before = calm()
    fun untouched(name: String, frames: List<Glance>) = frames.forEachIndexed { at, now -> below(before, now, .6f).let { assertTrue("${name}第 $at 帧后面的画面变了 ${it * 100}%", it == 0f) } }
    compose.onAllNodesWithContentDescription("搜索").onLast().performClick()
    untouched("搜索展开", film(40))
    settle()
    compose.activityRule.scenario.onActivity { pages.back() }
    untouched("搜索收起", film(40))
  }) { Root() }
}
