package com.biliss.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

internal class MenuArtwork(val layer: GraphicsLayer) {
  var place: androidx.compose.ui.layout.LayoutCoordinates? = null
  var bounds by mutableStateOf(Rect.Zero)
  var visibleBounds by mutableStateOf(Rect.Zero)
}

internal val LocalMenuArtwork = staticCompositionLocalOf<MutableList<MenuArtwork>?> { null }

/** 参考 MusicOne MenuArtistArtwork.kt 81–113 行。保留原排版和触摸区域，实际内容在菜单表面之外绘制。 */
@Composable
fun Modifier.menuArtwork(): Modifier {
  val artwork = LocalMenuArtwork.current ?: return this
  val layer = rememberGraphicsLayer()
  val slot = remember(layer) { MenuArtwork(layer) }
  DisposableEffect(artwork, slot) {
    artwork.add(slot)
    onDispose { artwork.remove(slot) }
  }
  return onGloballyPositioned {
    slot.place = it
    val root = it.findRootCoordinates()
    slot.bounds = root.localBoundingBoxOf(it, clipBounds = false)
    slot.visibleBounds = root.localBoundingBoxOf(it, clipBounds = true)
  }.drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
  }
}

// 参考 MusicOne MenuArtistArtwork.kt 66–113 行和 MainSourcePlaylistSongMenu.kt 248 行。
// 菜单外单独绘制。头像和名字都沿用原行的排版图层，坐标相对整屏宿主，不能再减菜单的位置。
@Composable
internal fun MenuArtistArtworkOverlay(artwork: List<MenuArtwork>, host: androidx.compose.ui.layout.LayoutCoordinates?, held: MenuHandoff?) {
  Canvas(Modifier.fillMaxSize()) {
    if (host == null || !host.isAttached || held?.preparing?.invoke() == false) return@Canvas
    for (slot in artwork) {
      if (slot.visibleBounds.isEmpty || slot.bounds.isEmpty) continue
      val place = slot.place?.takeIf { it.isAttached } ?: continue
      val bounds = host.localBoundingBoxOf(place, clipBounds = false)
      val clip = host.localBoundingBoxOf(place, clipBounds = true)
      if (slot.layer.isReleased || bounds.isEmpty || clip.isEmpty) continue
      clipRect(clip.left, clip.top, clip.right, clip.bottom) {
        translate(bounds.left, bounds.top) { drawLayer(slot.layer) }
      }
    }
  }
}
