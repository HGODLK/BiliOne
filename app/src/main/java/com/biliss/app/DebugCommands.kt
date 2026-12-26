package com.biliss.app

import android.content.Intent
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.motion.FixedMotionDurationScale
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.videoStub
import com.biliss.core.player.DecoderDebug
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * 只在调试包里生效的直达命令，动效验收时不用一步步点进去：
 * `am start -n 包名/com.biliss.app.MainActivity --es go live:22 --ef motionScale 1`
 * 加 `--ez software true` 之后打开的视频用软解，排查绿屏时和硬解对照；`--ez trace true` 把解码器动作记到 DecoderTrace 日志。
 */
object DebugCommands {
  private val pending = Channel<Route>(Channel.CONFLATED)
  val routes = pending.receiveAsFlow()

  fun accept(intent: Intent) {
    if (intent.hasExtra("motionScale")) FixedMotionDurationScale.debugScale = intent.getFloatExtra("motionScale", 1f)
    if (intent.hasExtra("software")) DecoderDebug.softwareVideo = intent.getBooleanExtra("software", false)
    if (intent.hasExtra("trace")) DecoderDebug.trace = intent.getBooleanExtra("trace", false)
    parse(intent.getStringExtra("go").orEmpty())?.let(pending::trySend)
    intent.removeExtra("go")
  }

  internal fun parse(command: String): Route? {
    val value = command.substringAfter(':', "")
    return when (command.substringBefore(':')) {
      "video" -> if (value.isBlank()) null else Route.Video(videoStub(value))
      "live" -> value.toLongOrNull()?.let { Route.Live(it) }
      "season" -> value.toLongOrNull()?.let { Route.Bangumi(it) }
      "space" -> value.toLongOrNull()?.let { Route.Space(it) }
      "search" -> Route.Search(value)
      "index" -> Route.BangumiSearch(BangumiExploreCategory.ANIME)
      "offline" -> Route.Offline
      "settings" -> Route.Settings
      "components" -> Route.Components
      "history" -> Route.History
      "later" -> Route.WatchLater
      "following" -> Route.Following
      else -> null
    }
  }
}
