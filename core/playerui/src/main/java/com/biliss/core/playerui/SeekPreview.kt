package com.biliss.core.playerui

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.SeekFrames
import com.biliss.core.design.Corner
import com.biliss.core.design.GlassTone
import com.biliss.core.design.formatDuration
import com.biliss.core.design.glass
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 拖进度时画面中间的小图和时间。手指上滑到取消区，小图缩小变淡，松手回原位。没有缩略图的视频只显示时间。 */
@Composable
internal fun BoxScope.SeekPreview(controller: PlayerController) {
  val clock = controller.clock
  val seeking = controller.seeking
  val shown by animateFloatAsState(if (seeking) 1f else 0f, motionTween(Pace.TOUCH), label = "seekPreview")
  val dropping by animateFloatAsState(if (controller.seekCancelling) 1f else 0f, motionTween(), label = "seekCancel")
  val frames = rememberSeekFrames(controller, seeking)
  if (!seeking && shown == 0f) return
  // 松手后时间会跳回实际位置，淡出途中保持最后看到的那一刻。
  var at by remember { mutableLongStateOf(clock.shownMs) }
  if (seeking) at = clock.shownMs
  val bitmap = rememberSheet(frames, at)
  Column(Modifier.align(Alignment.Center).graphicsLayer {
    alpha = shown * (1f - .5f * dropping)
    val scale = (.92f + .08f * shown) * (1f - .3f * dropping)
    scaleX = scale
    scaleY = scale
  }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    if (frames != null) {
      val width = if (controller.roomy) 216.dp else 144.dp
      val shape = RoundedCornerShape(Corner.Card)
      Canvas(Modifier.size(width, width * (frames.height / frames.width.toFloat())).clip(shape).background(Color.Black)) {
        val frame = frames.at(at)
        bitmap?.let {
          drawImage(it, IntOffset(frame.column * frames.width, frame.row * frames.height), IntSize(frames.width, frames.height),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
        }
      }
    }
    Column(Modifier.glass(RoundedCornerShape(Corner.Card), GlassTone.MEDIA).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
      Text(if (controller.seekCancelling) "松手回到原位" else "${formatDuration(at / 1000)} / ${formatDuration(clock.durationMs / 1000)}",
        color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1)
      if (!controller.controlsVisible) Box(Modifier.size(140.dp, 3.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .22f), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth((at / clock.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)).background(MaterialTheme.colorScheme.onSurface, CircleShape))
      }
    }
  }
}

/** 第一次拖进度才去取，每集只取一次；取不到就只显示时间。 */
@Composable
private fun rememberSeekFrames(controller: PlayerController, seeking: Boolean): SeekFrames? {
  val snapshot = controller.ownedSnapshot()
  val identity = snapshot?.identity
  var asked by remember(identity) { mutableStateOf(false) }
  var frames by remember(identity) { mutableStateOf<SeekFrames?>(null) }
  if (seeking) asked = true
  LaunchedEffect(identity, asked) {
    if (!asked || identity == null || snapshot.offline) return@LaunchedEffect
    frames = try {
      withContext(Dispatchers.IO) { BiliVideoApi.getSeekFrames(identity.bvid, identity.aid, identity.cid) }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
  }
  return frames
}

/** 当前这一格所在的大图；换图时先留着上一张，不闪黑。 */
@Composable
private fun rememberSheet(frames: SeekFrames?, at: Long): ImageBitmap? {
  val context = LocalContext.current
  var sheet by remember(frames) { mutableStateOf<ImageBitmap?>(null) }
  val url = frames?.let { it.sheets.getOrNull(it.at(at).sheet) }
  LaunchedEffect(url) { if (url != null) loadSheet(context, url)?.let { sheet = it } }
  return sheet
}

private suspend fun loadSheet(context: Context, url: String): ImageBitmap? {
  val request = ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).allowHardware(false).build()
  return SingletonImageLoader.get(context).execute(request).image?.toBitmap()?.asImageBitmap()
}
