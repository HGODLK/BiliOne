package com.biliss.core.playerui

import androidx.compose.runtime.rememberUpdatedState
import android.graphics.Bitmap
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.biliss.core.design.CoverImage
import com.biliss.core.design.Elevation
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.design.GlassPatch
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.LocalHostBackdrop
import com.biliss.core.design.PosterHeight
import com.biliss.core.design.PosterWidth
import com.biliss.core.design.glassBackdrop
import com.biliss.core.design.rememberGlassBackdrop
import com.biliss.core.motion.MotionCorners
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.covering
import com.biliss.core.player.PlayerEngine
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * 会飞的播放器舞台。外框每帧按 [rect] 摆放，视频始终以全屏尺寸解码铺设再整体缩放，
 * 直出层只平移和等比缩放。转屏期间交接帧和控件旋转，SurfaceView 留在原位置。
 */
@Composable
fun PlayerStage(
  engine: PlayerEngine,
  active: Boolean,
  coverUrl: String,
  coverVisible: () -> Float,
  host: Size,
  rect: () -> Rect,
  corners: () -> MotionCorners,
  /** 只缩放有效画面，氛围光和弹幕仍铺满舞台。 */
  pictureScale: () -> Float = { 1f },
  shadow: () -> Float = { 0f },
  /** 绕中心转过的角度。 */
  angle: () -> Float = { 0f },
  modifier: Modifier = Modifier,
  onAspect: (Float) -> Unit = {},
  /** 接口给出的画面比例，解码前就按它定好画布，出画后不用再改尺寸；不知道时为 null。 */
  expected: Float? = null,
  /** 全屏时画面两侧的亮度，0 为纯黑。 */
  surround: () -> Float = { 0f },
  /** 画面两边的光，给的是画面占的范围。 */
  glow: DrawScope.(Rect) -> Unit = {},
  /** 画面以外那几块的颜色；为 null 时是黑底上一层封面的光。 */
  paper: (() -> Color)? = null,
  /** 转屏前截下的一帧，盖着真画面；[steady] 以后淡掉，再叫 [onShotGone]。 */
  shot: Bitmap? = null,
  returnPicture: Bitmap? = null,
  onShotGone: () -> Unit = {},
  steady: Boolean = true,
  /** 画面在整个屏幕上的位置，给玻璃补画面用。 */
  under: () -> PoseArea = { PoseArea(rect(), angle()) },
  onMirror: (Boolean) -> Unit = {},
  /** 盖在封面上的来源画面，起飞、落地那一刻和卡片一模一样。 */
  source: DrawScope.(Rect) -> Unit = {},
  /** 换手时垫在画面下面的一帧。 */
  still: Bitmap? = null,
  /** 控件显示着，玻璃需要跟着画面更新。 */
  sampled: Boolean = false,
  menuScene: GlassBackdrop? = null,
  front: Boolean = true,
  /** 封面是竖版海报：始终用卡片上那一张，框变宽时上下一点点裁掉。 */
  tall: Boolean = false,
  overlay: @Composable BoxScope.() -> Unit,
) {
  var aspect by remember { mutableFloatStateOf(16f / 9f) }
  if (active) {
    remember(expected) { expected?.let { aspect = it; onAspect(it) } }
    DisposableEffect(engine) {
      val player = engine.player
      fun update(size: VideoSize) {
        if (size.width > 0 && size.height > 0) {
          aspect = size.width * size.pixelWidthHeightRatio / size.height
          onAspect(aspect)
        }
      }
      update(player.videoSize)
      val listener =
        object : Player.Listener {
          override fun onVideoSizeChanged(videoSize: VideoSize) = update(videoSize)
        }
      player.addListener(listener)
      onDispose { player.removeListener(listener) }
    }
  }
  val backdrop = rememberGlassBackdrop()
  val whole = LocalHostBackdrop.current.takeIf { front }
  val stage = modifier.frame(rect, angle, corners)
  // 参考 MusicOne MainSourceHomeComponents.kt 314 行、MainSourcePlaylistEditorOverlay.kt 148 行。
  // 仅底层使用系统投影，直出层、交接帧和控件不重复叠加。
  Box(modifier.frame(rect, angle, corners, shadow).drawBehind { drawRect(paper?.invoke() ?: Color.Black) }) {
    if (paper == null) CoverImage(coverUrl, Modifier.fillMaxSize().graphicsLayer { alpha = surround() }, 32, 18, background = false)
    Box(Modifier.fillMaxSize().drawBehind { rect().size.let { glow(fitArea(Rect(Offset.Zero, it), aspect, pictureScale())) } })
  }
  if (active) {
    // 独立于旋转图层。中间帧不重复提交旋转包围框给系统合成器。
    val parked = remember { arrayOf(rect()) }
    val parkedScale = remember { floatArrayOf(1f) }
    val surfaceArea = {
      if (angle() == 0f && returnPicture == null) parked[0] = rect()
      parked[0]
    }
    val surfaceScale = {
      if (angle() == 0f && returnPicture == null) parkedScale[0] = pictureScale()
      parkedScale[0]
    }
    Box(modifier.frame(surfaceArea, { 0f }, corners).drawWithContent {
      if (angle() == 0f && returnPicture == null) drawContent()
    }) {
      // 圆角只裁舞台，刘海避让缩放内部画面，和转屏静帧保持一致。
      Box(Modifier.fillMaxSize().scalePicture(surfaceScale)) {
        VideoSurface(engine, Modifier.fitted(canvasSize(host, aspect)) { surfaceArea().size }, still)
      }
    }
  }
  Box(stage) {
    if (sampled && active && shot == null && returnPicture == null) MirrorPicture(engine, { fitArea(Rect(Offset.Zero, rect().size), aspect, pictureScale()) }, { under().let { fitArea(it.rect, aspect, pictureScale()) to it.angle } }, backdrop, whole, menuScene, onMirror)
    Box(Modifier.fillMaxSize().glassBackdrop(backdrop, sampled)) {
      // 与直出层共用中心和比例，旋转交接时保持画面边缘一致。
      Box(Modifier.fillMaxSize().scalePicture(pictureScale)) {
        if (returnPicture != null) Still(returnPicture)
        else if (!active && still != null) Still(still)
        if (shot != null) FadingStill(shot, gone = steady, onGone = onShotGone)
        Curtain(engine, active)
      }
      Box(Modifier.fillMaxSize().graphicsLayer { alpha = coverVisible() }.drawWithContent {
        drawContent()
        source(Rect(Offset.Zero, rect().size))
      }) { StageCover(coverUrl, tall, host) { Rect(Offset.Zero, rect().size) } }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { shot != null || returnPicture != null || it.patch != null }) { overlay() }
  }
}

private fun Modifier.scalePicture(scale: () -> Float): Modifier = graphicsLayer {
  val value = scale()
  scaleX = value
  scaleY = value
}

/** 舞台在屏幕上的框和转过的角度。 */
class PoseArea(val rect: Rect, val angle: Float)

/** 比例为 [aspect] 的画面居中放进 [room] 以后占的范围。 */
internal fun fitArea(room: Rect, aspect: Float, scale: Float = 1f): Rect {
  val width = minOf(room.width, room.height * aspect) * scale
  val height = width / aspect.coerceAtLeast(.01f)
  return Rect(Offset(room.center.x - width / 2, room.center.y - height / 2), Size(width, height))
}

/** 直接交给系统显示的画面录不进玻璃的取景：控件露着的时候每秒另取十几张小图补上，收起就停。 */
@Composable
private fun MirrorPicture(engine: PlayerEngine, inside: () -> Rect, screen: () -> Pair<Rect, Float>, own: GlassBackdrop, whole: GlassBackdrop?, menuScene: GlassBackdrop?, onMirror: (Boolean) -> Unit) {
  // 参考 MusicOne PlayerRelatedMenuHost.kt 60–65 行。菜单取本页视频，根返回键只取栈顶视频。
  val localBounds by rememberUpdatedState(inside)
  val screenBounds by rememberUpdatedState(screen)
  DisposableEffect(own, whole, menuScene) {
    onDispose {
      own.patch = null
      whole?.patch = null
      menuScene?.patch = null
      onMirror(false)
    }
  }
  LaunchedEffect(own, whole, menuScene) {
    while (true) {
      engine.canvas.capture(MirrorWidth)?.asImageBitmap()?.let { picture ->
        own.patch = GlassPatch(picture, { localBounds() }) { 0f }
        val video = GlassPatch(picture, { screenBounds().first }) { screenBounds().second }
        whole?.patch = video
        menuScene?.patch = video
        onMirror(true)
      }
      delay(MirrorMillis)
    }
  }
}

private const val MirrorWidth = 192
private const val MirrorMillis = 50L

@Composable
private fun Still(picture: Bitmap, modifier: Modifier = Modifier) = Image(remember(picture) { picture.asImageBitmap() }, null, modifier.fillMaxSize(), contentScale = ContentScale.Fit)

/** 盖着真画面的一帧；[gone] 以后再留几帧，等底下画好，原地淡掉。 */
@Composable
private fun FadingStill(picture: Bitmap, gone: Boolean, onGone: () -> Unit) {
  val shown = remember(picture) { Animatable(1f) }
  LaunchedEffect(picture, gone) {
    if (!gone) return@LaunchedEffect shown.snapTo(1f)
    repeat(4) { withFrameNanos { } }
    delay(80)
    shown.animateTo(0f, motionTween(Pace.TOUCH))
    onGone()
  }
  Still(picture, Modifier.graphicsLayer { alpha = shown.value })
}

/** 封面只按整张排一次版，框怎么变都只是缩放和裁切。竖版海报始终用卡片上那一张，框变宽时上下一点点裁掉。 */
@Composable
private fun StageCover(url: String, tall: Boolean, host: Size, area: () -> Rect) {
  val ratio = if (tall) PosterWidth / PosterHeight.toFloat() else 16f / 9f
  Box(Modifier.covering(ratio, Size(host.minDimension, host.minDimension / ratio), area)) {
    if (tall) {
      CoverImage(url, Modifier.fillMaxSize(), PosterWidth, PosterHeight, crop = false)
      CoverImage(url, Modifier.fillMaxSize(), PosterWidth * 2, PosterHeight * 2, crop = false, background = false)
    } else CoverImage(url, Modifier.fillMaxSize())
  }
}

/** 从后台回来时盖着离开前那一帧，等新画面出来再原地淡掉。 */
@Composable
private fun Curtain(engine: PlayerEngine, active: Boolean) {
  val now by engine.curtain.collectAsStateWithLifecycle()
  var held by remember { mutableStateOf<Bitmap?>(null) }
  val shown = remember { Animatable(0f) }
  LaunchedEffect(now, active) {
    if (now != null && active) {
      held = now
      shown.snapTo(1f)
    } else if (held != null) {
      shown.animateTo(0f, motionTween())
      held = null
    }
  }
  val picture = (if (active) now else null) ?: held ?: return
  Still(picture, Modifier.graphicsLayer { alpha = if (now != null) 1f else shown.value })
}

/** 底栏里那一格：和播放页同一块画布、同一个解码尺寸，只是整体缩小。 */
@Composable
fun PanelStage(engine: PlayerEngine, fallbackAspect: Float, still: Bitmap?, modifier: Modifier = Modifier) {
  val player = engine.player
  var videoSize by remember(player) { mutableStateOf(player.videoSize) }
  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onVideoSizeChanged(size: VideoSize) { videoSize = size }
    }
    player.addListener(listener)
    videoSize = player.videoSize
    onDispose { player.removeListener(listener) }
  }
  val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
    videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
  } else fallbackAspect
  val window = LocalWindowInfo.current.containerSize
  Box(modifier.background(Color.Black)) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preview = remember(context, engine) { TextureView(context) }
    val base = canvasSize(Size(window.width.toFloat(), window.height.toFloat()), aspect)
    AndroidView(factory = { preview }, modifier = Modifier.fitted(base, null))
    HandoffFrame(engine, preview, still)
    DisposableEffect(engine, preview) {
      engine.canvas.attachPreview(preview)
      onDispose { engine.canvas.detachPreview(preview) }
    }
    Curtain(engine, true)
  }
}

/** 按 [base] 排版再整体缩进 [area]（不给就是自己的格子），视图尺寸始终不变。 */
private fun Modifier.fitted(base: Size, area: (() -> Size)?): Modifier = layout { measurable, constraints ->
  val w = base.width.roundToInt().coerceAtLeast(1)
  val h = base.height.roundToInt().coerceAtLeast(1)
  val placeable = measurable.measure(Constraints.fixed(w, h))
  layout(constraints.maxWidth, constraints.maxHeight) {
    placeable.placeWithLayer(0, 0) {
      val room = area?.invoke() ?: Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
      val scale = minOf(room.width / w, room.height / h)
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = scale
      scaleY = scale
      translationX = (room.width - w * scale) / 2f
      translationY = (room.height - h * scale) / 2f
    }
  }
}

private class StageShape(private val corners: MotionCorners, private val area: Size) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
    Outline.Rounded(corners.outline(Rect(Offset.Zero, area)))
}

/** 在布局阶段读取动画状态，只重新摆放这一层，不引发页面重组。 */
private fun Modifier.frame(rect: () -> Rect, angle: () -> Float, corners: () -> MotionCorners, shadow: (() -> Float)? = null): Modifier = layout { measurable, constraints ->
  // 位置、旋转中心和裁切必须取测量时的同一帧。退出全屏时不能用新框裁旧尺寸。
  val area = rect()
  val turn = angle()
  val outline = StageShape(corners(), area.size)
  val placeable =
    measurable.measure(
      Constraints.fixed(ceil(area.width).toInt().coerceAtLeast(0), ceil(area.height).toInt().coerceAtLeast(0))
    )
  layout(constraints.maxWidth, constraints.maxHeight) {
    placeable.placeWithLayer(0, 0) {
      shape = outline
      if (shadow != null) {
        shadowElevation = Elevation.Player.toPx() * shadow()
        ambientShadowColor = Color.Black.copy(alpha = .38f)
        spotShadowColor = Color.Black.copy(alpha = .55f)
      }
      clip = true
      translationX = area.left
      translationY = area.top
      // 像素框取整放大过一点，仍绕真正的中心转。
      transformOrigin = TransformOrigin(area.width / 2 / placeable.width.coerceAtLeast(1), area.height / 2 / placeable.height.coerceAtLeast(1))
      rotationZ = turn
    }
  }
}

/** 只在宿主交接时重新绑定，画质和亮度的变化不再拆视图。 */
@Composable
private fun VideoSurface(engine: PlayerEngine, modifier: Modifier, still: Bitmap?) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val view = remember(context, engine) { SurfaceView(context) }
  AndroidView(factory = { view }, modifier = modifier)
  HandoffFrame(engine, view, still)
  DisposableEffect(engine, view) {
    engine.canvas.attach(view)
    onDispose { engine.canvas.detach(view) }
  }
}

/** 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。预览和直出切换后等新宿主首帧。 */
@Composable
private fun HandoffFrame(engine: PlayerEngine, view: android.view.View, still: Bitmap?) {
  if (still == null) return
  var updated by remember(view) { mutableStateOf(false) }
  DisposableEffect(engine, view) {
    val listener = object : Player.Listener {
      override fun onRenderedFirstFrame() {
        updated = true
      }
    }
    engine.player.addListener(listener)
    onDispose { engine.player.removeListener(listener) }
  }
  var done by remember(view, still) { mutableStateOf(false) }
  if (!done) FadingStill(still, updated) { done = true }
}
