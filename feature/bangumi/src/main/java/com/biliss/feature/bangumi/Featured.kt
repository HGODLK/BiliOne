package com.biliss.feature.bangumi

import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.IntSize
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.design.prefetchCover
import com.biliss.core.navigation.Route
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 某一天的本期推荐。 */
internal class FeaturedDay(val day: String, val items: List<CoverItem>)

/**
 * 本期推荐一天只取一次：打开应用后在背后把名单、评分、简介和大图都备好，当天再进番剧页直接用；
 * 没取成功就继续用上一次的。过了零点取好新的，也要等下次进番剧页才换上，不在眼前变。
 */
object Featured {
  private val lock = Mutex()
  private var kept: FeaturedDay? = null
  /** 图已经下过的那一天。 */
  private var pictured: String? = null

  suspend fun prepare(context: Context) {
    runCatching { today(context.applicationContext) }.onFailure { if (it is CancellationException) throw it }
  }

  /** 手上现成的，可能是前一天的。 */
  internal suspend fun stored(context: Context): FeaturedDay? = kept ?: withContext(Dispatchers.IO) { runCatching { read(file(context).readText()) }.getOrNull() }?.also { kept = it }

  /** 今天的；已经有了就不联网。 */
  internal suspend fun today(context: Context): FeaturedDay = lock.withLock {
    val day = LocalDate.now().toString()
    stored(context)?.takeIf { it.day == day }?.let { return@withLock it }
    val items = withContext(Dispatchers.IO) { fetch() }
    check(items.isNotEmpty()) { "本期推荐是空的" }
    val fresh = FeaturedDay(day, items)
    withContext(Dispatchers.IO) {
      val place = file(context)
      val draft = File(place.path + ".new")
      draft.writeText(write(fresh))
      if (!draft.renameTo(place)) { place.delete(); draft.renameTo(place) }
    }
    kept = fresh
    fresh
  }.also { pictures(context, it) }

  private suspend fun fetch(): List<CoverItem> = coroutineScope {
    val gate = Semaphore(4)
    BiliBangumiApi.getBangumiRecommendations().map { one ->
      async {
        if (one.isLive || one.seasonId <= 0 && one.episodeId <= 0) return@async one.coverItem(null)
        // 海报、评分和简介都在这部的资料里；查不到的这次不放。
        gate.withPermit { quiet { BiliBangumiApi.getBangumiSeason(one.seasonId, one.episodeId) } }?.let(one::coverItem)
      }
    }.awaitAll().filterNotNull().distinctBy { it.id }
  }

  /** 按这台设备真正用到的大小先下到本机，番剧页直接读，不用等网络。 */
  private suspend fun pictures(context: Context, day: FeaturedDay) {
    if (pictured == day.day) return
    pictured = day.day
    val phone = context.resources.configuration.smallestScreenWidthDp < 600
    day.items.forEach { item ->
      if (item.poster.isNotBlank()) featuredSize(context, tall = true).let { prefetchCover(context, item.poster, it.width, it.height, crop = false) }
      if (!phone || item.poster.isBlank()) featuredSize(context, tall = false).let { prefetchCover(context, item.banner, it.width, it.height, crop = false) }
    }
  }

  private fun file(context: Context) = File(context.filesDir, "featured.json")

  internal fun write(day: FeaturedDay): String = JSONObject().put("day", day.day).put("items", JSONArray(day.items.map { item ->
    JSONObject().put("id", item.id).put("title", item.title).put("note", item.note).put("banner", item.banner).put("poster", item.poster).put("highlight", item.highlight).put("summary", item.summary).apply {
      when (val route = item.route) {
        is Route.Live -> put("room", route.roomId)
        is Route.Bangumi -> put("season", route.seasonId).put("episode", route.episodeId)
        else -> Unit
      }
    }
  })).toString()

  internal fun read(text: String): FeaturedDay = JSONObject(text).let { json ->
    val list = json.getJSONArray("items")
    FeaturedDay(json.getString("day"), List(list.length()) { index ->
      val item = list.getJSONObject(index)
      val title = item.getString("title")
      val banner = item.getString("banner")
      val room = item.optLong("room")
      CoverItem(item.getString("id"), title, item.getString("note"), banner, item.getString("poster"),
        if (room > 0) Route.Live(room, title, banner) else Route.Bangumi(item.optLong("season"), item.optLong("episode"), title, banner), item.getString("highlight"), item.getString("summary"))
    })
  }
}

/** 铺满时图片要多宽才清楚：竖屏的海报占八成高，横屏的横图占满整屏。原图没这么大就是原图。 */
internal fun featuredSize(context: Context, tall: Boolean): IntSize = context.resources.displayMetrics.let { featuredSize(minOf(it.widthPixels, it.heightPixels), maxOf(it.widthPixels, it.heightPixels), tall) }

internal fun featuredSize(short: Int, long: Int, tall: Boolean): IntSize =
  if (tall) maxOf(short, (long * PosterShare * 3 / 4).roundToInt()).let { IntSize(it, it * 4 / 3) } else maxOf(long, short * 16 / 9).let { IntSize(it, it * 9 / 16) }
