package com.biliss.core.danmaku

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.biliss.core.bili.DANMAKU_COLORFUL_VIP_GRADIENT
import com.biliss.core.bili.DanmakuInlineEmote
import com.biliss.core.bili.DanmakuItem
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val CACHE_BYTES = 24 * 1024 * 1024
private val VipGradient =
  intArrayOf(0xFF5A8F, 0xFF9A5A, 0xFFD75A, 0x63E6BE, 0x66C7F2, 0x8C9EFF, 0xC792EA).map { it or (0xFF shl 24) }.toIntArray()

internal sealed interface DanmakuPiece {
  data class Text(val value: String) : DanmakuPiece

  data class Emote(val value: DanmakuInlineEmote) : DanmakuPiece
}

/** 把正文按表情标记切开，长标记优先匹配。 */
internal fun splitEmotes(content: String, emotes: List<DanmakuInlineEmote>): List<DanmakuPiece> {
  val candidates = emotes.filter { it.token.isNotBlank() && it.imageUrl.isNotBlank() && it.token in content }
    .distinctBy { it.token }.sortedByDescending { it.token.length }
  if (candidates.isEmpty()) return listOf(DanmakuPiece.Text(content))
  val byToken = candidates.associateBy { it.token }
  val pattern = candidates.joinToString("|") { Regex.escape(it.token) }.toRegex()
  return buildList {
    var start = 0
    for (match in pattern.findAll(content)) {
      if (match.range.first > start) add(DanmakuPiece.Text(content.substring(start, match.range.first)))
      add(DanmakuPiece.Emote(byToken.getValue(match.value)))
      start = match.range.last + 1
    }
    if (start < content.length) add(DanmakuPiece.Text(content.substring(start)))
  }
}

/** 文字尺寸测量；每个线程用自己的实例。 */
internal class DanmakuMeasurer(private val dp: Float, private val fontScale: Float) {
  private val paint = textPaint()

  fun measure(item: DanmakuItem): DanmakuSize {
    if (!item.imageUrl.isNullOrBlank()) {
      val side = (if (item.imageLarge) 54f else 36f) * dp * fontScale
      return DanmakuSize(side, side + 4f * dp)
    }
    paint.textSize = textSize(item)
    val metrics = paint.fontMetrics
    val line = metrics.descent - metrics.ascent
    val width = if (item.inlineEmotes.isEmpty()) paint.measureText(item.content)
      else splitEmotes(item.content, item.inlineEmotes).sumOf { piece ->
        when (piece) {
          is DanmakuPiece.Text -> paint.measureText(piece.value).toDouble()
          is DanmakuPiece.Emote -> line.toDouble()
        }
      }.toFloat()
    return DanmakuSize(width, line)
  }

  fun textSize(item: DanmakuItem) = item.fontSize.coerceIn(18, 36) / 25f * 15f * dp * fontScale
}

private fun textPaint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

/** 每条弹幕只在入场前于后台画成一张小图，之后每帧仅移动贴图，不占主线程排版时间。 */
internal class DanmakuBitmaps(
  private val context: Context,
  private val scope: CoroutineScope,
  private val dp: Float,
  internal val fontScale: Float,
  private val onReady: () -> Unit,
) {
  val padding = 5f * dp
  private val cache = object : LruCache<PlacedDanmaku, Bitmap>(CACHE_BYTES) {
    override fun sizeOf(key: PlacedDanmaku, value: Bitmap) = value.allocationByteCount
  }
  private val pending = HashSet<PlacedDanmaku>()
  private val workers = Semaphore(2)

  /** 已经画好的那张，没有就用更早留下来的。 */
  fun ready(placed: PlacedDanmaku): StaleBitmap? = cache.get(placed)?.let { StaleBitmap(it, fontScale) } ?: placed.stale

  /** 主线程调用。没有就绪时返回 null 并安排后台绘制。 */
  fun get(placed: PlacedDanmaku): Bitmap? {
    cache.get(placed)?.let { return it }
    if (pending.size >= 96 || !pending.add(placed)) return null
    scope.launch(Dispatchers.Main.immediate) {
      try {
        val bitmap = workers.withPermit { kotlinx.coroutines.withContext(Dispatchers.Default) { render(placed) } }
        if (bitmap != null) cache.put(placed, bitmap)
      } finally {
        pending.remove(placed)
      }
      onReady()
    }
    return null
  }

  private suspend fun render(placed: PlacedDanmaku): Bitmap? {
    val item = placed.item
    val width = ceil(placed.size.width + padding * 2).toInt()
    val height = ceil(placed.size.height + padding * 2).toInt()
    if (width !in 1..4096 || height !in 1..1024) return null
    val image = item.imageUrl?.takeIf(String::isNotBlank)
    val target = createBitmap(width, height)
    val canvas = Canvas(target)
    if (image != null) {
      val bitmap = load(image) ?: return null
      canvas.drawBitmap(bitmap, null,
        RectF(padding, padding, padding + placed.size.width, padding + placed.size.width), Paint(Paint.FILTER_BITMAP_FLAG))
      return target
    }
    if (item.isLocal) highlight(canvas, placed)
    val fill = textPaint().apply { textSize = DanmakuMeasurer(dp, fontScale).textSize(item) }
    val outline = Paint(fill).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.7f * dp
      strokeJoin = Paint.Join.ROUND
      color = Color.argb(210, 0, 0, 0)
    }
    fill.color = item.color or (0xFF shl 24)
    if (item.colorful == DANMAKU_COLORFUL_VIP_GRADIENT) {
      fill.shader = LinearGradient(padding, 0f, padding + placed.size.width, 0f, VipGradient, null, Shader.TileMode.CLAMP)
    }
    val baseline = padding - fill.fontMetrics.ascent
    var x = padding
    for (piece in splitEmotes(item.content, item.inlineEmotes)) {
      when (piece) {
        is DanmakuPiece.Text -> {
          canvas.drawText(piece.value, x, baseline, outline)
          canvas.drawText(piece.value, x, baseline, fill)
          x += fill.measureText(piece.value)
        }
        is DanmakuPiece.Emote -> {
          val side = placed.size.height
          load(piece.value.imageUrl)?.let {
            canvas.drawBitmap(it, null, RectF(x, padding, x + side, padding + side), Paint(Paint.FILTER_BITMAP_FLAG))
          }
          x += side
        }
      }
    }
    return target
  }

  private fun highlight(canvas: Canvas, placed: PlacedDanmaku) {
    val area = RectF(dp, dp * 2, placed.size.width + padding * 2 - dp, placed.size.height + padding * 2 - dp * 2)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 92, 138) }
    canvas.drawRoundRect(area, 8f * dp, 8f * dp, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = dp
    paint.color = Color.rgb(255, 232, 240)
    canvas.drawRoundRect(area, 8f * dp, 8f * dp, paint)
  }

  private suspend fun load(url: String): Bitmap? {
    val request = ImageRequest.Builder(context).data(url).size((64 * dp).toInt()).allowHardware(false).build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
  }
}
