package com.biliss.core.player

import android.content.Context
import android.util.Log
import androidx.media3.common.Player
import com.biliss.core.bili.BiliReportApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 播放中每 2 秒存一次本地进度、每 10 秒上报一次；暂停、切换和停止时各补一次。 */
internal class ProgressReporter(
  private val context: Context,
  private val scope: CoroutineScope,
  private val player: () -> Player?,
) {
  private var job: Job? = null
  private var identity: PlaybackIdentity? = null
  private var key: String? = null
  private var durationMs = 0L
  private var started = false
  private var startedAt = 0L

  fun attach(identity: PlaybackIdentity, durationMs: Long) {
    this.identity = identity
    this.durationMs = durationMs
    started = false
  }

  /** 播放器里现在这份媒体的编号，防止把上一个视频的位置记到这一个头上。 */
  fun playing(key: String) {
    this.key = key
  }

  fun onPlayingChanged(playing: Boolean) {
    job?.cancel()
    if (!playing) return flush()
    if (!started) {
      started = true
      startedAt = System.currentTimeMillis() / 1000L
      identity?.takeIf { it.episodeId == 0L }?.let { report { BiliReportApi.reportPlaybackStart(it.aid, it.cid) } }
    }
    job = scope.launch {
      var ticks = 0
      while (isActive) {
        delay(LOCAL_INTERVAL_MS)
        save(requireReady = true, upload = ++ticks % UPLOAD_EVERY == 0)
      }
    }
  }

  fun flush() = save(requireReady = false, upload = true)

  fun detach() {
    job?.cancel()
    flush()
    identity = null
    key = null
  }

  private fun save(requireReady: Boolean, upload: Boolean) {
    val current = player() ?: return
    val target = identity ?: return
    val valid =
      isPlaybackSnapshotValid(key, current.currentMediaItem?.mediaId, current.playbackState, requireReady)
    if (!valid) return
    val position = current.currentPosition
    if (position <= 0L) return
    PlaybackProgressStore.save(context, target.aid, target.cid, position, durationMs)
    if (!upload) return
    if (target.episodeId == 0L) report { BiliReportApi.reportPlayback(target.aid, target.cid, position / 1000L) }
    else report {
      BiliReportApi.reportBangumiPlayback(target.aid, target.cid, target.episodeId, target.seasonId, position / 1000L, durationMs / 1000L, startedAt,
        target.seasonType.coerceAtLeast(1), playType = 2)
    }
  }

  private fun report(block: () -> Unit) {
    scope.launch(Dispatchers.IO) {
      runCatching(block).onFailure { Log.d("ProgressReporter", "上报未完成：${it.javaClass.simpleName}") }
    }
  }

  private companion object {
    const val LOCAL_INTERVAL_MS = 2_000L
    const val UPLOAD_EVERY = 5
  }
}
