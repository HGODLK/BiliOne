package com.biliss.core.navigation

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Rect
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionPhase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageStackTest {
  /** 有封面要飞的页面。 */
  private object Cover : CoverRoute
  private object Parts : PartsRoute

  private class Harness(scope: CoroutineScope, private val clock: BroadcastFrameClock) {
    val stack = PageStack<Any>(CoroutineScope(scope.coroutineContext + clock))
    private var frame = 0L

    suspend fun pump(count: Int = 60) = repeat(count) {
      yield()
      clock.sendFrame(frame++ * 16_000_000L)
      yield()
    }

    /** [landing] 模拟页面里摆着共享封面的落点。 */
    suspend fun openAndSettle(route: Any, source: String? = null, landing: Boolean = source != null) {
      stack.open(route, source)
      if (landing) stack.top!!.landings = 1
      pump()
    }
  }

  private fun test(block: suspend Harness.() -> Unit) = runBlocking {
    Harness(this, BroadcastFrameClock()).block()
    coroutineContext.cancelChildren()
  }

  @Test fun 等待播放帧期间保持原位置拿到后才缩回() = test {
    openAndSettle(Cover, "video")
    val frame = stack.top!!
    val ready = CompletableDeferred<Unit>()
    var closing = false
    frame.prepareReturn = { ready.await() }
    frame.onClosing = { closing = true }
    stack.back()
    pump(5)
    assertFalse(closing)
    assertEquals(1f, frame.motion.value, 0f)
    ready.complete(Unit)
    pump()
    assertTrue(closing)
    assertNull(stack.top)
  }

  @Test fun 直接返回先交接画面再开始收回() = test {
    stack.sources["video"] = MotionAnchor(Rect(16f, 80f, 220f, 182f))
    openAndSettle(Cover, "video")
    val frame = stack.top!!
    var called = 0
    frame.onClosing = {
      assertEquals(MotionPhase.SHOWN, frame.motion.phase)
      assertEquals(1f, frame.motion.value, 0f)
      called++
    }
    stack.back()
    assertEquals(1, called)
    pump()
    assertNull(stack.top)
    assertEquals(1, called)
  }

  @Test fun 只有紧邻卡片的来源页提起玻璃() = test {
    openAndSettle("首页")
    val parent = stack.top!!
    stack.open(Parts, null)
    pump(3)
    assertNull(stack.cardAbove(null))
    assertEquals(stack.top, stack.cardAbove(parent))
    pump()
    assertNull(stack.cardAbove(parent))
    stack.back()
    pump(3)
    assertEquals(stack.top, stack.cardAbove(parent))
    pump()
    assertNull(stack.cardAbove(parent))
  }

  @Test fun 打开后完整展示返回后出栈() = test {
    openAndSettle("a")
    assertEquals(MotionPhase.SHOWN, stack.top?.motion?.phase)
    assertTrue(stack.back())
    pump()
    assertTrue(stack.frames.isEmpty())
    assertFalse(stack.back())
  }

  @Test fun 滚过的页面先回到顶部再缩回() = test {
    stack.cards["k"] = CardOrigin { card(0f) }
    openAndSettle(Parts, "k", landing = false)
    val gate = CompletableDeferred<Unit>()
    stack.top!!.rewind = { { gate.await() } }
    stack.back()
    // 悬浮组件从按下返回那一刻就开始退场，页面等滚完再缩。
    assertTrue(stack.top!!.leaving)
    pump(2)
    assertTrue(stack.top!!.motion.wantsOpen)
    gate.complete(Unit)
    pump()
    assertTrue(stack.frames.isEmpty())
  }

  @Test fun 滚回顶部途中再按返回就直接缩() = test {
    stack.cards["k"] = CardOrigin { card(0f) }
    openAndSettle(Parts, "k", landing = false)
    stack.top!!.rewind = { { CompletableDeferred<Unit>().await() } }
    stack.back()
    stack.back()
    assertFalse(stack.top!!.motion.wantsOpen)
  }

  @Test fun 来源不在屏幕上时不滚动直接淡出() = test {
    openAndSettle("a")
    var asked = false
    stack.top!!.rewind = { { asked = true } }
    stack.back()
    assertFalse(stack.top!!.motion.wantsOpen)
    pump()
    assertFalse(asked)
  }

  @Test fun 展开途中的连点不会叠层() = test {
    stack.open("a", null)
    pump(3)
    stack.open("a", null)
    assertEquals(1, stack.frames.size)
  }

  @Test fun 展开途中返回从当前位置反向() = test {
    stack.open("a", null)
    pump(10)
    val before = stack.top!!.motion.value
    assertTrue(before > 0f && before < 1f)
    stack.back()
    assertEquals(before, stack.top!!.motion.value, .001f)
    pump()
    assertTrue(stack.frames.isEmpty())
  }

  @Test fun 关闭途中可以立刻打开下一页且旧页照常出栈() = test {
    openAndSettle("a")
    stack.back()
    pump(4)
    stack.open("b", null)
    assertEquals(listOf("a", "b"), stack.frames.map { it.route })
    pump()
    assertEquals(listOf("b"), stack.frames.map { it.route })
  }

  @Test fun 超过八层淘汰最底层() = test {
    repeat(10) { openAndSettle("p$it") }
    assertEquals(8, stack.frames.size)
    assertEquals("p2", stack.frames.first().route)
  }

  @Test fun 返回时使用来源的最新位置() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    openAndSettle(Cover, "k")
    stack.sources["k"] = MotionAnchor(Rect(0f, 50f, 10f, 60f))
    stack.back()
    assertEquals(50f, stack.top!!.origin!!.bounds.top, 0f)
  }

  @Test fun 来源已滚出屏幕时返回不飞向旧位置() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    openAndSettle(Cover, "k")
    assertNotNull(stack.top!!.origin)
    stack.sources.remove("k")
    stack.back()
    assertNull(stack.top!!.origin)
  }

  @Test fun 页内动作优先于出栈() = test {
    openAndSettle("a")
    var fullscreen = true
    stack.top!!.interceptBack = { fullscreen.also { fullscreen = false } }
    stack.back()
    assertTrue(stack.top!!.motion.wantsOpen)
    stack.back()
    assertFalse(stack.top!!.motion.wantsOpen)
  }

  @Test fun 只组合栈顶和它下面一层() = test {
    repeat(4) { openAndSettle("p$it") }
    assertEquals(listOf(false, false, true, true), stack.frames.map(stack::shouldCompose))
  }

  @Test fun 页面没有封面落点时整页淡入不隐藏来源() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    openAndSettle(Cover, "k", landing = false)
    assertNull(stack.top!!.origin)
  }

  @Test fun 封面滚出组合后返回改为淡出() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    openAndSettle(Cover, "k")
    stack.top!!.landings = 0
    stack.back()
    assertNull(stack.top!!.origin)
  }

  private fun card(top: Float) = CardFlight(MotionAnchor(Rect(0f, top, 100f, top + 80f)), null, null, emptyMap())

  @Test fun 整张卡片不需要封面落点也能展开和收回() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    var top = 0f
    stack.cards["k"] = CardOrigin { card(top) }
    openAndSettle(Parts, "k", landing = false)
    assertEquals(Rect(0f, 0f, 100f, 80f), stack.top!!.surface!!.bounds)
    // 页面里没有封面的位置：封面留在卡片上，不单独飞。
    assertNull(stack.top!!.origin)
    top = 50f
    stack.back()
    assertEquals(50f, stack.top!!.surface!!.bounds.top, 0f)
  }

  @Test fun 卡片滚出屏幕后返回改为淡出() = test {
    var visible = true
    stack.cards["k"] = CardOrigin { if (visible) card(0f) else null }
    openAndSettle(Parts, "k", landing = false)
    visible = false
    stack.back()
    assertNull(stack.top!!.surface)
  }

  @Test fun 完全收回以后才轮到列表排序() = test {
    openAndSettle("a", "0/mine/1", landing = false)
    stack.back()
    pump(3)
    assertFalse(stack.hasReturned("0/mine/"))
    pump()
    assertTrue(stack.hasReturned("0/mine/"))
    assertFalse(stack.hasReturned("0/history/"))
    assertEquals(listOf("1"), stack.takeReturned("0/mine/"))
    assertFalse(stack.hasReturned("0/mine/"))
  }

  @Test fun 没展开完就退回去的不参与排序() = test {
    stack.open("a", "0/mine/1")
    pump(8)
    stack.back()
    pump()
    assertTrue(stack.frames.isEmpty())
    assertFalse(stack.hasReturned("0/mine/"))
  }

  @Test fun 我的五个入口下拉按整页跟手并回到入口() = test {
    val source = Rect(16f, 80f, 220f, 182f)
    val full = Rect(0f, 0f, 400f, 800f)
    for (route in listOf(Route.History, Route.WatchLater, Route.Messages, Route.Following, Route.Offline)) {
      stack.sources["entry"] = MotionAnchor(source)
      openAndSettle(route, "entry", landing = false)
      val frame = stack.top!!
      assertTrue(frame.motion.beginDrag())
      frame.pull.begin()
      frame.pull.displacement = androidx.compose.ui.geometry.Offset(12f, 100f)
      frame.motion.dragTo(.8f)
      assertTrue(frame.pullingSurface)
      assertFalse(frame.pullingArtwork)
      val held = frame.artworkBounds(full)
      assertEquals(500f, held.center.y, .01f)
      frame.pull.releaseProgress = frame.motion.value
      frame.pull.released = true
      stack.close(frame)
      pump()
      assertEquals(source, frame.artworkBounds(full))
      assertNull(stack.top)
    }
  }

  @Test fun 私信会话从整行打开而个人主页保留头像() = test {
    stack.sources["row"] = MotionAnchor(Rect(0f, 0f, 300f, 64f))
    openAndSettle(Route.Chat(1L, "测试", "", fromSession = true), "row", landing = false)
    assertEquals(PageKind.SURFACE, stack.top!!.kind)
    assertNull(stack.top!!.picture)
    openAndSettle(Route.Chat(2L, "测试", ""), "row")
    assertEquals(PageKind.COVER, stack.top!!.kind)
  }

  @Test fun 设置这类页面从按钮的位置长开() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 48f, 48f))
    openAndSettle("a", "k", landing = false)
    assertEquals(48f, stack.top!!.surface!!.bounds.width, 0f)
  }

  @Test fun 登记整卡后准备期仍然保留遮罩过渡() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 100f, 50f))
    stack.cards["k"] = CardOrigin { card(0f) }
    stack.transition.worded["k"] = 1
    stack.open(Cover, "k")
    val frame = stack.top!!
    frame.landings = 1
    pump(4)
    assertEquals(0f, frame.motion.value, 0f)
    val alpha = stack.transition.alphaFor("k")
    assertTrue(alpha > 0f && alpha < 1f)
    pump()
    assertEquals(0f, stack.transition.alphaFor("k"), 0f)
    stack.back()
    pump(80)
    assertEquals(1f, stack.transition.alphaFor("k"), 0f)
  }

  @Test fun 点开封面前字先淡掉落稳以后再显出() = test {
    stack.sources["k"] = MotionAnchor(Rect(0f, 0f, 10f, 10f))
    stack.transition.worded["k"] = 1
    stack.open(Cover, "k")
    pump(3)
    assertTrue("字没淡完，页面不进来", stack.frames.isEmpty())
    assertTrue(stack.transition.alphaFor("k") < 1f)
    pump()
    assertEquals(0f, stack.transition.alphaFor("k"), 0f)
    stack.back()
    pump(80)
    assertTrue(stack.frames.isEmpty())
    assertEquals(1f, stack.transition.alphaFor("k"), 0f)
  }

  @Test fun 下拉没有来源时主角停在松手的位置() = test {
    openAndSettle(Cover)
    val frame = stack.top!!
    val target = Rect(0f, 0f, 200f, 100f)
    frame.pull.begin()
    frame.pull.displacement = androidx.compose.ui.geometry.Offset(40f, 60f)
    frame.motion.beginDrag()
    frame.motion.dragTo(.6f)
    val dragged = frame.artworkBounds(target)
    assertEquals(target.center.x + 40f, dragged.center.x, .01f)
    frame.pull.releaseProgress = frame.motion.value
    frame.pull.released = true
    stack.back()
    pump(4)
    assertEquals(dragged.center, frame.artworkBounds(target).center)
  }
}
