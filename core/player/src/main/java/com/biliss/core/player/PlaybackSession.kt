package com.biliss.core.player

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.Player

/** 系统媒体控件当前对应的播放来源。 */
class SessionSource(
  val player: Player,
  val fallbackArtist: String,
  val onTaskRemoved: () -> Unit = { player.pause() },
)

/** 播放器只发布来源，服务自己去取，双方不互相持有。 */
object PlaybackSession {
  @Volatile
  var source: SessionSource? = null
    private set

  fun publish(context: Context, next: SessionSource) {
    source?.takeIf { it.player !== next.player }?.player?.pause()
    source = next
    // 应用在后台时系统可能拒绝启动前台服务，播放本身不受影响。
    runCatching {
      ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
    }
  }

  fun withdraw(context: Context, player: Player) {
    if (source?.player !== player) return
    source = null
    context.stopService(Intent(context, PlaybackService::class.java))
  }
}
