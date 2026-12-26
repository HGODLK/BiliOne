package com.biliss.core.design

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ViewerImage(val url: String, val width: Int = 0, val height: Int = 0) {
  /** 只看图片自己的比例：竖得过头、整张放进屏幕就看不清字的才算。手机截图都不到这个比例。 */
  val long: Boolean
    get() = width > 0 && height > width * 2.5f
}

/** 一组缩略图。它们记着自己此刻在哪、多圆、已经显示着的那张图，查看器从这里起飞，也落回这里。 */
@Stable
class ViewerThumbs {
  internal val spots = HashMap<Int, ThumbSpot>()
}

internal class ThumbSpot(val corner: Float) {
  var place: LayoutCoordinates? = null
  var bitmap: Bitmap? = null

  /** 完整的位置；已经不在屏幕上就是 null。 */
  fun bounds(): Rect? {
    val item = place?.takeIf { it.isAttached } ?: return null
    val seen = item.boundsInRoot()
    if (seen.width < 1f || seen.height < 1f) return null
    return item.findRootCoordinates().localBoundingBoxOf(item, clipBounds = false)
  }
}

/** 全应用共用的图片查看器：从缩略图展开，可缩放、左右切换、下拉关闭、保存原图。 */
@Stable
class ImageViewerState {
  internal var session by mutableStateOf<Session?>(null)

  internal class Session(val images: List<ViewerImage>, index: Int, val thumbs: ViewerThumbs?) {
    var current by mutableIntStateOf(index)
  }

  fun open(images: List<ViewerImage>, index: Int = 0, thumbs: ViewerThumbs? = null) {
    if (images.isNotEmpty() && session == null) session = Session(images, index.coerceIn(images.indices), thumbs)
  }

  internal fun holds(thumbs: ViewerThumbs, index: Int) = session?.let { it.thumbs === thumbs && it.current == index } == true
}

val LocalImageViewer = staticCompositionLocalOf<ImageViewerState> { error("缺少 ImageViewerHost") }

/**
 * 能放大查看的缩略图。点开后原位先空着，图从这里长出去；整张取来自己裁，放大时裁掉的部分才能慢慢露出来。
 * 长图显示最上面一截。
 */
@Composable
fun ViewerThumb(images: List<ViewerImage>, index: Int, thumbs: ViewerThumbs, modifier: Modifier = Modifier, corner: Dp = Corner.Thumb, width: Int = 480) {
  val viewer = LocalImageViewer.current
  val image = images[index]
  val radius = with(LocalDensity.current) { corner.toPx() }
  val spot = remember(thumbs, index, radius) { ThumbSpot(radius) }
  Box(modifier.registerThumb(thumbs, index, spot).pressable { viewer.open(images, index, thumbs) }.drawWithContent { if (!viewer.holds(thumbs, index)) drawContent() }
    .clip(RoundedCornerShape(corner))) {
    CoverImage(image.url, Modifier.matchParentSize(), width, if (image.long) width * 5 else width * 2, crop = false, alignment = if (image.long) Alignment.TopCenter else Alignment.Center) { spot.bitmap = it }
    if (image.long) Tag("长图", Color.Black, Modifier.align(Alignment.BottomEnd).padding(6.dp), solid = true)
  }
}

private fun Modifier.registerThumb(thumbs: ViewerThumbs, index: Int, spot: ThumbSpot): Modifier = composed {
  androidx.compose.runtime.DisposableEffect(thumbs, index, spot) {
    thumbs.spots[index] = spot
    onDispose { if (thumbs.spots[index] === spot) thumbs.spots.remove(index) }
  }
  onGloballyPositioned { spot.place = it }
}

@Composable
fun ImageViewerHost(state: ImageViewerState) {
  val session = state.session ?: return
  androidx.compose.runtime.key(session) { Viewer(session) { state.session = null } }
}

@Composable
private fun Viewer(session: ImageViewerState.Session, onClosed: () -> Unit) {
  val progress = remember { Animatable(0f) }
  // 按钮不等图落稳，和它一起走，从各自靠着的边滑进来。
  val chrome = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val overlay = LocalOverlay.current
  val pager = rememberPagerState(session.current) { session.images.size }
  var closing by remember { mutableStateOf(false) }
  /** 起飞和落地各认一次缩略图；为 null 时原地淡入淡出。 */
  var spot by remember { mutableStateOf(session.thumbs?.spots?.get(session.current)?.landing()) }
  LaunchedEffect(Unit) {
    launch { chrome.animateTo(1f, motionTween()) }
    progress.animateTo(1f, motionTween())
  }
  LaunchedEffect(pager) { androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { session.current = it } }
  fun close() {
    if (closing) return
    closing = true
    spot = session.thumbs?.spots?.get(pager.currentPage)?.landing()
    scope.launch { chrome.animateTo(0f, motionTween()) }
    scope.launch {
      progress.animateTo(0f, motionTween())
      onClosed()
    }
  }
  BackHandler(onBack = ::close)
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val host = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val density = LocalDensity.current.density
    val stages = remember(host) { session.images.map { ImageStage(it, host, density) } }
    stages.forEachIndexed { index, stage -> if (stage.preview == null) stage.preview = session.thumbs?.spots?.get(index)?.bitmap }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = progress.value * (1f - (stages[pager.currentPage].pulled / host.height).coerceIn(0f, .7f))) })
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, userScrollEnabled = !closing) { page ->
      ImageStageView(stages[page], { progress.value }, spot.takeIf { page == pager.currentPage }, enabled = !closing && page == pager.currentPage, onClose = ::close)
    }
    Box(Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp)) {
      GlassIconButton(Icons.Rounded.Close, "关闭", ::close, Modifier.graphicsLayer { translationX = -(1f - chrome.value) * 96.dp.toPx() })
      if (session.images.size > 1) Text("${pager.currentPage + 1} / ${session.images.size}", Modifier.align(Alignment.Center).graphicsLayer { translationY = -(1f - chrome.value) * 120.dp.toPx() },
        color = Color.White, style = MaterialTheme.typography.titleSmall)
      GlassIconButton(Icons.Rounded.Download, "保存原图", {
        val url = session.images[pager.currentPage].url
        scope.launch {
          val saved = runCatching { withContext(Dispatchers.IO) { saveOriginal(context, url) } }
          overlay.toast(saved.getOrNull() ?: "保存失败，请重试")
        }
      }, Modifier.align(Alignment.CenterEnd).graphicsLayer { translationX = (1f - chrome.value) * 96.dp.toPx() })
    }
  }
}

/** 起飞或落地那一刻的位置和圆角。 */
internal class ThumbLanding(val bounds: Rect, val corner: Float)

private fun ThumbSpot.landing(): ThumbLanding? = bounds()?.let { ThumbLanding(it, corner) }
