package com.biliss.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

// 参考 MusicOne PlaylistToolbarOverlay.kt 13 行。控件仍在原处布局，只把绘制移到卡片外层。
class FloatingGlassLayers {
  internal val items = mutableStateListOf<FloatingItem>()
}

internal class FloatingItem(val layer: GraphicsLayer) {
  var shift by mutableStateOf(Offset.Zero)
  var at by mutableStateOf(Offset.Zero)
}

val LocalFloatingLayers = compositionLocalOf<FloatingGlassLayers?> { null }
val LocalCardProgress = compositionLocalOf<(() -> Float)?> { null }

/** 画完页面后再放回原控件。必须位于整屏取景之外，避免把玻璃录进自己的底图。 */
fun Modifier.aboveCards(layers: FloatingGlassLayers): Modifier = drawWithContent {
  drawContent()
  for (item in layers.items) {
    if (!item.layer.isReleased && item.layer.size.width > 0) {
      item.layer.translationX = item.at.x + item.shift.x
      item.layer.translationY = item.at.y + item.shift.y
      drawLayer(item.layer)
    }
  }
}

@Composable
fun FloatingGlass(modifier: Modifier, bottom: Boolean = false, side: Boolean = false, content: @Composable BoxScope.() -> Unit) {
  val layers = LocalFloatingLayers.current
  val progress = LocalCardProgress.current
  val layer = rememberGraphicsLayer()
  val item = remember(layer) { FloatingItem(layer) }
  val lifted = layers != null && progress != null
  if (lifted) DisposableEffect(layers, item) {
    checkNotNull(layers).items.add(item)
    onDispose { layers.items.remove(item) }
  }
  val capture = if (!lifted) Modifier else Modifier.onGloballyPositioned { item.at = it.positionInRoot() }
    .drawWithContent {
      val p = checkNotNull(progress).invoke().coerceIn(0f, 1f)
      layer.record { this@drawWithContent.drawContent() }
      // 与底部胶囊的让位共用页面进度，在顶部反向移动。
      layer.alpha = 1f - p
      item.shift = if (side) Offset(-size.width * .5f * p, 0f) else Offset(0f, minOf(size.height, 2f * ControlSize.Normal.toPx()) * .5f * p * if (bottom) 1f else -1f)
    }
  val source = if (lifted) LocalHostBackdrop.current else LocalGlassBackdrop.current
  CompositionLocalProvider(LocalGlassBackdrop provides source) { Box(modifier.then(capture), content = content) }
}
