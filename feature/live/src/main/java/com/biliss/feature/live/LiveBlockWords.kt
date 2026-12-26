package com.biliss.feature.live

import android.content.Context
import com.biliss.core.bili.live.LiveChatContent

private const val MAX_WORDS = 50
private const val MAX_LENGTH = 30

/** 弹幕屏蔽词按房间保存，只对当前直播间生效。 */
internal object LiveBlockWords {
  private fun prefs(context: Context) = context.getSharedPreferences("live_danmaku_block_words", Context.MODE_PRIVATE)

  fun read(context: Context, roomId: Long): List<String> = parseBlockWords(prefs(context).getString(roomId.toString(), "").orEmpty())

  fun write(context: Context, roomId: Long, words: List<String>) =
    prefs(context).edit().apply { if (words.isEmpty()) remove(roomId.toString()) else putString(roomId.toString(), words.joinToString("\n")) }.apply()
}

internal fun parseBlockWords(text: String): List<String> =
  text.split(Regex("[,，\\n\\r]+")).map { it.trim().take(MAX_LENGTH) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_WORDS)

internal fun LiveChatContent.plain(): String = when (this) {
  is LiveChatContent.Text -> text
  is LiveChatContent.Emoji -> displayName
  is LiveChatContent.System -> text
}

internal fun LiveChatContent.blockedBy(words: List<String>): Boolean = words.isNotEmpty() && plain().let { text -> words.any { text.contains(it, true) } }
