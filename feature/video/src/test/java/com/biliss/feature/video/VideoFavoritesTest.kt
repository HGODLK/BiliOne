package com.biliss.feature.video

import com.biliss.core.bili.FavoriteFolder
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFavoritesTest {
  private val other = FavoriteFolder(9, "其他", 12, favorited = true)
  private val default = FavoriteFolder(4, "默认收藏夹", 3)

  @Test fun 默认夹置顶而且加入时保留其他夹() {
    val list = listOf(other, default).defaultFirst()
    assertEquals(default, list.first())
    val selected = list.withSelection(default.id, true)
    assertEquals(listOf(default.copy(mediaCount = 4, favorited = true), other), selected)
    assertEquals(selected, selected.withSelection(default.id, true))
    assertEquals(list, selected.withSelection(default.id, false))
  }
}
