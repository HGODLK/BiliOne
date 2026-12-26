package com.biliss.core.danmaku

import com.biliss.core.bili.DanmakuInlineEmote
import com.biliss.core.bili.DanmakuItem
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuTest {
  private fun item(time: Long, type: Int = 1, text: String = "弹幕$time", local: Boolean = false) =
    DanmakuItem(time, type, 25, 0xFFFFFF, text, isLocal = local)

  private fun lanes(density: Int, count: Int = 4) = LaneLayout(1000f, 27f, count, density, 1f, 1f)

  @Test fun 刘海只下移固定置顶弹幕并保留轨道间距() {
    fun top(type: Int, lane: Int, inset: Float) =
      PlacedDanmaku(item(0, type), lane, DanmakuSize(80f, 20f), 4000L).laneTop(27f, 300f, inset)
    assertEquals(0f, top(TYPE_TOP, 0, 0f), 0f)
    assertEquals(36f, top(TYPE_TOP, 0, 36f), 0f)
    assertEquals(63f, top(TYPE_TOP, 1, 36f), 0f)
    assertEquals(0f, top(1, 0, 36f), 0f)
    assertEquals(273f, top(TYPE_BOTTOM, 0, 36f), 0f)
  }

  @Test fun 标准密度下同轨道弹幕全程不重叠() {
    val random = Random(7)
    val allocator = LaneAllocator(lanes(3))
    val placed = (0 until 400).mapNotNull {
      allocator.place(item(it * 60L), DanmakuSize(40f + random.nextInt(500), 20f))
    }
    assertTrue(placed.size > 40)
    placed.groupBy { it.lane }.values.forEach { lane ->
      lane.zipWithNext { a, b ->
        var time = b.item.timeMs
        while (a.activeAt(time)) {
          assertTrue(a.xAt(time.toDouble(), 1000f) + a.size.width <= b.xAt(time.toDouble(), 1000f) + 1.5f)
          time += 50
        }
      }
    }
  }

  @Test fun 最高密度不丢弹幕且自己发的永远保留() {
    val dense = LaneAllocator(lanes(5, 1))
    assertEquals(50, (0 until 50).mapNotNull { dense.place(item(it.toLong()), DanmakuSize(300f, 20f)) }.size)
    val sparse = LaneAllocator(lanes(1, 1))
    sparse.place(item(0), DanmakuSize(300f, 20f))
    assertNull(sparse.place(item(10), DanmakuSize(300f, 20f)))
    assertEquals(0, sparse.place(item(20, local = true), DanmakuSize(300f, 20f))?.lane)
  }

  @Test fun 固定弹幕占用自己的轨道四秒() {
    val allocator = LaneAllocator(lanes(3, 2))
    assertEquals(0, allocator.place(item(0, TYPE_TOP), DanmakuSize(100f, 20f))?.lane)
    assertEquals(1, allocator.place(item(100, TYPE_TOP), DanmakuSize(100f, 20f))?.lane)
    assertNull(allocator.place(item(200, TYPE_TOP), DanmakuSize(100f, 20f)))
    assertEquals(0, allocator.place(item(200, TYPE_BOTTOM), DanmakuSize(100f, 20f))?.lane)
    assertEquals(0, allocator.place(item(4_000, TYPE_TOP), DanmakuSize(100f, 20f))?.lane)
  }

  @Test fun 字号和快慢跟着画面大小走() {
    assertEquals(1f, stageScale(400f), 0f)
    assertTrue(stageScale(230f) in .84f..0.9f)
    assertEquals(1.33f, stageScale(850f), .001f)
    assertEquals(6_000f, crossingMs(870f), 0f)
    assertEquals(8_000f, crossingMs(1400f), 0f)
  }

  @Test fun 进出全屏时屏幕上的弹幕留在原行原速() {
    val phone = laneLayout(400f, 230f, DanmakuStyle(), 1f)
    val full = laneLayout(1400f, 850f, DanmakuStyle(), 1f)
    val before = LaneAllocator(phone)
    val shown = (0..2).mapNotNull { before.place(item(it * 100L), DanmakuSize(60f, 20f)) }
    val after = LaneAllocator(full)
    val kept = shown.mapNotNull { after.keep(it, DanmakuSize(90f, 30f)) }
    assertEquals(shown.map { it.lane }, kept.map { it.lane })
    assertEquals(shown.map { it.durationMs }, kept.map { it.durationMs })
    // 走过的比例不变，画面放大后还在相对同样的地方。
    assertEquals(.5f, (400f - shown[0].xAt(3_000.0, 400f)) / 460f, .01f)
    assertEquals(.5f, (1400f - kept[0].xAt(3_000.0, 1400f)) / 1490f, .01f)
  }

  @Test fun 屏蔽等级按每五条保留() {
    val segment = (0 until 100).map { item(it.toLong()) }
    assertEquals(listOf(100, 80, 60, 40, 20), (1..5).map { filterByBlockLevel(segment, it).size })
    assertTrue(filterByBlockLevel(listOf(item(0), item(1, local = true)), 5).any { it.isLocal })
  }

  @Test fun 分段窗口不越界() {
    val twentyMinutes = 20 * 60_000L
    assertEquals(1, danmakuSegmentAt(0, twentyMinutes))
    assertEquals(2, danmakuSegmentAt(6 * 60_000L, twentyMinutes))
    assertEquals(4, danmakuSegmentAt(99 * 60_000L, twentyMinutes))
    assertEquals(1..2, danmakuSegmentsAround(1, twentyMinutes))
    assertEquals(3..4, danmakuSegmentsAround(4, twentyMinutes))
  }

  @Test fun 先加载当前段再补相邻段并保留本地弹幕(): Unit = runBlocking {
    val requested = ConcurrentLinkedQueue<Int>()
    val window = DanmakuWindow(1, 30 * 60_000L) { _, segment ->
      requested += segment
      listOf(item((segment - 1) * 360_000L + 5, text = "段$segment"))
    }
    window.addLocal(item(361_000, text = "我发的", local = true))
    val job = launch { window.run(1) { 361_000L } }
    val items = withTimeout(5_000) { window.items.first { it.size == 4 } }
    job.cancel()
    assertEquals(2, requested.first())
    assertEquals(listOf("段1", "段2", "我发的", "段3"), items.map { it.content })
  }

  @Test fun 视觉时钟平滑推进且大跳转立即对齐() {
    assertEquals(1016.0, advanceClock(1000.0, 1016.0, 16.0, 1f), .01)
    assertTrue(advanceClock(1000.0, 1100.0, 16.0, 1f) < 1025.0)
    assertEquals(60_000.0, advanceClock(1000.0, 60_000.0, 16.0, 1f), 0.0)
  }

  @Test fun 行内表情按长标记优先切分() {
    val pieces = splitEmotes("好[doge][doge_金]啊", listOf(DanmakuInlineEmote("[doge]", "a"), DanmakuInlineEmote("[doge_金]", "b")))
    assertEquals(listOf("好", "a", "b", "啊"), pieces.map {
      when (it) {
        is DanmakuPiece.Text -> it.value
        is DanmakuPiece.Emote -> it.value.imageUrl
      }
    })
  }
}
