package com.biliss.core.design

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun formatCount(value: Long): String =
  when {
    value < 0 -> "-"
    value < 10_000 -> value.toString()
    value < 100_000_000 -> trimmed(value / 10_000.0) + "万"
    else -> trimmed(value / 100_000_000.0) + "亿"
  }

private fun trimmed(value: Double): String =
  String.format(Locale.ROOT, "%.1f", kotlin.math.floor(value * 10) / 10).removeSuffix(".0")

fun formatDuration(seconds: Long): String {
  val safe = seconds.coerceAtLeast(0)
  val hours = safe / 3600
  val minutes = safe % 3600 / 60
  return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, safe % 60)
  else String.format(Locale.ROOT, "%d:%02d", minutes, safe % 60)
}

/** [epochSeconds] 为 0 表示接口没给时间，返回空串。 */
fun formatPublished(epochSeconds: Long, nowMs: Long = System.currentTimeMillis()): String {
  if (epochSeconds <= 0L) return ""
  val time = epochSeconds * 1000L
  val elapsed = nowMs - time
  if (elapsed in 0 until 60_000L) return "刚刚"
  if (elapsed in 0 until 3_600_000L) return "${elapsed / 60_000L}分钟前"
  if (elapsed in 0 until 86_400_000L) return "${elapsed / 3_600_000L}小时前"
  val then = Calendar.getInstance().apply { timeInMillis = time }
  val now = Calendar.getInstance().apply { timeInMillis = nowMs }
  val pattern = if (then[Calendar.YEAR] == now[Calendar.YEAR]) "M月d日" else "yyyy-MM-dd"
  return SimpleDateFormat(pattern, Locale.CHINA).format(Date(time))
}

fun formatBytes(bytes: Long): String {
  val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
  return when {
    mb >= 1024 -> String.format(Locale.US, "%.1f GB", mb / 1024)
    mb >= 10 -> String.format(Locale.US, "%.0f MB", mb)
    else -> String.format(Locale.US, "%.1f MB", mb)
  }
}
