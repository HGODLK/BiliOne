package com.biliss.core.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime

/** 排查画面问题用：调试包里可以强制视频软解，或记下解码器的一举一动。 */
object DecoderDebug {
  /** 只影响之后新建的解码器。 */
  @Volatile var softwareVideo = false
  @Volatile var trace = false
}

/** 只记解码器名、规格和换流方式，不碰播放地址。 */
@OptIn(UnstableApi::class)
internal class DecoderTrace : AnalyticsListener {
  private fun log(time: EventTime, text: String) {
    if (DecoderDebug.trace) Log.i("DecoderTrace", "${time.eventPlaybackPositionMs}ms $text")
  }

  override fun onVideoDecoderInitialized(eventTime: EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) =
    log(eventTime, "新建 $decoderName 用时 $initializationDurationMs")

  override fun onVideoDecoderReleased(eventTime: EventTime, decoderName: String) = log(eventTime, "释放 $decoderName")

  override fun onVideoInputFormatChanged(eventTime: EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) =
    log(eventTime, "输入 ${format.id} ${format.width}x${format.height} ${format.codecs} 复用=${decoderReuseEvaluation?.result} 原因=${decoderReuseEvaluation?.discardReasons}")

  override fun onDroppedVideoFrames(eventTime: EventTime, droppedFrames: Int, elapsedMs: Long) = log(eventTime, "丢帧 $droppedFrames")

  override fun onRenderedFirstFrame(eventTime: EventTime, output: Any, renderTimeMs: Long) = log(eventTime, "首帧")

  override fun onSurfaceSizeChanged(eventTime: EventTime, width: Int, height: Int) = log(eventTime, "画布 ${width}x$height")

  override fun onVideoCodecError(eventTime: EventTime, videoCodecError: Exception) = log(eventTime, "解码出错 ${videoCodecError.javaClass.simpleName}")
}
