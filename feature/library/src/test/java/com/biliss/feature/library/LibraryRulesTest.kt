package com.biliss.feature.library

import com.biliss.core.bili.AccountHistoryItem
import com.biliss.core.bili.AccountMessage
import com.biliss.core.bili.ArticleItem
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryRulesTest {
  private val today = LocalDate.of(2026, 1, 2)
  private fun at(date: LocalDate) = date.atTime(12, 0).toEpochSecond(ZoneOffset.UTC)
  private fun article(id: Long, date: LocalDate) = AccountHistoryItem.Article(ArticleItem(id, ""), at(date))

  @Test fun 日期标题跨页不重复跨年带年份() {
    val marks = DayMarks({ today }, ZoneOffset.UTC)
    val first = marks.mark(listOf(article(1, today), article(2, today.minusDays(1))))
    val second = marks.mark(listOf(article(3, today.minusDays(1)), article(4, today.minusDays(5))))
    assertEquals(listOf("今天", "昨天"), first.filterIsInstance<HistoryEntry.Day>().map { it.label })
    assertEquals(listOf("2025年12月28日"), second.filterIsInstance<HistoryEntry.Day>().map { it.label })
  }

  @Test fun 刚看过的挪到今天最前面空下来的那天去掉标题() {
    val entries = DayMarks({ today }, ZoneOffset.UTC).mark(listOf(article(1, today), article(2, today.minusDays(1)), article(3, today.minusDays(2)), article(4, today.minusDays(2))))
    fun show(list: List<HistoryEntry>) = list.map { if (it is HistoryEntry.Day) it.label else (it as HistoryEntry.Item).value.sourceId() }
    assertEquals(listOf("今天", "article-2", "article-1", "前天", "article-3", "article-4"), show(movedToToday(entries, listOf("article-2"))))
    // 今天还没看过东西时补上标题。
    assertEquals(listOf("今天", "article-4", "昨天", "article-2", "前天", "article-3"), show(movedToToday(entries.drop(2), listOf("article-4"))))
  }

  @Test fun 撤回的私信和撤回指令都不显示() {
    fun message(key: Long, type: Int = 1, target: Long = 0) = AccountMessage(key, 1, "", "", "", "", "", 0, 0, 0, key, messageType = type, messageKey = key, sequence = key, withdrawTargetMessageKey = target)
    assertEquals(listOf(3L, 1L), visibleMessages(listOf(message(1), message(2), message(3), message(4, 5, 2))).map { it.messageKey })
  }

  private fun said(mid: Long, time: Long, words: String = "", link: String = "", kind: com.biliss.core.bili.MessageTargetKind = com.biliss.core.bili.MessageTargetKind.UNKNOWN, comment: Long = 0, root: Long = 0) =
    AccountMessage(id = mid, userMid = mid, userName = "", userFace = "", title = "", content = words, sourceContent = "", oid = 9, rootId = root, parentId = 0, time = time, linkUrl = link, targetKind = kind, targetCommentId = comment)

  @Test fun 来了新消息的人挪到最上面() {
    val list = listOf(said(1, 30, "甲"), said(2, 20, "乙"), said(3, 10, "丙").copy(unreadCount = 2))
    val moved = withNewest(list, 3, said(3, 40, "刚说的"))
    assertEquals(listOf(3L, 1L, 2L), moved.map { it.userMid })
    assertEquals("刚说的", moved[0].content)
    assertEquals(0, moved[0].unreadCount)
    assertEquals("旧消息不动", list, withNewest(list, 1, said(1, 30, "甲")))
    assertEquals("不在列表里的不动", list, withNewest(list, 8, said(8, 99)))
  }

  @Test fun 消息里的作品按链接认() {
    fun link(url: String, kind: com.biliss.core.bili.MessageTargetKind = com.biliss.core.bili.MessageTargetKind.UNKNOWN) = said(1, 1, link = url, kind = kind).link()
    assertEquals(MessageLink.Video("BV1xx411c7m0"), link("https://www.bilibili.com/video/BV1xx411c7m0"))
    assertEquals("没有链接时用编号", MessageLink.Video("av9"), link("", com.biliss.core.bili.MessageTargetKind.VIDEO))
    assertEquals("番剧影视", (link("https://www.bilibili.com/bangumi/play/ep123") as MessageLink.Page).note)
    assertEquals("直播", (link("https://live.bilibili.com/66") as MessageLink.Page).note)
    assertEquals("动态按编号打开", "1", (link("https://t.bilibili.com/1") as MessageLink.Dynamic).route.item.id)
    assertEquals("没有链接时用评论区编号", "9", (said(1, 1).copy(commentType = 17).link() as MessageLink.Dynamic).route.item.id)
    assertEquals(MessageLink.None, link("https://www.bilibili.com/somewhere"))
  }

  @Test fun 点别处跳到那条评论() {
    val target = said(1, 1, comment = 7, root = 5).commentTarget()!!
    assertEquals(5L, target.rootRpid)
    assertEquals(7L, target.targetRpid)
    assertEquals("只有自己那条", 7L, said(1, 1, comment = 7).commentTarget()!!.rootRpid)
    assertEquals("私信没有评论", null, said(1, 1, comment = 7).copy(isPrivate = true).commentTarget())
  }
}
