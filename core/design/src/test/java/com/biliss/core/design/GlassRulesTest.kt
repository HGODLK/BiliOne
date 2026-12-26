package com.biliss.core.design

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassRulesTest {
  /** 这些文件里的玻璃自己不是一页：摆在正文里滚动、自己就是一层弹窗，或者由外面的页面放进了 over。 */
  private val exempt = setOf(
    "ComponentsPage.kt", // 组件展示页，摆在正文里滚动
    "Episodes.kt", // 季选择，跟着选集一起滚
    "SeriesHeader.kt", // 追番、短评，跟着资料一起滚
    "SpaceHeader.kt", "SpaceMenu.kt", // SpacePage 摆它们
    "SearchGlass.kt", // 搜索那块玻璃自己会长大
    "ControllerRoot.kt", "Stage.kt", // 控制器模式是另一套界面
    "BottomNavigationCapsule.kt", "PrimaryPageHeader.kt", // 主页面，RootShell 摆它们
    "LiveInput.kt", "LivePageBody.kt", // 聊天栏上下各占一格，不压在内容上
    "CommentComposer.kt", // CommentPane 摆它
  )

  private fun sources(vararg dirs: String): List<File> {
    val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    return dirs.flatMap { dir -> File(root, dir).walkTopDown().onEnter { it.name != "build" }.filter { it.extension == "kt" && "main" in it.invariantSeparatorsPath.split('/') } }
  }

  @Test fun 压在内容上的玻璃跟着自己那页走() {
    val glass = Regex("""\.glass\(|\bGlassTabs\(|\bGlassIconButton\(""")
    val home = listOf("GlassScene(", "PageScaffold(", "UnderTabs(")
    val missing = sources("feature", "app").filter { file -> file.readText().let { text -> glass.containsMatchIn(text) && home.none { it in text } } }.map { it.name }.filter { it !in exempt }
    assertEquals("压在内容上的玻璃写进那一页 GlassScene 的 over，不是的写进上面的名单", emptyList<String>(), missing)
  }

  @Test fun 没有第二层悬浮() {
    val left = sources("core", "feature", "app").filter { Regex("""\bFloating\(|\bEdge\.(START|END|TOP|BOTTOM)""").containsMatchIn(it.readText()) }.map { it.name }
    assertEquals("最上层只有底部胶囊和返回键", emptyList<String>(), left)
  }

  @Test fun 跨着几页点标签只路过眼前和目标() {
    val ahead = paneOrder((0..5).toList(), 0f, 4)
    assertEquals("目标就在眼前这页旁边", 1, ahead.indexOf(4) - ahead.indexOf(0))
    assertEquals((0..5).toList(), ahead.sorted())
    val back = paneOrder((0..5).toList(), 5f, 1)
    assertEquals("往回也只隔一格", 1, back.indexOf(5) - back.indexOf(1))
    assertEquals((0..5).toList(), back.sorted())
  }

  @Test fun 标签看得全就不滚看不全才露出下一个() {
    assertNull(tabScroll(Rect(100f, 0f, 180f, 40f), 2, 9, 0, 400, 600, 30f, 0f))
    assertEquals(110, tabScroll(Rect(400f, 0f, 480f, 40f), 4, 9, 0, 400, 600, 30f, 0f))
    assertEquals("第一个滚到头", 0, tabScroll(Rect(0f, 0f, 80f, 40f), 0, 9, 200, 400, 600, 30f, 0f))
    assertEquals("最后一个滚到底", 600, tabScroll(Rect(900f, 0f, 990f, 40f), 9, 9, 200, 400, 600, 30f, 0f))
  }

  @Test fun 键盘升过再落才算收起() {
    val watch = KeyboardWatch()
    assertNull("一开始就没有键盘", watch.moved(false, false))
    assertNull(watch.moved(true, false))
    assertNull("开着表情面板落下去的不算", watch.moved(false, true))
    assertNull(watch.moved(true, false))
    assertEquals(false, watch.moved(false, false))
    assertEquals("没落稳又弹回来", true, watch.moved(true, false))
  }

  @Test fun 大图遮罩浅色能放深字深色能放白字() {
    listOf(Color.Red, Color.Blue, Color.Black, Color.White, Color.Yellow, Color(.2f, .1f, .4f)).forEach {
      assertTrue("$it", sheetColor(it, false).luminance() >= .36f)
      assertTrue("$it", sheetColor(it, true).luminance() <= .08f)
    }
    assertEquals("本来就够亮的一点不改", Color.Yellow, sheetColor(Color.Yellow, false))
  }

  @Test fun 手机截图不当超长图() {
    assertFalse(ViewerImage("", 1080, 2400).long)
    assertFalse(ViewerImage("", 1290, 2796).long)
    assertTrue(ViewerImage("", 1000, 2600).long)
    assertFalse("不知道大小", ViewerImage("").long)
  }

  @Test fun 看大图先整张放进屏幕超长的铺满宽度() {
    val phone = Size(1000f, 2000f)
    val wide = restRect(phone, 2f, false, 5000f)
    assertEquals(1000f, wide.width, .5f)
    assertEquals(500f, wide.height, .5f)
    assertEquals(phone.width / 2, wide.center.x, .5f)
    assertEquals(phone.height / 2, wide.center.y, .5f)
    val long = restRect(phone, .1f, true, 5000f)
    assertEquals(0f, long.top, .5f)
    assertTrue(long.height > phone.height)
  }
}
