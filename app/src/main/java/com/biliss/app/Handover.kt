package com.biliss.app

import android.content.Context
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlayerEngine
import com.biliss.core.player.RecentVideoStore
import com.biliss.feature.controller.PadRecent
import com.biliss.feature.controller.recent
import com.biliss.feature.controller.recentId

/** 转为控制器模式：记下正在看的和看到哪里，触屏的页面全部收掉，不带过去。 */
internal fun takeOver(context: Context, stack: PageStack<Route>): PadRecent? {
  val engine = PlayerEngine.get(context)
  val key = engine.snapshot.value.key
  val route = stack.frames.lastOrNull { it.key == key }?.route
  val position = engine.player.currentPosition.coerceAtLeast(0L)
  val length = engine.player.duration.coerceAtLeast(0L)
  val share = if (length > 0L) (position / length.toFloat()).coerceIn(0f, 1f) else null
  val identity = engine.snapshot.value.identity
  val taken = when (route) {
    is Route.Video -> {
      // 在合集里换过集的，以真正在放的那个为准。
      val last = RecentVideoStore.get(context).video.value?.takeIf { it.bvid == identity?.bvid }
      last?.copy(positionMs = position, durationMs = length)?.recent()
        ?: route.copy(startPositionMs = position).let { PadRecent(recentId(it), it.card.title, it.card.uploaderName, it.card.coverUrl, it, share) }
    }
    is Route.Bangumi -> {
      val episode = context.getSharedPreferences("bangumi_episode", Context.MODE_PRIVATE).getLong("${route.seasonId}", route.episodeId)
      route.copy(episodeId = episode).let { PadRecent(recentId(it), it.title, "", it.coverUrl, it, share) }
    }
    is Route.Live -> PadRecent(recentId(route), route.title, route.anchor, route.coverUrl, route)
    else -> null
  }
  stack.drop()
  key?.let(engine::stop)
  return taken
}
