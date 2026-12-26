package com.biliss.core.playerui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.PlayerEngine

/** 摆在页面里的那块画面放什么；[route] 是点开它要去的播放页。 */
data class PanelVideo(val route: Route, val title: String, val note: String, val cover: String, val aspect: Float = 16f / 9f)

/**
 * 平板横屏收藏夹左边那块画面。和播放页用同一个播放器，点开、返回时只换归属，不重新加载。
 * 离开收藏夹就停，不会跟到别的页面去。
 */
@Stable
class PanelPlayer internal constructor(private val engine: PlayerEngine) {
  var video by mutableStateOf<PanelVideo?>(null)
    private set
  /** 换手那一刻的画面，新位置的第一帧出来之前先垫着。 */
  var still by mutableStateOf<Bitmap?>(null)
    private set
  /** 画面还在从播放页飞回来的路上，等它落稳再接着画。 */
  var landing by mutableStateOf(false)
    private set
  /** 摆在哪一页里。 */
  var host by mutableStateOf<String?>(null)
    private set

  val active: Boolean
    get() = engine.isActive(KEY)

  /** 播放页一开始往回缩就交过来，落稳了再 [land]。 */
  internal fun adopt(from: String, next: PanelVideo): Boolean {
    if (!engine.handOver(from, KEY, redraw = false)) return false
    still = null
    video = next
    landing = true
    return true
  }

  internal fun land(picture: Bitmap?) {
    if (!landing) return
    still = picture
    landing = false
  }

  /** 从这块画面点开的播放页把正在放的接过去；不是同一个就什么也不做。 */
  internal fun release(to: String, route: Route): Boolean {
    if (video?.route !== route || !active) return false
    still = engine.canvas.previewFrame(STILL_WIDTH)
    return engine.handOver(KEY, to)
  }

  /** 先摆上这个视频的封面，不放。 */
  fun rest(at: String, next: PanelVideo) {
    host = at
    video = next
    still = null
  }

  /** 那一页走了。 */
  fun vacate(at: String) {
    if (host != at) return
    engine.stop(KEY)
    video = null
    still = null
    landing = false
    host = null
  }

  fun start(next: PanelVideo, request: PlaybackRequest) {
    still = null
    video = next
    landing = false
    engine.load(request.copy(key = KEY))
  }

  fun toggle() = engine.togglePlay(KEY)

  fun pause() = engine.pause(KEY)

  companion object {
    const val KEY = "panel"
    internal const val STILL_WIDTH = 960
    @Volatile private var instance: PanelPlayer? = null

    fun get(context: Context): PanelPlayer = instance ?: synchronized(this) {
      instance ?: PanelPlayer(PlayerEngine.get(context)).also { instance = it }
    }
  }
}
