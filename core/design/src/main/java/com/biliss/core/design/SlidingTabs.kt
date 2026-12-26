package com.biliss.core.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 一条磨砂玻璃上的几个选项，选中块在它们之间滑动。
 * 每一项画两层，深色那层只在选中块里露出来，所以颜色跟着块的边缘走，不是到点才变。
 */
@Composable
fun SlidingTabs(
  count: Int,
  position: () -> Float,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  vertical: Boolean = false,
  corner: Dp = ControlSize.Normal / 2,
  inset: Dp = 4.dp,
  tone: GlassTone? = GlassTone.BAR,
  slots: SnapshotStateList<Rect> = rememberTabSlots(count),
  describe: (Int) -> String,
  item: @Composable (index: Int, active: Boolean) -> Unit,
) {
  val ink = MaterialTheme.colorScheme.onSurface
  val path = remember { Path() }
  val round = with(LocalDensity.current) { (corner - inset).toPx() }
  fun block(): Path {
    val at = position().coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
    val from = slots.getOrElse(at.toInt()) { Rect.Zero }
    val to = slots.getOrElse(at.toInt() + 1) { from }
    return path.apply { rewind(); addRoundRect(RoundRect(motionRect(from, to, at - at.toInt()), CornerRadius(round))) }
  }
  val arrange: @Composable (Modifier, @Composable () -> Unit) -> Unit = { m, content ->
    if (vertical) Column(m) { content() } else Row(m, verticalAlignment = Alignment.CenterVertically) { content() }
  }
  val glass = if (tone != null) Modifier.glass(RoundedCornerShape(corner), tone) else Modifier
  Box(modifier.then(glass).padding(inset)) {
    arrange(Modifier.drawWithContent {
      val shape = block()
      drawPath(shape, ink.copy(alpha = .10f))
      clipPath(shape, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }) { repeat(count) { index -> Box(Modifier.onPlaced { slots[index] = Rect(it.positionInParent(), it.size.toSize()) }) { item(index, false) } } }
    arrange(Modifier.matchParentSize().clearAndSetSemantics { }.drawWithContent { clipPath(block()) { this@drawWithContent.drawContent() } }) { repeat(count) { item(it, true) } }
    // 点按区在最上层，按下时不缩放，只有块会动。
    Layout({
      repeat(count) { index ->
        Box(Modifier.pressable(role = Role.Tab, pressedScale = 1f) { onSelect(index) }
          .semantics { selected = position().roundToInt() == index; contentDescription = describe(index) })
      }
    }, Modifier.matchParentSize()) { measurables, constraints ->
      val placed = measurables.mapIndexed { index, it -> slots[index] to it.measure(Constraints.fixed(slots[index].width.roundToInt(), slots[index].height.roundToInt())) }
      layout(constraints.maxWidth, constraints.maxHeight) { placed.forEach { (slot, child) -> child.place(slot.left.roundToInt(), slot.top.roundToInt()) } }
    }
  }
}

@Composable
internal fun rememberTabSlots(count: Int): SnapshotStateList<Rect> = remember(count) { mutableStateListOf<Rect>().apply { repeat(count) { add(Rect.Zero) } } }

/** 文字标签条：播放页的评论和选集、个人空间、搜索结果都用它。放不下时整条可以横滑，只在目标没露全时才带进来。 */
@Composable
fun GlassTabs(labels: List<String>, position: () -> Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, tone: GlassTone? = GlassTone.BAR) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val slots = rememberTabSlots(labels.size)
  val strip = rememberTabStrip(slots, position, with(density) { 4.dp.toPx() })
  // 资料到了才多出来的标签（选集）从零宽度长出来，同时淡入；一开始就有的不动。
  val settled = remember(labels.isEmpty()) { labels.size }
  val grown = List(labels.size) { index ->
    key(index) { remember { Animatable(if (index < settled) 1f else 0f) }.also { LaunchedEffect(it) { it.animateTo(1f, motionTween(Pace.ENTRANCE)) } } }
  }
  Box(modifier.height(ControlSize.Normal).then(if (tone != null) Modifier.glass(CircleShape, tone) else Modifier)
    .shelf(strip.scroll).horizontalScroll(strip.scroll)) {
    SlidingTabs(labels.size, position, { strip.tapped(it); onSelect(it) }, tone = null, slots = slots, describe = { labels[it] }) { index, active ->
      Box(Modifier.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        layout((child.width * grown[index].value).roundToInt(), child.height) { child.placeWithLayer(0, 0) { alpha = grown[index].value } }
      }.height(with(density) { ControlSize.Normal - 8.dp }).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
        // 字重不变，否则两层文字宽度不同，滑过去时会错位。
        val ink = if (active) colors.onSurface else colors.onSurfaceVariant
        val name = labels[index].substringBefore(' ')
        Row {
          Text(name, color = ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
          // 评论数晚一步才知道：名字不动，数字淡进来，玻璃跟着变宽。
          AnimatedContent(labels[index].removePrefix(name), transitionSpec = { fadeIn(motionTween(Pace.ENTRANCE)) togetherWith fadeOut(motionTween(Pace.TOUCH)) using SizeTransform(false) { _, _ -> motionTween(Pace.ENTRANCE) } }, label = "count") { count ->
            Text(count, color = ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
          }
        }
      }
    }
  }
}

/**
 * 直接用字号表达层级的标签：选中的是大标题，其余缩小变淡，随左右滑动连续变化。
 * 每个标签的点按范围撑满整条高度，左右平分空隙。点下去大字立刻变，页面随后跟上；放得下就不能横滑，免得把点按当成滑动。
 */
@Composable
fun TitleTabs(labels: List<String>, position: () -> Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, edge: Dp = 0.dp, restingScale: Float = .64f, spacing: Dp = 16.dp,
  panes: PanesState? = null) {
  val slots = rememberTabSlots(labels.size)
  val lead = if (panes == null) rememberTabLead(position) else null
  val strip = rememberTabStrip(slots, { lead?.now() ?: position() }, with(LocalDensity.current) { (edge - spacing / 2).toPx() })
  val loose by remember(strip) { derivedStateOf { strip.scroll.maxValue in 1..<Int.MAX_VALUE } }
  Row(modifier.shelf(strip.scroll).horizontalScroll(strip.scroll, enabled = loose).padding(start = (edge - spacing / 2).coerceAtLeast(0.dp))) {
    labels.forEachIndexed { index, label ->
      fun near() = panes?.weightOf(index) ?: (1f - abs(checkNotNull(lead).now() - index)).coerceIn(0f, 1f)
      Box(Modifier.fillMaxHeight().onPlaced { slots[index] = Rect(it.positionInParent(), it.size.toSize()) }
        .pressable(role = Role.Tab, pressedScale = 1f) { strip.tapped(index); lead?.go(index); onSelect(index) }.semantics { selected = (panes?.current ?: checkNotNull(lead).now().roundToInt()) == index }
        .padding(horizontal = spacing / 2), contentAlignment = Alignment.CenterStart) {
        Text(label, Modifier.layout { measurable, constraints ->
          val placeable = measurable.measure(constraints)
          val scale = restingScale + (1f - restingScale) * near()
          layout((placeable.width * scale).roundToInt(), placeable.height) {
            placeable.placeWithLayer(0, 0) {
              transformOrigin = TransformOrigin(0f, .78f)
              scaleX = scale
              scaleY = scale
              alpha = .5f + .5f * near()
            }
          }
        }, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1)
      }
    }
  }
}

/** 点了标签以后先走一步的位置：不等分页器，走到了再交还给它。 */
@Stable
internal class TabLead(private val scope: CoroutineScope, private val position: () -> Float) {
  private var goal by mutableIntStateOf(-1)
  private val ahead = Animatable(0f)
  private var job: Job? = null

  fun now(): Float = if (goal >= 0) ahead.value else position()

  fun go(index: Int) {
    val from = now()
    job?.cancel()
    job = scope.launch {
      ahead.snapTo(from)
      goal = index
      ahead.animateTo(index.toFloat(), motionTween())
      // 页面没跟来（被手指拦下了）就不再等。
      withTimeoutOrNull(600L) { snapshotFlow { abs(position() - index) < .01f }.first { it } }
      goal = -1
    }
  }
}

@Composable
private fun rememberTabLead(position: () -> Float): TabLead {
  val scope = rememberCoroutineScope()
  val at by rememberUpdatedState(position)
  return remember(scope) { TabLead(scope) { at() } }
}

/** 标签条横滑到哪了。手动划过的位置一直留着，点到或滑到的标签没露全才动。 */
@Stable
internal class TabStrip(val scroll: ScrollState) {
  var goal by mutableIntStateOf(-1)
  private var tap = -1

  fun tapped(index: Int) {
    tap = index
    goal = index
  }

  /** 正在往哪个标签走：点的以点的为准，手滑的看方向。 */
  fun follow(last: Float, now: Float) {
    if (tap >= 0) {
      if (abs(now - tap) < .01f) tap = -1
      return
    }
    goal = if (now > last) ceil(now).toInt() else if (now < last) floor(now).toInt() else now.roundToInt()
  }
}

@Composable
internal fun rememberTabStrip(slots: List<Rect>, position: () -> Float, inset: Float): TabStrip {
  val scroll = rememberScrollState()
  val strip = remember(scroll) { TabStrip(scroll) }
  val peek = with(LocalDensity.current) { 32.dp.toPx() }
  val at by rememberUpdatedState(position)
  LaunchedEffect(strip, slots) {
    // 第一次排好就直接停在选中的标签上，不演一遍。
    snapshotFlow { scroll.maxValue != Int.MAX_VALUE && slots.isNotEmpty() && slots.all { it.width > 0f } }.first { it }
    val start = at().roundToInt().coerceIn(slots.indices)
    tabScroll(slots[start], start, slots.lastIndex, scroll.value, scroll.viewportSize, scroll.maxValue, peek, inset)?.let { scroll.scrollTo(it) }
    launch {
      var last = at()
      snapshotFlow { at() }.collect { now -> strip.follow(last, now); last = now }
    }
    snapshotFlow { strip.goal }.filter { it in slots.indices }.collectLatest { index ->
      tabScroll(slots[index], index, slots.lastIndex, scroll.value, scroll.viewportSize, scroll.maxValue, peek, inset)?.let { scroll.animateScrollTo(it, motionTween()) }
    }
  }
  return strip
}

/** 要露全 [slot] 该滑到哪；已经露全就不动。带进来时顺便露出一点旁边的，看得出还有。 */
internal fun tabScroll(slot: Rect, index: Int, last: Int, now: Int, viewport: Int, max: Int, peek: Float, inset: Float): Int? {
  val left = slot.left + inset
  val right = slot.right + inset
  if (max <= 0 || left >= now - 1 && right <= now + viewport + 1) return null
  val goal = if (left < now) left - (if (index == 0) left else peek) else right + (if (index == last) max.toFloat() else peek) - viewport
  return goal.roundToInt().coerceIn(0, max)
}

/**
 * 标签浮在内容上面：[content] 一直铺到上沿，从玻璃底下滚过去；它自己的上留白要让出标签的高度。
 * [body]、[bar] 是两样各自的进出，播放页打开播放页时标签留着不动。
 */
@Composable
fun UnderTabs(tabs: @Composable () -> Unit, modifier: Modifier = Modifier, body: Modifier = Modifier, bar: Modifier = Modifier, content: @Composable () -> Unit) {
  GlassScene(modifier.fillMaxSize(), under = LocalGlassBackdrop.current, over = { Box(bar) { tabs() } }) { Box(body.fillMaxSize()) { content() } }
}

/** 没有左右滑动可跟的标签：换选项时滑块自己滑过去。 */
@Composable
fun animatedIndex(index: Int): () -> Float {
  val value = animateFloatAsState(index.toFloat(), motionTween(), label = "tab")
  return { value.value }
}
