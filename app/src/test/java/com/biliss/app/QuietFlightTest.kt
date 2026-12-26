package com.biliss.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.motion.MotionPhase
import com.biliss.core.design.CoverCard
import com.biliss.core.design.CoverCardCorner
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 展开的路上只许平移、缩放、裁剪、透明度：不挂正文、不写数据；落地那一刻画面接得上。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class QuietFlightTest : RenderTest() {
  private fun texts(): Set<String> {
    val found = HashSet<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { found += it.text }
      node.children.forEach(::walk)
    }
    walk(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return found
  }

  private fun quiet(tag: String, title: String, content: @androidx.compose.runtime.Composable () -> Unit) = shoot(tag, false, {
    calm()
    compose.onAllNodesWithText(title).onFirst().performTouchInput { click() }
    var guard = 0
    while (pages.frames.lastOrNull()?.motion?.phase != MotionPhase.MOVING && guard++ < 20) step(16)
    step(16)
    val start = texts()
    var last = glance()
    var frames = 0
    while (pages.frames.last().motion.phase == MotionPhase.MOVING && frames < 80) {
      assertEquals("第 $frames 帧多出来的内容", emptySet<String>(), texts() - start)
      last = glance()
      // 给网络和图片一点真实时间，要是没扣住就会在路上冒出来。
      Thread.sleep(4)
      step(16)
      frames++
    }
    assertTrue("动画没有走起来", frames > 12)
    last.differs(glance()).let { assertTrue("落地那一刻跳了 ${it * 100}%", it < .004f) }
    settle()
    assertTrue("停稳以后内容要出来", (texts() - start).isNotEmpty())
  }, content)

  @Test @Config(qualifiers = Phone) fun videoPhone() = quiet("quiet-video", titles[3]) { Root() }
  @Test @Config(qualifiers = Tablet) fun videoTablet() = quiet("quiet-video-wide", titles[3]) { Root() }
  @Test @Config(qualifiers = Phone) fun folder() = quiet("quiet-folder", "灯塔合集") {
    val folder = FavoriteFolder(7, "灯塔合集", 12)
    val cover = "https://i0.hdslb.com/bfs/archive/c3.jpg"
    Stage { Box(Modifier.fillMaxSize().padding(top = 420.dp, start = 16.dp, end = 220.dp)) {
      val stack = requireStack()
      CoverCard(cover, folder.title, "12 个内容", { stack.open(Route.Folder(folder, cover), "folder/7") }, anchors = cardAnchors("folder/7", CoverCardCorner, fullVideo = true))
    } }
  }
}
