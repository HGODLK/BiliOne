package com.biliss.core.navigation

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.biliss.core.design.CoverImage
import com.biliss.core.design.SharpCover
import com.biliss.core.design.fullVideoSheet
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionCorners
import com.biliss.core.motion.flightCorners
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 页面里接收共享封面或头像的位置。 */
@Stable
class SharedArtworkState {
  internal var target by mutableStateOf<Rect?>(null)
  internal var corner by mutableStateOf(0f)
  internal var fade by mutableStateOf(0f)
}

@Composable
fun rememberSharedArtwork() = remember { SharedArtworkState() }

/** 封面底部化进页面：只盖页面底色，不动图片本身。末端留 1dp 实色，和底色之间不会露缝。 */
fun Modifier.artworkFade(color: Color, amount: () -> Float): Modifier = drawWithContent {
  drawContent()
  drawPlaylistArtworkFade(Rect(Offset.Zero, size), color, amount())
}

/** 挂在页面自己的封面上：登记落点，飞行期间隐藏，由 [FlyingPlaylistArtwork] 代画。[fade] 是落位后底部的渐隐程度。 */
fun Modifier.sharedArtworkTarget(state: SharedArtworkState, cornerPx: Float, fade: Float = 0f): Modifier = composed {
  val frame = LocalPageFrame.current
  frame?.Landing()
  onGloballyPositioned {
    state.fade = fade
    state.target = frame?.boundsOf(it) ?: it.boundsInRoot()
    state.corner = cornerPx
  }.graphicsLayer { alpha = if (frame != null && state.target != null && frame.artworkFlying) 0f else 1f }
}

/** 声明这一页的封面怎么飞，由展开层画在整页之上。[width]、[height] 与列表请求尺寸一致才能命中缓存；[sharp] 再叠一张高清图，落到大图上不会突然变清楚。 */
@Composable
fun FlyingPlaylistArtwork(state: SharedArtworkState, url: String, width: Int = 672, height: Int = 378, sharp: Boolean = false,
  preview: (@Composable () -> Unit)? = null,
) {
  val frame = LocalPageFrame.current ?: return
  val currentPreview = rememberUpdatedState(preview)
  DisposableEffect(frame, state, url, width, height, sharp) {
    val own: @Composable () -> Unit = {
      ArtworkLayer(frame, state, url, width, height, sharp)
      // 预览一直挂在同一个位置，收回时在飞行封面上面交接，不再额外套正文的位移和淡出。
      currentPreview.value?.invoke()
    }
    frame.flying = own
    onDispose { if (frame.flying === own) frame.flying = null }
  }
}

/**
 * 飞行层始终挂着，和来源、目标在同一帧切换，不会露出页面底色。图只排一次，途中只平移、缩放、裁剪，全用小数。
 *
 * 参考 MusicOne FlyingPlaylistArtwork.kt 29-98 行。
 * 改动：封面不是方的，按完整画面居中裁；底下垫着卡片上原来那张，图还没解码出来也不会空一下。
 */
@Composable
private fun ArtworkLayer(frame: PageFrame<*>, state: SharedArtworkState, url: String, width: Int, height: Int, sharp: Boolean) {
  val current = state.target ?: return
  if (!frame.landing) return
  val motion = frame.motion
  // 参考 MusicOne PageMotion.kt 258–261 行、FlyingPlaylistArtwork.kt 49–55 行。
  // 收藏夹第一次排版可能还没拿到最终列表宽度。打开时沿用目标实时布局，
  // 收回才固定滚动前的落点，避免最后一帧切到不同尺寸。
  val returning = motion.moving && (!motion.wantsOpen || frame.pull.active)
  val captured = remember(frame, motion.moving, returning) { current }
  val target = if (returning || motion.moving && frame.route !is Route.Folder) captured else current
  val paper = MaterialTheme.colorScheme.background
  val rect = { frame.artworkBounds(target) }
  Box(Modifier.fillMaxSize().graphicsLayer {
    alpha = if (frame.artworkFlying) frame.artworkAlpha() else 0f
    val end = MotionAnchor(target, state.corner)
    shape = PlacedShape(rect(), flightCorners(frame.origin ?: end, end, rect(), motion.value))
    clip = true
  }.drawWithContent {
    val area = rect()
    drawSource(frame, area)
    drawContent()
    drawPlaylistArtworkFade(area, paper, state.fade * motion.value.coerceIn(0f, 1f))
  }) {
    val sheetSize = if (frame.route is Route.Folder) {
      Size(com.biliss.core.design.videoSheetWidth(target.width.roundToInt(), target.height.roundToInt()).toFloat(), target.height)
    } else target.size
    val ratio = if (frame.route is Route.Folder) sheetSize.width / sheetSize.height.coerceAtLeast(1f) else width / height.toFloat()
    Box(Modifier.covering(ratio, sheetSize, rect).graphicsLayer {
      // 原卡片和大图的比例可能不同，收回最后一帧完全交给原图层，避免重新居中裁切。
      val source = frame.picture
      alpha = if (frame.route is Route.Folder && source != null && !source.isReleased && source.size.width > 0)
        motion.value.coerceIn(0f, 1f) else 1f
    }) {
      if (sharp) SharpCover(url, background = false)
      else CoverImage(url, Modifier.fillMaxSize(), width, height, background = false)
    }
  }
}

/** 来源那张卡片上原本的画面，按同样的裁法铺满 [area]，垫在飞行的那张底下。 */
fun DrawScope.drawSource(frame: PageFrame<*>, area: Rect, opacity: Float = 1f) {
  if (opacity <= 0f) return
  val sheet = frame.picture?.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 } ?: return
  val grown = maxOf(area.width / sheet.size.width, area.height / sheet.size.height)
  sheet.alpha = opacity.coerceIn(0f, 1f)
  withTransform({
    clipRect(area.left, area.top, area.right, area.bottom)
    translate(area.center.x - sheet.size.width * grown / 2, area.center.y - sheet.size.height * grown / 2)
    scale(grown, grown, Offset.Zero)
  }) { drawLayer(sheet) }
}

/**
 * 按 [ratio] 的完整画面排一次版，大小够盖住 [base]，之后只用浮点缩放盖满 [area]，居中裁掉多出来的。
 * 和图片自己居中裁切的结果完全一致，所以起飞、落地那一帧都接得上。
 */
fun Modifier.covering(ratio: Float, base: Size, area: () -> Rect): Modifier = layout { measurable, constraints ->
  val w = ceil(maxOf(base.width, base.height * ratio)).toInt().coerceAtLeast(1)
  val h = ceil(w / ratio).toInt().coerceAtLeast(1)
  val placeable = measurable.measure(Constraints.fixed(w, h))
  layout(constraints.maxWidth, constraints.maxHeight) {
    placeable.placeWithLayer(0, 0) {
      val room = area()
      val grown = maxOf(room.width / w, room.height / h)
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = grown
      scaleY = grown
      translationX = room.center.x - w * grown / 2
      translationY = room.center.y - h * grown / 2
    }
  }
}

/** 封面底部化进页面。参考 MusicOne FlyingPlaylistArtwork.kt 100-109 行，没有改动。 */
private fun DrawScope.drawPlaylistArtworkFade(area: Rect, color: Color, fade: Float) {
  if (fade <= .001f) return
  val end = area.bottom - 1.dp.toPx()
  val start = minOf(area.bottom - area.height * .35f * fade, end - 1f)
  drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = fade)), start, end), Offset(area.left, start), Size(area.width, area.bottom - start))
}

/** 摆在大画布里某个位置上的圆角矩形。 */
private class PlacedShape(private val area: Rect, private val corners: MotionCorners) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(corners.outline(area))
}

/** 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。收藏夹静止和飞行时都用同一张完整宽图居中裁切。 */
@Composable
fun FolderArtwork(url: String) {
  Box(Modifier.fillMaxSize().graphicsLayer { clip = true }.fullVideoSheet()) { SharpCover(url) }
}
