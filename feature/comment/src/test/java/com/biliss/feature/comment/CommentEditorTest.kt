package com.biliss.feature.comment

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommentEditorTest {
  @Test fun 图标识别保留重复表情和未知原文() {
    val known = mapOf("[doge_金箍]" to "image")
    val text = "前[doge_金箍][doge_金箍]后[未知]"
    assertEquals(listOf("[doge_金箍]", "[doge_金箍]"), commentIcons(text, known).map { text.substring(it) })
    assertEquals(emptyList<IntRange>(), commentIcons("[doge_", known))
  }

  @Test fun 识别光标前的提及关键词() {
    assertEquals("", mentionQuery("你好@", 3))
    assertEquals("小明", mentionQuery("你好@小明，再见", 5))
    assertNull(mentionQuery("你好@小明 再见", 8))
    assertNull(mentionQuery("没有提及", 4))
  }

  @Test fun 插入时替换已输入的关键词并移动光标() {
    val value = TextFieldValue("你好@小", TextRange(4)).insert("@小明 ", 2)
    assertEquals("你好@小明 ", value.text)
    assertEquals(TextRange(6), value.selection)
  }
}
