package com.biliss.feature.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRulesTest {
  @Test fun 重复搜索移到最前且最多二十条() {
    assertEquals(listOf("abc", "x"), mergeHistory("abc", listOf("x", "ABC")))
    assertEquals(20, mergeHistory("new", List(30) { "w$it" }).size)
  }
}
