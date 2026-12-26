package com.biliss.core.player

import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.VideoStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CdnRotationTest {
  private fun data(vararg backups: String) =
    PlayUrlData(
      dashAudioUrl = null,
      streams = listOf(VideoStream(80, "1080P", "a", 7, "avc1", backupUrls = backups.toList())),
      currentStreamIndex = 0,
    )

  @Test fun 换线后原线路排到最后() {
    val next = data("b", "c").rotateCdn()!!.streams[0]
    assertEquals("b", next.url)
    assertEquals(listOf("c", "a"), next.backupUrls)
  }

  @Test fun 换满一圈回到原线路() {
    var current = data("b", "c")
    repeat(3) { current = current.rotateCdn()!! }
    assertEquals("a", current.streams[0].url)
  }

  @Test fun 自动换线跳过空白和重复地址() {
    val stream = data("", "a", "b", "c", "b").rotateCdn()!!.streams.single()
    assertEquals("b", stream.url)
    assertEquals(listOf("c", "a"), stream.backupUrls)
  }

  @Test fun 网络报错时只尝试未失败的线路() {
    val current = data("b", "c")
    assertEquals("c", current.nextAvailableCdn(setOf("a", "b"))!!.streams.single().url)
    assertNull(current.nextAvailableCdn(setOf("a", "b", "c")))
  }

  @Test fun 没有备用线路时不换() = assertNull(data().rotateCdn())
}
