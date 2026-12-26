package com.biliss.core.player

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.biliss.core.bili.live.BiliLiveApi
import com.biliss.core.bili.live.LiveStreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 列表页里的静音小预览，与正式播放器完全独立；离开页面立刻释放解码器。 */
@OptIn(UnstableApi::class)
class PreviewPlayer(private val context: Context, private val scope: CoroutineScope) {
  private val sources = MediaSources(context, "preview_dash")
  private val _shown = MutableStateFlow("")

  /** 已经出画的内容标识；出画前界面应继续显示封面。 */
  val shown: StateFlow<String> = _shown.asStateFlow()
  private var player: ExoPlayer? = null
  private var view: TextureView? = null
  private var job: Job? = null
  private var key = ""
  private var fail: () -> Unit = {}
  private var muted = true

  fun attach(target: TextureView) {
    view = target
    player?.setVideoTextureView(target)
  }

  fun detach(target: TextureView) {
    if (view !== target) return
    player?.clearVideoTextureView(target)
    view = null
  }

  /** 依次尝试各条线路，都不行就刷新地址，间隔逐渐拉长。 */
  fun playLive(roomId: Long) {
    val wanted = "live:$roomId"
    if (key == wanted && job?.isActive == true) return
    stop()
    key = wanted
    job = scope.launch {
      var attempt = 0
      var queue = emptyList<LiveStreamSource>()
      while (true) {
        try {
          if (queue.isEmpty()) queue = withContext(Dispatchers.IO) { BiliLiveApi.getPlayInfo(roomId, PREVIEW_QN).sources }
          val stream = queue.firstOrNull() ?: throw IllegalStateException("没有可用的预览流")
          queue = queue.drop(1)
          val failed = Job()
          fail = { failed.complete() }
          prepare().apply {
            setMediaSource(sources.live(wanted, roomId, stream, "", ""))
            prepare()
            play()
          }
          failed.join()
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          queue = emptyList()
        }
        _shown.value = ""
        if (queue.isEmpty()) delay(RETRY_MS[(attempt++).coerceAtMost(RETRY_MS.lastIndex)])
      }
    }
  }

  fun setMuted(value: Boolean) {
    muted = value
    player?.volume = if (value) 0f else 1f
  }

  fun stop() {
    job?.cancel()
    job = null
    key = ""
    fail = {}
    _shown.value = ""
    player?.release()
    player = null
  }

  private fun prepare(): ExoPlayer = player ?: ExoPlayer.Builder(context).build().also { created ->
    created.volume = if (muted) 0f else 1f
    view?.let(created::setVideoTextureView)
    created.addListener(object : Player.Listener {
      override fun onRenderedFirstFrame() {
        if (created.currentMediaItem?.mediaId == key) _shown.value = key
      }

      override fun onPlayerError(error: PlaybackException) = fail()
    })
    player = created
  }

  private companion object {
    const val PREVIEW_QN = 250
    val RETRY_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L)
  }
}
