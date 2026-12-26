package com.biliss.app

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 收藏夹的平板布局，以及评论框就地展开。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class FolderRenderTest : RenderTest() {
  private val folder = Route.Folder(FavoriteFolder(7, "灯塔合集", 20), "https://i0.hdslb.com/bfs/archive/c9.jpg")

  @Test @Config(qualifiers = Tablet) fun wide() = shoot("folder-end", false, {
    save("folder-rest")
    // 首页也有同名视频。点最上层的收藏夹卡片，并核对左侧正在看的标题。
    val videos = compose.onAllNodes(hasText(titles[1]))
    videos.onLast().performClick()
    settle()
    assertEquals("首次点击只在收藏夹预览", folder, pages.top?.route)
    compose.onNode(hasText("正在看  " + titles[1])).assertExists()
    videos.onLast().performClick()
    settle()
    assertEquals(2, pages.frames.size)
    assertEquals(101L, (pages.top?.route as Route.Video).card.aid)
    compose.activityRule.scenario.onActivity { pages.back() }
    repeat(8) { step(48); save("folder-return$it") }
    settle()
    save("folder-returned")
    assertEquals("应该回到收藏夹", 1, pages.frames.size)
    compose.onAllNodes(hasContentDescription("搜索")).onLast().performClick()
    settle()
    save("folder-search")
    compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    settle()
    compose.onNodeWithContentDescription("返回").performClick()
    repeat(8) { step(48); save("folder-leave$it") }
    settle()
    assertTrue("没有离开收藏夹", pages.frames.isEmpty())
  }) { Root(folder) }

  @Test @Config(qualifiers = Upright) fun upright() = shoot("folder-upright", true) { Root(folder) }

  private fun comment(tag: String) = shoot("comment-$tag-closed", false, {
    signIn()
    if (tag == "phone") { compose.onAllNodes(hasText("评论", substring = true)).onFirst().performClick(); settle() }
    compose.onAllNodes(hasText("说点什么吧")).onLast().performClick()
    repeat(5) { step(48); save("comment-$tag$it") }
    settle()
    compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("灯亮起来的那一刻")
    settle()
    save("comment-$tag-open")
    compose.onNodeWithContentDescription("表情").performClick()
    settle()
    save("comment-$tag-emote")
    compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertEquals("返回应该只收起输入框", 1, pages.frames.size)
    compose.onAllNodes(hasText("灯亮起来的那一刻")).onLast().assertExists("草稿没留住")
  }) { Root(video) }

  @Test @Config(qualifiers = Tablet) fun commentTablet() = comment("tablet")
  @Test @Config(qualifiers = Phone) fun commentPhone() = comment("phone")
}
