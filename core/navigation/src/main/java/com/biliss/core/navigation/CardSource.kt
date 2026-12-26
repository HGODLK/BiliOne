package com.biliss.core.navigation

import androidx.compose.ui.node.invalidateDraw
import com.biliss.core.motion.MotionAnchor
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.biliss.core.design.CardAnchors
import com.biliss.core.design.CardCorner
import com.biliss.core.design.CardPart
import com.biliss.core.motion.MotionPhase

/** 卡片接到页面栈：[corner]、[bottom] 是封面自己上下的圆角，飞行从它开始；视频卡的封面下边接着信息区，是直角。 */
@Composable
fun cardAnchors(key: String, corner: Dp = CardCorner, bottom: Dp = if (corner == CardCorner) 0.dp else corner, fullVideo: Boolean = false): CardAnchors {
  val stack = LocalPageStack.current ?: return remember { CardAnchors() }
  val density = LocalDensity.current
  return remember(stack, key, corner, bottom, density, fullVideo) { with(density) { PageCardAnchors(stack, key, Modifier.pageSource(key, corner.toPx(), bottom.toPx(), fullVideo), com.biliss.core.design.Corner.PhoneVideo.toPx()) } }
}

private class PageCardAnchors(private val stack: PageStack<Route>, private val key: String, override val cover: Modifier, phoneCorner: Float) : CardAnchors() {
  override val phoneVideoCover = Modifier.pageSource(key, phoneCorner, 0f, fullVideo = true)
  override val words: Modifier = CardWordsElement(stack, key)
  override fun part(part: CardPart, font: TextUnit, corner: Dp): Modifier = CardPartElement(stack, key, part, font, corner)

  override fun lifted(): Boolean = stack.lifter(key)?.let { (it.kind == PageKind.PARTS || it.route is Route.Video) && it.motion.phase != MotionPhase.PREPARING && it.flight?.colors != null } == true

  override fun surface(colors: () -> Pair<Color, Color>) {
    stack.card(key).colors = colors
  }
}

private data class CardWordsElement(val stack: PageStack<Route>, val key: String) : ModifierNodeElement<CardWordsNode>() {
  override fun create() = CardWordsNode(stack, key)

  override fun update(node: CardWordsNode) {
    node.leave()
    node.stack = stack
    node.key = key
    node.join()
  }
}

/** 卡片上除封面以外的字和遮罩：点开前先淡掉，封面落回来以后再显出。只改图层的透明度，不重新排版。 */
private class CardWordsNode(var stack: PageStack<Route>, var key: String) : Modifier.Node(), LayoutModifierNode {
  override fun onAttach() = join()

  override fun onDetach() = leave()

  fun join() {
    stack.transition.worded[key] = (stack.transition.worded[key] ?: 0) + 1
  }

  fun leave() {
    val left = (stack.transition.worded[key] ?: return) - 1
    if (left > 0) stack.transition.worded[key] = left else stack.transition.worded.remove(key)
  }

  override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
    val child = measurable.measure(constraints)
    return layout(child.width, child.height) {
      child.placeWithLayer(0, 0) {
        alpha = stack.transition.alphaFor(key)
      }
    }
  }
}

/** 某个来源 key 名下已经登记的各部分。 */
internal class CardSource : CardOrigin {
  val nodes = HashMap<CardPart, CardPartNode>()
  var colors: (() -> Pair<Color, Color>)? = null

  fun identity(origin: MotionAnchor): CardFlight? {
    val paired = nodes.filterKeys { it == CardPart.NAME || it == CardPart.TITLE }
      .mapNotNull { (part, node) -> node.capture(requireVisible = false)?.let { part to it } }.toMap()
    return if (paired.isEmpty()) null else CardFlight(origin, null, null, paired)
  }

  override fun capture(): CardFlight? = capture(requireVisible = true)

  fun capture(requireVisible: Boolean): CardFlight? {
    val card = nodes[CardPart.CARD]?.capture(requireVisible) ?: return null
    return CardFlight(card.anchor, colors, card, parts())
  }

  // 参考 MusicOne PageMotion.kt 258–260 行。整卡可见后按未裁剪的布局捕获子项，半露的标题也要随卡片走。
  private fun parts() = nodes.filterKeys { it != CardPart.CARD }.mapNotNull { (part, node) ->
    node.capture(requireVisible = false)?.let { part to it }
  }.toMap()

}

private data class CardPartElement(val stack: PageStack<Route>, val key: String, val part: CardPart, val font: TextUnit, val corner: Dp) : ModifierNodeElement<CardPartNode>() {
  override fun create() = CardPartNode(stack, key, part, font, corner)

  override fun update(node: CardPartNode) {
    node.leave()
    node.stack = stack
    node.key = key
    node.part = part
    node.font = font
    node.corner = corner
    node.registerIfPlaced()
  }
}

/** 平时原样绘制；整张卡离开以后改成录进图层，由展开层拿去画，原处留空。 */
internal class CardPartNode(var stack: PageStack<Route>, var key: String, var part: CardPart, var font: TextUnit, var corner: Dp) :
  Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
  private var coordinates: LayoutCoordinates? = null
  private var layer: GraphicsLayer? = null

  override fun onDetach() {
    leave()
    layer?.let(requireGraphicsContext()::releaseGraphicsLayer)
    layer = null
    coordinates = null
  }

  // 与 SourceNode 同步。只有完成摆放的节点才有资格登记整卡、标题、作者等来源。
  fun registerIfPlaced() {
    if (isAttached && coordinates?.isAttached == true) stack.card(key).nodes[part] = this
  }

  fun leave() {
    val card = stack.cards[key] as? CardSource ?: return
    // 未摆放的复用节点从未占有这个槽，不能删掉新卡片刚登记的渐变。
    if (card.nodes[part] !== this) return
    card.nodes.remove(part)
    if (card.nodes.isEmpty()) stack.cards.remove(key)
  }

  override fun onPlaced(coordinates: LayoutCoordinates) {
    this.coordinates = coordinates
    registerIfPlaced()
  }

  fun capture(requireVisible: Boolean = true): FlyingPart? {
    val item = coordinates?.takeIf { isAttached && it.isAttached } ?: return null
    val density = requireDensity()
    val round = with(density) { corner.toPx() }
    val anchor = item.anchor(round, round, requireVisible) ?: return null
    val sheet = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it; invalidateDraw() }
    return FlyingPart(anchor, item.size.width.toFloat(), item.baseline(), if (font.isSp) with(density) { font.toPx() } else 0f, sheet)
  }

  override fun ContentDrawScope.draw() {
    val frame = stack.lifter(key)
    val sheet = layer
    if (frame == null || sheet == null) drawContent()
    else if (frame.motion.phase == MotionPhase.PREPARING) {
      // 起飞前先录好一份：底栏和右上角的来源画在页面之后，等起飞那一帧才录就会空一帧。
      sheet.record { this@draw.drawContent() }
      sheet.alpha = 1f
      drawLayer(sheet)
    }
    else if (part == CardPart.CARD || frame.carries(part)) sheet.record { this@draw.drawContent() }
    else drawContent()
  }
}

/** 第一行文字的基线；不是文字就用上沿。 */
internal fun LayoutCoordinates.baseline(): Float = this[FirstBaseline].let { if (it == AlignmentLine.Unspecified) 0f else it.toFloat() }
