package com.biliss.core.bili

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WatchLaterStoreTest {
  @Test fun 同一操作重复点击不反向且失败保留状态() = runBlocking {
    val changes = mutableListOf<Boolean>()
    var fail = false
    val store = WatchLaterStore({ 7L }, { emptyList() }) { _, add ->
      if (fail) error("断网")
      changes.add(add)
    }
    store.list(7)
    store.set(7, 10, true)
    store.set(7, 10, true)
    fail = true
    assertTrue(runCatching { store.set(7, 10, false) }.isFailure)
    assertEquals(setOf(10L), store.state.value?.ids)
    fail = false
    store.set(7, 10, false)
    assertEquals(listOf(true, false), changes)
    assertEquals(emptySet<Long>(), store.state.value?.ids)
  }

  @Test fun 切号后拒绝旧菜单和迟到的查询() = runBlocking {
    var mid = 7L
    val store = WatchLaterStore({ mid }, { mid = 8L; emptyList() }) { _, _ -> fail() }
    assertTrue(runCatching { store.list(7) }.isFailure)
    assertNull(store.state.value)
    store.list(8)
    assertTrue(runCatching { store.set(7, 10, true) }.isFailure)
  }
}
