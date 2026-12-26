package com.biliss.feature.live

import com.biliss.core.bili.live.LiveChatContent
import com.biliss.core.bili.live.LiveSearchRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRulesTest {
  @Test fun 屏蔽词去重去空并忽略大小写() {
    val words = parseBlockWords("AAA, aaa，抽奖\n\n 广告 ")
    assertEquals(listOf("AAA", "抽奖", "广告"), words)
    assertTrue(LiveChatContent.Text("xxAaAxx").blockedBy(words))
    assertFalse(LiveChatContent.Text("你好").blockedBy(words))
    assertFalse(LiveChatContent.Text("你好").blockedBy(emptyList()))
  }

  @Test fun 推荐排除当前房间离线房间和重复房间() {
    fun room(id: Long, living: Int = 1) = LiveSearchRoom(roomId = id, uid = id, title = "", uname = "", liveStatus = living)
    assertEquals(listOf(2L, 3L), pickRooms(1, listOf(room(1), room(2), room(2), room(4, 0), room(3), room(5)), 2).map { it.roomId })
  }
}
