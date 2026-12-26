package com.biliss.core.navigation

import com.biliss.core.design.LocalPicturePaper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import com.biliss.core.design.videoSheetWidth
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionPhase
import kotlinx.coroutines.delay

/** 把业务 id 转成当前层内唯一的来源 key。 */
@Composable
fun rememberSourceKey(section: String, id: String): String {
  val frame = LocalPageFrame.current
  return remember(frame, section, id) { "${frame?.id ?: 0L}/$section/$id" }
}

/**
 * 登记会飞进页面的封面或头像。它在天上时原处不绘制，画面录下来交给飞行的那一张：
 * 起飞时一模一样地从这里出发，返回时一点点化回来。
 */
fun Modifier.pageSource(key: String, cornerPx: Float, bottomPx: Float = cornerPx, fullVideo: Boolean = false): Modifier = composed {
  val stack = LocalPageStack.current ?: return@composed this
  then(SourceElement(stack, key, cornerPx, bottomPx, fullVideo))
}

private data class SourceElement(val stack: PageStack<Route>, val key: String, val corner: Float, val bottom: Float, val fullVideo: Boolean) : ModifierNodeElement<SourceNode>() {
  override fun create() = SourceNode(stack, key, corner, bottom, fullVideo)

  override fun update(node: SourceNode) {
    node.leave()
    node.stack = stack
    node.key = key
    node.corner = corner
    node.bottom = bottom
    node.fullVideo = fullVideo
    node.registerIfPlaced()
  }
}

internal class SourceNode(var stack: PageStack<Route>, var key: String, var corner: Float, var bottom: Float, var fullVideo: Boolean = false) :
  Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
  private var coordinates: LayoutCoordinates? = null
  private var layer: GraphicsLayer? = null

  // 懒列表复用节点时先挂载旧 key，再换成新 key。提前登记会覆盖同屏另一张卡的来源。
  fun registerIfPlaced() {
    if (isAttached && coordinates?.isAttached == true) stack.probes[key] = this
  }

  override fun onDetach() {
    leave()
    layer?.let(requireGraphicsContext()::releaseGraphicsLayer)
    layer = null
    coordinates = null
  }

  fun leave() {
    if (stack.probes[key] !== this) return
    stack.probes.remove(key)
    stack.sources.remove(key)
  }

  /** 现场测量：按下的卡片正缩着，起飞要从眼前的大小开始。 */
  fun anchor(requireVisible: Boolean = true): MotionAnchor? = coordinates?.takeIf { isAttached && it.isAttached }?.anchor(corner, bottom, requireVisible)

  /** 起飞前备好录画面的图层。 */
  fun picture(): GraphicsLayer? = if (!isAttached) null else layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it; invalidateDraw() }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    this.coordinates = coordinates
    registerIfPlaced()
    val anchor = anchor()
    if (anchor == null) stack.sources.remove(key) else stack.sources[key] = anchor
  }

  override fun ContentDrawScope.draw() {
    val taken = stack.frames.lastOrNull { it.landingKey == key && it.origin != null && it.landing }
    val sheet = layer
    if (taken == null || sheet == null) return drawContent()
    // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。手机锚点仍是窗口，录入完整宽图及原有渐变。
    val width = size.width.toInt()
    val height = size.height.toInt()
    val full = if (fullVideo) videoSheetWidth(width, height) else width
    val inset = (full - width) / 2f
    sheet.record(size = IntSize(full, height)) {
      translate(inset) { this@draw.drawContent() }
    }
    if (taken.motion.phase == MotionPhase.PREPARING) {
      sheet.alpha = 1f
      translate(-inset) { drawLayer(sheet) }
    }
  }
}

/** 从 [section] 里点开的内容收回原位、完全落稳以后，把它们的 id 交出来，列表再去重新排序。没落稳又点开别的，就等下次回来。 */
@Composable
fun OnReturned(section: String, onSettled: (List<String>) -> Unit) {
  val stack = requireStack()
  val frame = LocalPageFrame.current
  val prefix = rememberSourceKey(section, "")
  val settled = if (frame == null) stack.frames.isEmpty() else stack.top === frame && frame.motion.phase == MotionPhase.SHOWN
  val waiting = settled && stack.hasReturned(prefix)
  val action by rememberUpdatedState(onSettled)
  LaunchedEffect(waiting) {
    if (!waiting) return@LaunchedEffect
    delay(SETTLE_PAUSE_MS)
    action(stack.takeReturned(prefix))
  }
}

/** 落稳后停一拍再排序，看得清是哪张卡回来了。 */
private const val SETTLE_PAUSE_MS = 160L

/** 只要还露出一点就按完整位置飞；完全滚出屏幕才放弃共享元素。 */
internal fun LayoutCoordinates.anchor(corner: Float, bottom: Float, requireVisible: Boolean = true): MotionAnchor? {
  if (size.width <= 0 || size.height <= 0) return null
  if (requireVisible) {
    val visible = boundsInRoot()
    if (visible.width <= 1f || visible.height <= 1f) return null
  }
  val bounds = findRootCoordinates().localBoundingBoxOf(this, clipBounds = false)
  return MotionAnchor(bounds, corner, contentScale = bounds.width / size.width.coerceAtLeast(1), cornerBottom = bottom)
}

/** 页面自己的底色层，画在展开裁剪之内，不会在底色还没长满时先染到外面。 */
@Composable
fun PageBackdrop(content: @Composable () -> Unit) {
  val frame = LocalPageFrame.current ?: return content()
  // 背景实际在页面宿主下绘制，带上播放页自身的画面取色，不能读到宿主的空值。
  val paper = LocalPicturePaper.current
  val scene = remember(paper, content) {
    @Composable { CompositionLocalProvider(LocalPicturePaper provides paper) { content() } }
  }
  SideEffect { frame.backdrop = scene }
}
