package com.biliss.core.offline

import android.content.Context
import androidx.media3.exoplayer.offline.Download
import com.biliss.core.bili.DanmakuItem
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.UserInfo
import com.biliss.core.bili.VideoChapter
import com.biliss.core.bili.VideoStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineRulesTest {
  private val context: Context = RuntimeEnvironment.getApplication()
  private val choice = OfflineChoice(80, "1080P", null, danmaku = true, subtitles = true)

  private fun entry(number: Int, order: Long = number.toLong(), bvid: String = "BV1", collection: Long = 0L, vip: Boolean = false) = OfflineEntry(
    OfflineRequest(OfflineKind.VIDEO, "标题", "第 $number 段", "https://i/$number.jpg", bvid, 7L, 100L + number, number, 60_000L, collection, requiresVip = vip), choice, 9L, order)

  private fun episode(id: Long, number: Int) = OfflineEntry(
    OfflineRequest(OfflineKind.BANGUMI, "番剧", "第${number}话", "", "BV$id", id, id * 10, number, 60_000L, seasonId = 5L, seasonType = 1, episodeId = id, requiresVip = true), choice, 9L, number.toLong())

  @Test fun 清单存取后完全一致() {
    val full = entry(1).copy(paused = true, prepared = true, audio = PremiumAudioMode.HI_RES, videoUrl = "https://a/b.m4s?x=1", error = "出错",
      subtitles = listOf(OfflineSubtitle("1", "中文", "zh", "a.vtt")), chapters = listOf(VideoChapter(0, 5, "开头", null)))
    assertEquals(full, decode(encode(full)))
    OfflineStore(context).put(full)
    assertEquals(listOf(full), OfflineStore(context).entries)
  }

  @Test fun 异步结果不会让删掉的条目复活() {
    val store = OfflineStore(context)
    store.put(entry(1))
    store.remove(setOf(entry(1).id))
    store.edit(entry(1).id) { it.copy(error = "x") }
    assertTrue(store.entries.isEmpty())
  }

  @Test fun 按入队顺序补位且不超过并发上限() {
    var entries = listOf(entry(3), entry(1), entry(2), entry(4))
    val done = mutableSetOf<String>()
    val started = mutableListOf<Int>()
    val queue = OfflineQueue(2, { entries }, { !it.paused }, { it.id in done }) { started += it.request.number }
    queue.pump()
    assertEquals(listOf(1, 2), started)
    done += entry(1).id
    entries = entries.map { if (it.request.number == 3) it.copy(paused = true) else it }
    queue.pump()
    assertEquals(listOf(1, 2, 4), started)
    assertFalse(queue.isActive(entry(1).id))
  }

  @Test fun 会员内容只对原账号开放() {
    val item = entry(1, vip = true).copy(validUntil = 1_000L)
    val vip = UserInfo(9L, "", "", true, vipActive = true)
    assertEquals(OfflineAccess.OPEN, item.access(vip, 500L))
    assertEquals(OfflineAccess.LOCKED, item.access(vip, 2_000L))
    assertEquals(OfflineAccess.LOCKED, item.access(vip.copy(mid = 8L), 500L))
    assertEquals(OfflineAccess.LOCKED, item.access(vip.copy(vipActive = false), 500L))
    assertEquals(OfflineAccess.OPEN, entry(1).access(vip.copy(mid = 0L, isLogin = false)))
    assertEquals(OfflineAccess.REVOKED, item.copy(revoked = true).access(vip, 500L))
  }

  @Test fun 清晰度缺失时向下取() {
    val streams = listOf(120, 80, 32).map { VideoStream(it, "$it", "u$it", 7, "") }
    assertEquals(80, pickStream(streams, 80)?.id)
    assertEquals(80, pickStream(streams, 112)?.id)
    assertEquals(32, pickStream(streams, 16)?.id)
    assertNull(pickStream(emptyList(), 80))
  }

  @Test fun 换签名后识别为同一文件() {
    assertTrue(sameFile("https://a.com/x/1-80.m4s?e=1", "https://b.com/y/1-80.m4s?e=2"))
    assertFalse(sameFile("https://a.com/x/1-80.m4s", "https://a.com/x/1-64.m4s"))
    assertFalse(sameFile("", ""))
  }

  @Test fun 按地址找到缓存() {
    val entries = listOf(entry(2), entry(1), episode(33L, 1))
    assertEquals(1, findEntry(entries, "https://www.bilibili.com/video/BV1", null)?.request?.number)
    assertEquals(2, findEntry(entries, "https://www.bilibili.com/video/av7", 102L)?.request?.number)
    assertNull(findEntry(entries, "https://www.bilibili.com/video/BV1", 5L))
    assertEquals(33L, findEntry(entries, "https://www.bilibili.com/bangumi/play/ep33", null)?.request?.episodeId)
  }

  @Test fun 断网时拼出选集() {
    val info = offlineVideo(listOf(entry(2), entry(1)), "BV1", 0L) { "c" }!!
    assertEquals(listOf(1, 2), info.pages.map { it.page })
    val group = offlineVideo(listOf(entry(1, collection = 3L), entry(2, bvid = "BV2", collection = 3L)), "BV2", 0L) { "c" }!!
    assertEquals(2, group.collection?.episodes?.size)
    assertEquals("第 2 段", group.title)
    assertEquals(listOf(33L, 34L), offlineSeason(listOf(episode(34L, 2), episode(33L, 1)), 0L, 34L) { "c" }?.episodes?.map { it.id })
  }

  @Test fun 弹幕存取一致() {
    val items = listOf(DanmakuItem(5L, 1, 25, 0xFF00FF, "你好", sourceId = "a", isBidirectional = true), DanmakuItem(9L, 5, 18, 0, "顶"))
    assertEquals(items, decodeDanmaku(encodeDanmaku(items)))
  }

  @Test fun 进度只在算得准时给出() {
    val half = OfflineTrackProgress(Download.STATE_DOWNLOADING, 200L, 100L, 50f)
    assertEquals(50f, combineOfflineTrackProgress(listOf(half)).percent)
    assertNull(combineOfflineTrackProgress(listOf(half, OfflineTrackProgress(Download.STATE_QUEUED, -1L, 0L, -1f))).percent)
  }

  @Test fun 迁移完整复制() {
    val source = File(context.cacheDir, "from").apply { File(this, "a/b").mkdirs() }
    File(source, "a/b/1.bin").writeBytes(ByteArray(200_000) { it.toByte() })
    File(source, "2.txt").writeText("x")
    val target = File(context.cacheDir, "to")
    var last = 0L
    copyTree(source, target) { last = it }
    assertEquals(size(source), size(target))
    assertEquals(200_001L, last)
  }
}
