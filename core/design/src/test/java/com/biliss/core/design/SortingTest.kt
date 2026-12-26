package com.biliss.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SortingTest {
  private val list = listOf("a", "b", "c", "d")

  @Test fun 看完的挪到最前面后看完的更靠前() {
    assertEquals(listOf("c", "a", "b", "d"), movedToFront(list, listOf("c")) { it })
    assertEquals(listOf("d", "b", "a", "c"), movedToFront(list, listOf("b", "d")) { it })
    assertEquals(list, movedToFront(list, listOf("没有")) { it })
  }

  @Test fun 服务端还没跟上时刚排好的不会跳走() {
    val shown = listOf("c", "a", "b")
    assertEquals(shown, refreshed(shown, listOf("a", "b", "c"), listOf("c")) { it })
    // 别处新看的照样出现。
    assertEquals(listOf("c", "x", "a", "b"), refreshed(shown, listOf("x", "c", "a", "b"), listOf("c")) { it })
    assertEquals(listOf("b", "a"), refreshed(shown, listOf("b", "a"), emptyList()) { it })
  }

  @Test fun 排序以后视野留在原处() {
    val now = listOf("c", "a", "b", "d")
    assertEquals(0, keptIndex(list, now, 0))
    // 最左边的就是被挪走的那张：露出原来的下一张。
    assertEquals(3, keptIndex(list, now, 2))
    assertNull(keptIndex(list, now, 1))
  }

  @Test fun 只续了后面的不算重新排序() {
    assertTrue(continues(list, list + "e") { it })
    assertFalse(continues(list, listOf("b", "a", "c", "d")) { it })
    assertFalse(continues(list, listOf("a")) { it })
  }
}
