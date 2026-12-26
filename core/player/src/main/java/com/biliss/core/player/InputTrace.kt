package com.biliss.core.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import java.util.zip.CRC32

/*
 * 画面变绿时用来分清是数据坏了还是解码坏了：同一视频播两次，
 * 时间戳相同的样本校验值也应相同；不同就再往上对取流的数据块。只在调试开关打开时启用。
 */

/** 记下送进解码器的每个样本，以及被丢掉没送的样本。 */
@OptIn(UnstableApi::class)
internal class InputTraceRenderer(
  context: Context,
  adapter: MediaCodecAdapter.Factory,
  selector: MediaCodecSelector,
  fallback: Boolean,
  handler: Handler,
  listener: VideoRendererEventListener,
  joiningTimeMs: Long,
) : MediaCodecVideoRenderer(
  Builder(context).setCodecAdapterFactory(adapter).setMediaCodecSelector(selector).setAllowedJoiningTimeMs(joiningTimeMs).setEnableDecoderFallback(fallback)
    .setEventHandler(handler).setEventListener(listener).setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
) {
  override fun onQueueInputBuffer(buffer: DecoderInputBuffer) {
    val data = buffer.data?.duplicate()
    if (data != null) {
      val size = data.remaining()
      Log.i(TAG, "样本 ${buffer.timeUs} $size ${CRC32().apply { update(data) }.value.toString(16)}${if (buffer.isKeyFrame) " 关键帧" else ""}")
    }
    super.onQueueInputBuffer(buffer)
  }

  override fun shouldDiscardDecoderInputBuffer(buffer: DecoderInputBuffer): Boolean = super.shouldDiscardDecoderInputBuffer(buffer).also {
    if (it) Log.i(TAG, "弃样本 ${buffer.timeUs}")
  }
}

/** 按文件内的绝对位置，每 64KB 记一次校验值；地址只记路径的散列。 */
@OptIn(UnstableApi::class)
internal class InputTraceSource(private val source: DataSource, private val name: String) : DataSource by source {
  private var file = ""
  private var position = 0L
  private var whole = false
  private val crc = CRC32()

  override fun open(spec: DataSpec): Long {
    file = Integer.toHexString(spec.uri.encodedPath.orEmpty().hashCode())
    position = spec.position
    whole = position % BLOCK == 0L
    crc.reset()
    val length = source.open(spec)
    Log.i(TAG, "$name $file 打开 $position 请求 ${spec.length} 得到 $length")
    return length
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    val count = source.read(buffer, offset, length)
    var from = offset
    var left = count
    while (left > 0) {
      val take = minOf(left.toLong(), BLOCK - position % BLOCK).toInt()
      crc.update(buffer, from, take)
      position += take
      from += take
      left -= take
      if (position % BLOCK == 0L) {
        if (whole) Log.i(TAG, "$name $file 块 ${position / BLOCK - 1} ${crc.value.toString(16)}")
        whole = true
        crc.reset()
      }
    }
    return count
  }

  override fun addTransferListener(listener: TransferListener) = source.addTransferListener(listener)

  override fun getUri(): Uri? = source.uri

  override fun getResponseHeaders(): Map<String, List<String>> = source.responseHeaders

  private companion object {
    const val BLOCK = 65_536L
  }
}

private const val TAG = "InputTrace"
