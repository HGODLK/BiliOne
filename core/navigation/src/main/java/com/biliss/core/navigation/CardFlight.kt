package com.biliss.core.navigation

import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.TextUnit
import com.biliss.core.design.CardPart
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.motionSmooth

/*
 * 图文动态从列表里的卡片整张展开：渐变底长成整页，正文、头像、名字、图各走各的。
 * MusicOne 没有，用户说这个效果不错，单独保留；别的页面一律用 [FlyingPlaylistArtwork]。
 */

/** 起飞或返回那一刻去量整张卡；卡片滚出屏幕时给 null。 */
internal fun interface CardOrigin {
  fun capture(): CardFlight?
}

/** 一张正在变成页面的卡片。 */
@Stable
internal class CardFlight(val card: MotionAnchor, val colors: (() -> Pair<Color, Color>)?, val rest: FlyingPart?, val parts: Map<CardPart, FlyingPart>)

/** 卡片上的一样东西：[anchor] 是眼前的位置（按住时略小），[width]、[baseline]、[font] 是排版时的尺寸。 */
internal class FlyingPart(val anchor: MotionAnchor, val width: Float, val baseline: Float, val font: Float, val layer: GraphicsLayer) {
  val scale get() = anchor.bounds.width / width.coerceAtLeast(1f)
}

/** 这一样东西此刻是否由展开层代画：卡片上有，页面里也有它的位置。 */
internal fun PageFrame<*>.carries(part: CardPart): Boolean = !pullingArtwork && flight?.parts?.containsKey(part) == true && part in spots

/** 卡片和页面两份各自的位置、大小和透明度。 */
internal class PartPose(val from: Offset, val fromScale: Float, val fromAlpha: Float, val to: Offset, val toScale: Float, val toAlpha: Float)

/**
 * 两份画面叠着走同一条路，只在移动最快的那一小段换过去，不用逐帧重新排字。
 * 文字按字号缩放、对齐第一行的基线：两头换行的位置不同，对着第一个字才不会散开。图片按宽度缩放。
 */
internal fun partPose(source: Rect, sourceScale: Float, sourceBaseline: Float, sourceFont: Float, sourceWidth: Float,
  target: Rect, targetBaseline: Float, targetFont: Float, progress: Float, solid: Boolean, dynamic: Boolean = true): PartPose {
  val text = sourceFont > 0f && targetFont > 0f
  val start = (if (text) sourceFont else sourceWidth) * sourceScale
  val end = if (text) targetFont else target.width
  val now = motionLerp(start, end, progress)
  val fromScale = now / (if (text) sourceFont else sourceWidth).coerceAtLeast(1f)
  val toScale = now / end.coerceAtLeast(1f)
  val up = if (text) sourceBaseline else 0f
  val down = if (text) targetBaseline else 0f
  val x = motionLerp(source.left, target.left, progress)
  val y = motionLerp(source.top + up * sourceScale, target.top + down, progress)
  // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。双排版沿同一条轨迹直接交叉淡化，图文动态沿用原交接。
  val swap = if (dynamic) motionSmooth((progress - SwapFrom) / SwapSpan) else progress.coerceIn(0f, 1f)
  // 头像和图片两份是同一张图，底下那份一直不透明，换的时候不会透出后面。
  return PartPose(Offset(x, y - up * fromScale), fromScale, if (solid) (if (swap < 1f) 1f else 0f) else 1f - swap, Offset(x, y - down * toScale), toScale, swap)
}

private const val SwapFrom = .25f
private const val SwapSpan = .35f
/** 没有去处的内容在这段进度里退掉，返回时在同一段里回来。 */
private const val RestSpan = .35f
internal fun PageFrame<*>.backdropProgress(): Float =
  if (route is Route.Video && travelling && !pullingArtwork && flight?.rest != null) motion.value.coerceIn(0f, 1f) else 1f

// 参考 MusicOne PlayerSurfaceReveal.kt 35–60 行。视频卡片的两个端色沿同一个外框过渡到页面底色。
internal fun DrawScope.drawVideoSurface(frame: PageFrame<*>, color: Color) {
  val colors = frame.flight?.colors?.invoke()
  // 动态内嵌视频没有自己的底色，露出原动态的渐变，播放页纸张只随进度合成一次。
  if (colors == null && frame.travelling && frame.flight?.rest != null && !frame.pullingArtwork) {
    if (frame.backdrop == null) drawRect(color, alpha = frame.motion.value)
    return
  }
  if (colors == null || !frame.travelling) return drawRect(color)
  val p = frame.motion.value
  val area = motionRect(checkNotNull(frame.flight).card.bounds, Rect(Offset.Zero, size), p)
  // 目标是实际的播放页背景（可能是画面取色或自定义图片），只与它混合一次。
  val blend = if (frame.backdrop == null) p else 0f
  drawRect(Brush.horizontalGradient(listOf(lerp(colors.first, color, blend), lerp(colors.second, color, blend)), area.left, area.right))
}

/** 整张卡铺开的底色和卡片上没有去处的那些，画在页面正文下面。 */
internal fun DrawScope.drawCard(frame: PageFrame<*>) {
  val flight = frame.flight ?: return
  if (!frame.travelling || frame.pullingArtwork) return
  val p = frame.motion.value
  // 返回时上面盖着整页的那张图，底下从头到尾就是一张完整的卡片。
  val under = if (frame.folding) 1f else 0f
  val tint = maxOf(1f - motionSmooth(p / .7f), under)
  if (frame.route !is Route.Video && tint > 0f) flight.colors?.invoke()?.let { (start, end) ->
    val area = motionRect(flight.card.bounds, Rect(Offset.Zero, size), p)
    drawRect(Brush.horizontalGradient(listOf(start, end), area.left, area.right), alpha = tint)
  }
  val rest = if (frame.kind == PageKind.PARTS) maxOf(1f - motionSmooth(p / RestSpan), under) else 1f - p
  if (rest > 0f) flight.rest?.let { sheet(it.layer, it.anchor.bounds.topLeft, it.scale, rest) }
}

/** 各去各处的正文、名字、头像、图，画在最上面。 */
internal fun DrawScope.drawParts(frame: PageFrame<*>) {
  val flight = frame.flight ?: return
  if (!frame.travelling || frame.pullingArtwork) return
  flight.parts.forEach { (part, source) ->
    val spot = frame.spots[part] ?: return@forEach
    val original = source.layer.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 }
    val destination = spot.layer?.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 }
    val target = spot.bounds() ?: return@forEach
    val pose = partPose(source.anchor.bounds, source.scale, source.baseline, source.font, source.width, target, spot.baseline(), spot.fontPx(), frame.motion.value,
      part == CardPart.FACE || part == CardPart.MEDIA, dynamic = frame.kind == PageKind.PARTS)
    // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。半露卡片可能被列表跳过绘制，
    // 此时用另一端已录好的排版沿同一条轨迹移动，不能把空图层当作标题交叉淡化。
    val fromAlpha = if (destination == null && frame.route is Route.Video) 1f else pose.fromAlpha
    val toAlpha = if (original == null && frame.route is Route.Video) 1f else pose.toAlpha
    if (original != null && fromAlpha > 0f) sheet(original, pose.from, pose.fromScale, fromAlpha)
    if (destination != null && toAlpha > 0f) sheet(destination, pose.to, pose.toScale, toAlpha)
  }
}

/** 圆角在路上一直保持，快贴到屏幕边才变过去；否则半路就是一张直角的方块悬在屏幕中间。 */
internal fun lateCorner(progress: Float): Float = motionSmooth((progress - .5f) / .5f)

/** 返回时整页那张图此刻的大小和位置。 */
internal class PaperPose(val scale: Float, val x: Float, val y: Float)

/** 图始终盖满外框 [reveal]，并让页面里的 [target] 对准往回飞的 [flying]；两者冲突时以盖满为先，不露出空底色。 */
internal fun paperPose(full: Rect, reveal: Rect, target: Rect?, flying: Rect?): PaperPose {
  val fit = reveal.width / full.width.coerceAtLeast(1f)
  if (target == null || flying == null || target.width <= 1f) return PaperPose(fit, reveal.left, reveal.top)
  val scale = maxOf(fit, flying.width / target.width)
  return PaperPose(scale,
    (flying.left - target.left * scale).coerceAtMost(reveal.left).coerceAtLeast(minOf(reveal.right - full.width * scale, reveal.left)),
    (flying.bottom - target.bottom * scale).coerceAtMost(reveal.top).coerceAtLeast(minOf(reveal.bottom - full.height * scale, reveal.top)))
}

/** 返回时正文连同底色是一张完整的图，跟着外框缩小，后半程化成底下的卡片。 */
internal fun Modifier.foldingPaper(frame: PageFrame<*>): Modifier = graphicsLayer {
  if (frame.kind == PageKind.SURFACE) {
    if (frame.pullingSurface && size.width > 0f && size.height > 0f) {
      // 参考 MusicOne PlaylistPullGesture.kt 38–46 行。把五个入口的整页当作随手移动的主角。
      val area = frame.artworkBounds(Rect(Offset.Zero, size))
      transformOrigin = TransformOrigin(0f, 0f)
      scaleX = maxOf(area.width / size.width, area.height / size.height)
      scaleY = scaleX
      translationX = area.left
      translationY = area.top
    }
    return@graphicsLayer
  }
  if (frame.surface == null) alpha = frame.motion.value
  val source = frame.surface
  if (source == null || !frame.folding) return@graphicsLayer
  val p = frame.motion.value
  val full = Rect(0f, 0f, size.width, size.height)
  val part = frame.leadingPart(p)
  val pose = paperPose(full, motionRect(source.bounds, full, p), part?.first, part?.second)
  transformOrigin = TransformOrigin(0f, 0f)
  scaleX = pose.scale
  scaleY = pose.scale
  translationX = pose.x
  translationY = pose.y
  alpha = paperAlpha(p)
}.drawBehind {
  if (frame.surface != null && frame.folding) drawRect(frame.surfaceColor)
}.onPlaced { frame.paper = it }

internal fun paperAlpha(progress: Float): Float = motionSmooth((progress - .16f) / .42f)

/** 没有封面在飞时，整页那张图对准飞着的头像或名字：它在页面里的位置，和此刻飞到的位置。 */
internal fun PageFrame<*>.leadingPart(progress: Float): Pair<Rect, Rect>? {
  val flight = flight ?: return null
  for (part in listOf(CardPart.FACE, CardPart.TITLE, CardPart.NAME)) {
    val source = flight.parts[part] ?: continue
    val target = spots[part]?.bounds() ?: continue
    return target to motionRect(source.anchor.bounds, target, progress).let { Rect(it.left, it.top, it.left + if (part == CardPart.FACE) it.width else target.width, it.bottom) }
  }
  return null
}

private fun DrawScope.sheet(layer: GraphicsLayer, at: Offset, scale: Float, opacity: Float) {
  if (layer.isReleased) return
  layer.alpha = opacity
  withTransform({
    translate(at.x, at.y)
    scale(scale, scale, Offset.Zero)
  }) { drawLayer(layer) }
}

/**
 * 页面里接住卡片上同名内容的位置：标题、名字、头像、动态正文。
 * 卡片带着它来时一起飞过来；不是从卡片来的，就和正文一样等停稳再淡入。文字要给出字号。
 */
fun Modifier.pagePart(part: CardPart, font: TextUnit = TextUnit.Unspecified): Modifier = composed {
  val frame = LocalPageFrame.current ?: return@composed this
  val entrance = LocalPageActivation.current?.progress ?: { 1f }
  then(SpotElement(frame, part, font)).graphicsLayer {
    alpha = if (frame.kind != PageKind.PARTS || frame.carries(part)) 1f else entrance().coerceIn(0f, 1f)
  }
}

private data class SpotElement(val frame: PageFrame<*>, val part: CardPart, val font: TextUnit) : ModifierNodeElement<PageSpot>() {
  override fun create() = PageSpot(frame, part, font)

  override fun update(node: PageSpot) {
    node.leave()
    node.frame = frame
    node.part = part
    node.font = font
    node.join()
  }
}

internal class PageSpot(var frame: PageFrame<*>, var part: CardPart, var font: TextUnit) : Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
  private var coordinates: LayoutCoordinates? = null
  var layer: GraphicsLayer? = null
    private set

  override fun onAttach() {
    layer = requireGraphicsContext().createGraphicsLayer()
    join()
  }

  override fun onDetach() {
    leave()
    layer?.let(requireGraphicsContext()::releaseGraphicsLayer)
    layer = null
    coordinates = null
  }

  fun join() {
    frame.spots[part] = this
  }

  fun leave() {
    if (frame.spots[part] === this) frame.spots.remove(part)
  }

  override fun onPlaced(coordinates: LayoutCoordinates) {
    this.coordinates = coordinates
  }

  fun bounds(): Rect? {
    val item = coordinates?.takeIf { it.isAttached } ?: return null
    if (frame.kind == PageKind.PARTS) return frame.boundsOf(item)
    // 播放器正文的原点在画面下方，不能把栏内坐标当成整页坐标。
    val host = frame.space?.takeIf { it.isAttached } ?: return frame.boundsOf(item)
    return host.localBoundingBoxOf(item, clipBounds = false)
  }
  fun baseline(): Float = coordinates?.takeIf { it.isAttached }?.baseline() ?: 0f
  fun fontPx(): Float = if (isAttached && font.isSp) with(requireDensity()) { font.toPx() } else 0f

  override fun ContentDrawScope.draw() {
    val sheet = layer
    // 飞行期间只录不画，由展开层画在路上；落位的那一帧原地接上。
    if (sheet != null && frame.motion.phase != MotionPhase.SHOWN && frame.carries(part)) sheet.record { this@draw.drawContent() } else drawContent()
  }
}
