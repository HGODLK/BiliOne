package com.biliss.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlin.math.floor
import kotlin.math.sign
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 同级内容左右换一份：评论排序、热门榜单、动态的 UP 主、直播分区、榜单、搜索排序都是它。
 * 搬自 MusicOne“我的”里歌单分区的切换：旧的截一张图往一侧退着变淡，新的从另一侧八分之一屏宽处滑进来，
 * 分区按钮和它以上的部分不动；翻得深了一边滚回标签一边换；途中再点，就从眼前这一帧接着换。
 *
 * 标签先按 [follow] 收到的选项变，[shown] 要等那一份内容到了才跟上，旧的一直留着。
 */
@Stable
class SegmentSwitch<K : Any> internal constructor(first: K, private val scope: CoroutineScope) {
  /** 眼前摆着的那一份。 */
  var shown by mutableStateOf(first)
    private set

  /** 正在换：这时列表里的单项不做自己的进出动画。 */
  var moving by mutableStateOf(false)
    private set

  internal var viewport: LayoutCoordinates? = null
  internal var header: LayoutCoordinates? = null
  internal var scroll: ScrollableState? = null

  /** 让新列表从分区标签正下方开始摆。 */
  internal var park: () -> Unit = {}

  private var direction = 1f
  private var ready: CompletableDeferred<Unit>? = null
  private var snapshot: ImageBitmap? = null
  private var snapshotTop = 0
  private var sourceHeaderTop = 0f
  private var capture: (suspend () -> ImageBitmap)? = null
  private var drawn by mutableStateOf<CompletableDeferred<Unit>?>(null)
  private val progress = Animatable(1f)

  /** 过渡中的合成画面已录下，打断时用它作为下一段的旧画面。 */
  private var recorded = false

  /** 过渡期间滚回标题已移动的像素：旧画面跟着平移。 */
  private var scrolled = 0f

  /** 本段从哪一份切出。 */
  private var source by mutableStateOf<K?>(null)

  /** 打断后、新目标生效前继续画上一段的合成帧。 */
  private var hold by mutableStateOf(false)

  /** 换之前标签已经滚到屏幕外，旧画面整张退场。 */
  private var deep = false
  private var job: Job? = null
  private var generation = 0L

  private val transitioning: Boolean
    get() = moving && (hold || shown != source)

  /** 标签那一块在列表里的位置；滚到屏幕外时为 null。 */
  private fun headerBox(): Rect? {
    val at = header?.takeIf { it.isAttached } ?: return null
    val own = viewport?.takeIf { it.isAttached } ?: return null
    return own.localBoundingBoxOf(at, clipBounds = false)
  }

  /** 每次重组都告诉它现在选的是哪一份（[wanted]）、内容到了没有（[ready]）、在原来那份的哪一侧。 */
  internal fun follow(wanted: K, ready: Boolean, side: (from: K, to: K) -> Int) {
    if (!ready || wanted == shown) return
    go(wanted, side(shown, wanted))
  }

  private fun go(target: K, side: Int) {
    val interrupting = moving
    val from = shown
    direction = side.sign.toFloat()
    if (interrupting) hold = true else source = from
    moving = true
    job?.cancel()
    val epoch = ++generation
    job = scope.launch {
      try {
        if (!interrupting) CompletableDeferred<Unit>().let { drawn = it; try { it.await() } finally { drawn = null } }
        snapshot = capture?.invoke()
        val before = headerBox()
        deep = before == null && header != null || before != null && before.bottom <= 0f
        scrolled = 0f
        sourceHeaderTop = if (deep || before == null) Float.NaN else before.top
        progress.snapTo(0f)
        val landed = CompletableDeferred<Unit>()
        ready = landed
        source = from
        hold = false
        // 标签不在列表里的，换过去从头看起。
        if (deep || header == null) park()
        shown = target
        withFrameNanos { }
        landed.await()
        val now = headerBox()
        if (sourceHeaderTop.isNaN() && now != null) sourceHeaderTop = now.top
        // 标签滚出屏幕时，滚回标签与横移淡变同时进行，不先滚完再换。还没排出来就多给一点，滚到头自己会停。
        val distance = -(if (now != null) inset() - now.top else if (deep) Far else 0f).coerceAtLeast(0f)
        if (distance < -1f) launch {
          var last = 0f
          Animatable(0f).animateTo(distance, motionTween(Pace.SWITCH)) {
            val moved = -(scroll?.dispatchRawDelta(value - last) ?: 0f)
            last = value
            scrolled += moved
            sourceHeaderTop += moved
          }
        }
        progress.animateTo(1f, motionTween(Pace.SWITCH))
      } finally {
        if (generation == epoch) {
          ready = null
          snapshot = null
          moving = false
          hold = false
          source = null
          deep = false
          job = null
        }
      }
    }
  }

  /** 列表上留白有多高，标签停在它下面。 */
  internal var inset: () -> Float = { 0f }

  internal fun stage(): Modifier = Modifier.composed {
    val previous = rememberGraphicsLayer()
    val incoming = rememberGraphicsLayer()
    val captured = rememberGraphicsLayer()
    val composite = rememberGraphicsLayer()
    val paint = remember { Paint() }
    onPlaced { viewport = it }.drawWithContent {
      capture = {
        val from = if (hold && recorded) composite else previous
        val top = floor(headerBox()?.bottom ?: 0f).toInt().coerceIn(0, (from.size.height - 1).coerceAtLeast(0))
        snapshotTop = top
        captured.record(size = IntSize(from.size.width.coerceAtLeast(1), (from.size.height - top).coerceAtLeast(1))) { translate(top = -top.toFloat()) { drawLayer(from) } }
        captured.toImageBitmap()
      }
      if (!transitioning) {
        previous.record { this@drawWithContent.drawContent() }
        recorded = false
        drawLayer(previous)
        drawn?.complete(Unit)
        return@drawWithContent
      }
      incoming.record { this@drawWithContent.drawContent() }
      val p = progress.value
      val box = headerBox()
      val delta = if (box == null || sourceHeaderTop.isNaN()) 0f else sourceHeaderTop - box.top
      val lift = delta * (1f - p)
      val bottom = box?.bottom ?: 0f
      val boundary = (bottom + lift).coerceIn(0f, size.height)
      val travel = size.width / 8f * direction
      composite.record {
        val whole = Rect(Offset.Zero, size)
        // 标签以上只跟着上下走，不横着退场。
        if (!deep) clipRect(bottom = boundary) { translate(top = lift) { drawLayer(incoming) } }
        clipRect(top = if (deep) 0f else boundary) {
          translate(left = -travel * p, top = -delta * p + scrolled) {
            snapshot?.let { image -> translate(top = snapshotTop.toFloat()) { drawImage(image, alpha = 1f - p) } }
          }
          paint.alpha = p
          drawContext.canvas.saveLayer(whole, paint)
          if (deep) clipRect(bottom = boundary) { drawLayer(incoming) }
          translate(left = travel * (1f - p), top = lift) { clipRect(top = bottom.coerceIn(0f, size.height)) { drawLayer(incoming) } }
          drawContext.canvas.restore()
        }
      }
      recorded = true
      drawLayer(composite)
      ready?.complete(Unit)
    }
  }
}

/** [wanted] 是选中的那一份，[ready] 是它的内容到了没有；[side] 说明新的在旧的哪一侧，默认按 [order] 里的先后。 */
@Composable
fun <K : Any> rememberSegmentSwitch(wanted: K, ready: Boolean, side: (from: K, to: K) -> Int): SegmentSwitch<K> {
  val scope = rememberCoroutineScope()
  val state = remember { SegmentSwitch(wanted, scope) }
  LaunchedEffect(wanted, ready) { state.follow(wanted, ready, side) }
  return state
}

/** 换的那一块，包住整个列表；[lead] 是分区标签在列表里排第几项，标签在列表外面就给 0。 */
@Composable
fun SegmentStage(state: SegmentSwitch<*>, scroll: ScrollableState?, modifier: Modifier = Modifier, lead: () -> Int = { 0 }, content: @Composable BoxScope.() -> Unit) {
  val first by rememberUpdatedState(lead)
  DisposableEffect(state, scroll) {
    state.scroll = scroll
    state.park = {
      when (scroll) {
        is LazyGridState -> scroll.requestScrollToItem(first())
        is LazyListState -> scroll.requestScrollToItem(first())
        is LazyStaggeredGridState -> scroll.requestScrollToItem(first())
      }
    }
    state.inset = {
      when (scroll) {
        is LazyGridState -> scroll.layoutInfo.beforeContentPadding
        is LazyListState -> scroll.layoutInfo.beforeContentPadding
        is LazyStaggeredGridState -> scroll.layoutInfo.beforeContentPadding
        else -> 0
      }.toFloat()
    }
    onDispose { }
  }
  CompositionLocalProvider(LocalSwitching provides state.moving) { Box(modifier.then(state.stage()), content = content) }
}

/** 挂在分区标签那一项上：它和它以上的部分不动，从它的下沿开始换。 */
fun Modifier.segmentHeader(state: SegmentSwitch<*>): Modifier = composed {
  val own = remember { arrayOfNulls<LayoutCoordinates>(1) }
  DisposableEffect(state) { onDispose { if (state.header === own[0]) state.header = null } }
  onPlaced { own[0] = it; state.header = it }
}

/** 换条件用的一套：[wanted] 是选中的，[loader]、[state] 是眼前摆着的那一份；[waiting] 时新的还没取到。 */
class Segment<C : Any, T>(val switch: SegmentSwitch<C>, val wanted: C, val loader: PagedLoader<*, T>, val state: PagedState<T>) {
  val shown: C
    get() = switch.shown
  val waiting: Boolean
    get() = wanted != shown
}

/**
 * 点了别的条件：选中的标签马上变，旧的内容留着，新的到了再左右换过去；[side] 为 0 时只交叉渐变。
 * 没取到就提示一声，选中的标签由 [revert] 退回原来那个，旧的内容还在，可以再点。
 */
@Composable
fun <C : Any, T> rememberSegment(wanted: C, side: (from: C, to: C) -> Int, revert: (C) -> Unit = {}, loaderOf: (C) -> PagedLoader<*, T>): Segment<C, T> {
  val overlay = LocalOverlay.current
  val next = loaderOf(wanted)
  val coming by key(next) { next.state.collectAsStateWithLifecycle() }
  LaunchedEffect(next) { next.state.value.let { if (it.items.isEmpty() && !it.end && !it.refreshing) next.refresh() } }
  val failed = coming.items.isEmpty() && coming.error != null
  val switch = rememberSegmentSwitch(wanted, coming.settled && !failed, side)
  val back by rememberUpdatedState(revert)
  LaunchedEffect(next, failed) {
    if (!failed || wanted == switch.shown) return@LaunchedEffect
    overlay.toast(coming.error.orEmpty())
    back(switch.shown)
  }
  val loader = loaderOf(switch.shown)
  val state by key(loader) { loader.state.collectAsStateWithLifecycle() }
  return Segment(switch, wanted, loader, state)
}

/** 会换条件的分页网格。 */
@Composable
fun <C : Any, T : Any> SegmentGrid(
  segment: Segment<C, T>,
  padding: PaddingValues,
  key: (T) -> Any,
  grid: LazyGridState,
  cells: GridCells = CardCells,
  empty: String = "这里还没有内容",
  refreshable: Boolean = true,
  lead: () -> Int = { 0 },
  span: (T) -> Boolean = { false },
  header: LazyGridScope.() -> Unit = {},
  item: @Composable (T) -> Unit,
) = SegmentStage(segment.switch, grid, Modifier.fillMaxSize(), lead) {
  PagedGrid(segment.loader, padding, key, grid = grid, cells = cells, empty = empty, refreshable = refreshable, span = span, header = header, item = item)
}

/** 正在左右换一份时，单项自己的进出动画停掉。 */
val LocalSwitching = compositionLocalOf { false }

/** 标签还没排出来时先往回滚这么多。 */
private const val Far = 600f
