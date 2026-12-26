package com.biliss.core.bili

/** 正文拆分后的片段，供评论、动态、专栏和私信共用。 */
sealed interface RichToken {
  data class Text(val value: String) : RichToken

  data class Emote(val token: String, val url: String) : RichToken

  data class Mention(val name: String, val mid: Long) : RichToken

  data class Video(val id: String, val title: String) : RichToken

  data class Article(val id: Long, val title: String) : RichToken

  data class Link(val url: String, val title: String) : RichToken

  /** 视频时间点，点击跳转播放。 */
  data class Time(val text: String, val seconds: Long) : RichToken
}

private const val STOP = """\s<>，。！？；：）】》”"'"""
private val UrlPattern = Regex("""https?://[^$STOP]+""", RegexOption.IGNORE_CASE)
private val VideoIdPattern = Regex("""(?<![A-Za-z0-9])(BV[0-9A-Za-z]{10}|av\d{4,})(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)
private val ArticlePattern = Regex("""(?<![A-Za-z0-9])cv(\d{3,})(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)
private val TimePattern = Regex("""(?<![\d:：.])(?:(\d{1,2})[:：])?(\d{1,2})[:：]([0-5]\d)(?![\d:：])""")
private val EmotePattern = Regex("""\[[^\[\]\s]{1,40}]""")

/** 统一识别 BV/av 号；链接和正文写法都转成标准 id。 */
fun videoIdOf(value: String): String? =
  VideoIdPattern.find(value)?.value?.let { if (it.startsWith("BV", true)) "BV" + it.drop(2) else "av" + it.drop(2) }

fun articleIdOf(value: String): Long? =
  (Regex("""read/(?:mobile/|cv)(\d+)""").find(value) ?: ArticlePattern.find(value))?.groupValues?.get(1)?.toLongOrNull()

/** 从左到右一次扫描；同一位置按 跳转标注 > 链接 > 视频 > 专栏 > @ > 表情 > 时间 的优先级取一个。 */
fun parseRichText(
  text: String,
  emotes: Map<String, String> = emptyMap(),
  mentions: List<CommentMention> = emptyList(),
  jumps: List<CommentJumpLink> = emptyList(),
  times: Boolean = false,
): List<RichToken> {
  class Hit(val range: IntRange, val rank: Int, val token: RichToken)

  val hits = mutableListOf<Hit>()
  fun add(range: IntRange, rank: Int, token: RichToken) {
    if (!range.isEmpty()) hits += Hit(range, rank, token)
  }
  for (jump in jumps.filter { it.key.isNotBlank() }) {
    val target = jump.pcUrl.ifBlank { jump.key }
    // 没有真实去向的是搜索推荐词，按普通文字显示。
    val token = videoIdOf(jump.key)?.let { RichToken.Video(it, jump.title.ifBlank { it }) }
      ?: videoIdOf(target)?.let { RichToken.Video(it, jump.title.ifBlank { it }) }
      ?: articleIdOf(target)?.let { RichToken.Article(it, jump.title.ifBlank { "cv$it" }) }
      ?: target.takeIf { it.startsWith("http") && "search.bilibili.com" !in it }
        ?.let { RichToken.Link(it, jump.title.ifBlank { "网页链接" }) }
      ?: continue
    var at = text.indexOf(jump.key)
    while (at >= 0) {
      add(at until at + jump.key.length, 0, token)
      at = text.indexOf(jump.key, at + jump.key.length)
    }
  }
  UrlPattern.findAll(text).forEach { match ->
    val url = match.value.trimEnd(',', '.', '!', '?', ';', ':', ')', ']', '}', '、')
    val token = videoIdOf(url)?.let { RichToken.Video(it, it) } ?: articleIdOf(url)?.let { RichToken.Article(it, "cv$it") }
      ?: RichToken.Link(url, "网页链接")
    add(match.range.first until match.range.first + url.length, 1, token)
  }
  VideoIdPattern.findAll(text).forEach { add(it.range, 2, RichToken.Video(videoIdOf(it.value)!!, it.value)) }
  ArticlePattern.findAll(text).forEach { add(it.range, 3, RichToken.Article(it.groupValues[1].toLong(), it.value)) }
  for (mention in mentions.filter { it.mid > 0 && it.name.isNotBlank() }.sortedByDescending { it.name.length }) {
    var at = text.indexOf("@${mention.name}")
    while (at >= 0) {
      add(at..at + mention.name.length, 4, RichToken.Mention(mention.name, mention.mid))
      at = text.indexOf("@${mention.name}", at + 1)
    }
  }
  if (emotes.isNotEmpty()) EmotePattern.findAll(text).forEach { match ->
    emotes[match.value]?.let { add(match.range, 5, RichToken.Emote(match.value, it)) }
  }
  if (times) TimePattern.findAll(text).forEach { match ->
    val (hours, minutes, seconds) = match.destructured
    val total = (hours.toLongOrNull() ?: 0) * 3600 + minutes.toLong() * 60 + seconds.toLong()
    add(match.range, 6, RichToken.Time(match.value, total))
  }
  return buildList {
    var index = 0
    for (hit in hits.sortedWith(compareBy({ it.range.first }, { it.rank }, { -it.range.last }))) {
      if (hit.range.first < index) continue
      if (hit.range.first > index) add(RichToken.Text(text.substring(index, hit.range.first)))
      add(hit.token)
      index = hit.range.last + 1
    }
    if (index < text.length) add(RichToken.Text(text.substring(index)))
  }
}
