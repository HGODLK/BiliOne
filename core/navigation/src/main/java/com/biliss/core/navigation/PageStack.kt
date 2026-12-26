package com.biliss.core.navigation

import com.biliss.core.motion.motionRect
import kotlinx.coroutines.coroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.biliss.core.design.CardPart
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.Pace
import com.biliss.core.motion.PageEnterAnimation
import com.biliss.core.motion.PageGestureSettlement
import com.biliss.core.motion.PageMotion
import com.biliss.core.motion.PageReturnAnimation
import com.biliss.core.motion.PlaylistPullState
import com.biliss.core.motion.StageEnterAnimation
import com.biliss.core.motion.StageGestureSettlement
import com.biliss.core.motion.StageReturnAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 一页怎么打开。各自照 MusicOne 哪一页，见 `动效对照.md`。 */
enum class PageKind {
  /** 视频按整卡边界展开，画面单独定位；其他封面页从封面或头像展开。 */
  COVER,
  /** 图文动态：整张卡片展开，文字、头像、图各走各的。 */
  PARTS,
  /** 底色从按钮或卡片的位置长开，来源留在原处。 */
  SURFACE,
  /** 不铺满整屏，自己画一块玻璃。 */
  FLOATING,
}

/**
 * 栈中的一层页面。参考 MusicOne EntityNavigation.kt 的一页。ViewModel 随层存活：被子页盖住时不销毁，真正出栈才清理，
 * 因此返回父页能恢复评论、滚动和选集状态。
 */
@Stable
class PageFrame<R : Any>
internal constructor(val id: Long, val route: R, val sourceKey: String?, scope: CoroutineScope) :
  ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()
  /** 播放器用它区分同一视频在栈中的不同层。 */
  val key: String = "page:$id"
  val motion =
    PageMotion(
      scope,
      initialOpen = false,
      enterMillis = Pace.PAGE,
      exitMillis = Pace.PAGE_BACK,
      // 参考 MusicOne PageMotionSpecs.kt 15–20 行。视频直接返回复用松手收尾，静止时初速度为零。
      exitAnimation = when (route) {
        is Route.Video -> StageGestureSettlement
        is StageRoute, is FloatingRoute -> StageReturnAnimation
        else -> PageReturnAnimation
      },
      enterAnimation = if (route is StageRoute || route is FloatingRoute) StageEnterAnimation else PageEnterAnimation,
      dragAnimation = when (route) {
        is StageRoute, is FloatingRoute -> StageGestureSettlement
        else -> PageGestureSettlement
      },
      immediateGestureHandoff = true,
    ).apply {
      // 新页面的首次排版最重，等它画完一帧再开始计时，否则动画一起步就跳掉一截。
      openingPreparationOverride = {
        // 参考 MusicOne PlaylistCardTransition.kt 39–55 行。整卡在遮罩淡出时同步排版。
        coroutineScope {
          prepareCard?.let { prepare -> launch { prepare() } }
          repeat(2) { withFrameNanos { } }
        }
        lift()
      }
      beforeShownHandoff = { landed = true }
    }
  internal var prepareCard: (suspend () -> Unit)? = null
  /** 起飞前重新量一次来源：按住的卡片这时已经弹回一点，要从眼前的大小开始。 */
  internal var lift: () -> Unit = {}
  /** 完整展示过；没展开完就退回去的不算看过。 */
  internal var landed = false

  val kind: PageKind = when (route) {
    is Route.Chat -> if (route.fromSession) PageKind.SURFACE else PageKind.COVER
    is CoverRoute -> PageKind.COVER
    is PartsRoute -> PageKind.PARTS
    is FloatingRoute -> PageKind.FLOATING
    else -> PageKind.SURFACE
  }

  /** 来源封面、头像或按钮的位置。 */
  var origin by mutableStateOf<MotionAnchor?>(null)
    internal set
  /** 来源封面本来的画面，起飞时盖在飞行的那张上，慢慢换过去。 */
  internal var picture: GraphicsLayer? = null
  /** 来源是整张卡片时，卡片上除封面以外的一切。 */
  internal var flight by mutableStateOf<CardFlight?>(null)
  /** 页面从这个范围里长出来；为 null 时整页淡入。 */
  val surface: MotionAnchor?
    get() = menu?.let { MotionAnchor(it.bounds, menuCorner) } ?: flight?.card ?: origin
  internal var menu: com.biliss.core.design.MenuHandoff? = null
  internal var menuCorner = 0f
  /** 页面里接住卡片标题、头像这些的位置。 */
  internal val spots = mutableStateMapOf<CardPart, PageSpot>()
  /** 只在来源和目标都完成登记时返回 true。 */
  fun shares(part: CardPart): Boolean = carries(part)
  fun hasCardGradient(): Boolean = flight?.colors != null
  fun hasRecordedPair(part: CardPart): Boolean {
    val from = flight?.parts?.get(part)?.layer ?: return false
    val to = spots[part]?.layer ?: return false
    return !from.isReleased && !to.isReleased && from.size.width > 0 && from.size.height > 0 &&
      to.size.width > 0 && to.size.height > 0
  }

  /** 图文动态正在作为一张图往回缩。 */
  internal val folding: Boolean
    get() = kind == PageKind.PARTS && (leaving || pull.active) && travelling

  /** 动态没有独立飞行的封面，下拉也要保留整卡的展开边界。 */
  internal val pullingArtwork: Boolean
    get() = menu == null && pull.active && kind != PageKind.PARTS && !pullingSurface

  // “我的”入口整页就是手势主角，按 MusicOne PlaylistPullGesture.kt 38–46 行处理松手衔接。
  internal val pullingSurface: Boolean
    get() = pull.active && entrySurface
  internal val entrySurface: Boolean
    get() = menu == null && surface != null && when (route) {
      Route.History, Route.WatchLater, Route.Messages, Route.Following, Route.Offline -> true
      else -> false
    }
  /** 还在路上：包括缩到位以后、拆掉之前等着交接的那几帧，画法不能在这时候变回平时的样子。 */
  internal val travelling: Boolean
    get() = motion.moving || leaving && motion.phase == MotionPhase.HIDDEN
  /** 主角此刻由展开层单独画着。 */
  val artworkFlying: Boolean
    get() = travelling && (origin != null || pull.active)

  /**
   * 主角此刻的范围；[target] 是它在页面里的位置。来回沿直线走，下拉时跟着手指。
   * 没有可以落回的来源时，松手后停在眼前的位置跟着页面淡掉。
   */
  fun artworkBounds(target: Rect): Rect {
    // 参考 MusicOne EntityPageHost.kt 58–70 行。菜单来源的头像不跟随手指偏移。
    if (menu != null) return motionRect(origin?.bounds ?: target, target, motion.value)
    return pull.artworkBounds(motion, origin?.bounds ?: if (pull.active) pull.pulled(motion, target) else target, target)
  }

  /** 主角此刻的透明度：有来处就一直是实的。 */
  fun artworkAlpha(): Float = if (origin != null || motion.phase == MotionPhase.SHOWN) 1f else motion.value

  /** 图文动态往回缩时要画进图里的底色。 */
  internal var surfaceColor = Color.Transparent

  internal var backdrop by mutableStateOf<(@Composable () -> Unit)?>(null)

  /** 页面里正摆着的共享封面落点个数。没有落点就不做封面飞行，整页淡入淡出，来源也不消失。 */
  internal var landings by mutableIntStateOf(0)
  internal val landing: Boolean
    get() = landings > 0

  /** 返回时落到这里，而不是原来点开的那张卡；收藏夹里打开的视频一律回到左边的画面。 */
  var returnKey by mutableStateOf<String?>(null)
  internal val landingKey: String?
    get() = returnKey ?: sourceKey

  /** 飞行的封面，由展开层画在整页之上。 */
  internal var flying by mutableStateOf<(@Composable () -> Unit)?>(null)

  /** 正在离开（包括先滚回顶部的那一小段）；悬浮组件从这一刻就开始退场。 */
  var leaving by mutableStateOf(false)
    internal set
  /** 滚下去再返回时先回到顶部；没滚过就给 null。 */
  var rewind: (() -> (suspend () -> Unit)?)? = null
  internal var rewinding: Job? = null
  /** 正文往上滚了多少，写在页面里的标题跟着一起走。 */
  internal var scrolled: () -> Float = { 0f }

  internal var screenCorner = 0f
  /** 这一页的底色，压在内容上的玻璃取景时先垫它。 */
  internal val sheet = GlassBackdrop()
  // 参考 MusicOne EntityPageHost.kt 35–40 行。给下一级菜单采样，只录制本页，不能包含子页。
  val scene = GlassBackdrop()

  /** 在第一帧收回前把画面交给返回动画。 */
  var onClosing: (() -> Unit)? = null
  /** 按键返回时先让播放器交出当前画面，手势不等待。 */
  var prepareReturn: (suspend () -> Unit)? = null
  /** 上层播放器取得引擎前，让当前页先留住最后一帧。 */
  var beforePlayerOpen: (() -> Unit)? = null
  /** 完全缩回以后、拆掉界面之前还要做的交接；这期间页面停在来源的位置上。 */
  var beforeGone: (suspend () -> Unit)? = null

  /** 下拉返回时的跟手状态。 */
  val pull = PlaylistPullState()

  /** 整页的坐标系。 */
  internal var space: LayoutCoordinates? = null
  /** 正文自己的坐标系，不含上浮和缩小；飞行的落点都按它计算。 */
  internal var paper: LayoutCoordinates? = null
  fun boundsOf(item: LayoutCoordinates): Rect =
    ((paper?.takeIf { it.isAttached } ?: space?.takeIf { it.isAttached }) ?: item.findRootCoordinates()).localBoundingBoxOf(item, clipBounds = false)

  val back = BackSpot()
  /** 盖住下面那页的程度；先只开一小块的页面自己给。 */
  // 参考 MusicOne MainSourceSearchMotion.kt 89–113 行，根页读取搜索框的实时边界。
  var searchBounds by mutableStateOf<(() -> Rect)?>(null)
  var covering by mutableStateOf<(() -> Float)?>(null)
  val coverage: Float
    get() = covering?.invoke() ?: motion.value
  /** 已经（或正要）盖住下面那页。 */
  val covers: Boolean
    get() = motion.wantsOpen && !leaving && (covering?.let { it() > .02f } ?: true)

  /** 页内的下一级返回动作（退出全屏、收起楼中楼），返回 true 表示已处理。 */
  var interceptBack: (() -> Boolean)? = null

  internal fun destroy() {
    menu?.finish(false)
    rewinding?.cancel()
    viewModelStore.clear()
  }
}

/** 应用唯一的页面栈：视频、个人空间、专栏、直播等都是平级的一层，可以任意互相打开。 */
@Stable
class PageStack<R : Any>(internal val scope: CoroutineScope, private val maxDepth: Int = MAX_DEPTH) {
  private val _frames = mutableStateListOf<PageFrame<R>>()
  val rootScene = GlassBackdrop()
  val frames: List<PageFrame<R>>
    get() = _frames

  /** 当前可见的来源元素位置，由列表卡片持续登记。 */
  val sources = mutableStateMapOf<String, MotionAnchor>()
  internal val probes = HashMap<String, SourceNode>()
  internal val cards = HashMap<String, CardOrigin>()
  /** 看完收回、还没有被列表拿去排序的来源，先收回的在前。 */
  private val returned = mutableStateListOf<String>()

  /** 点开前后卡片上的字。 */
  val transition = PlaylistCardTransition(scope) { key -> _frames.any { it.sourceKey == key } }

  val top: PageFrame<R>?
    get() = _frames.lastOrNull()

  val moving: Boolean
    get() = _frames.any { it.motion.moving || it.motion.phase == MotionPhase.PREPARING }

  /** 栈顶正在关闭时，它下面那层已经是用户的目标页。 */
  val active: PageFrame<R>?
    get() = _frames.lastOrNull { it.motion.wantsOpen }

  /** 不是从哪张卡片、哪颗按钮上点开的（文字入口、系统跳转），整页淡入。能接上动画的一律用 [open]。 */
  fun openPlain(route: R) = open(route, null)

  /** [sourceKey] 是被点的那张卡片或按钮，必须写明，页面从它那里展开、返回时落回去。 */
  fun open(route: R, sourceKey: String?) {
    // 展开途中的连点会叠出多层相同页面；关闭途中允许立刻打开下一页。
    val current = top
    if (transition.busy || current != null && current.motion.wantsOpen && current.motion.phase != MotionPhase.SHOWN) return
    when {
      sourceKey == null || route !is CoverRoute || route is Route.Chat && route.fromSession -> push(route, sourceKey)
      route is Route.Video || route is Route.Folder || cards[sourceKey] != null && sourceKey in transition.worded -> push(route, sourceKey, prepare = true)
      sourceKey in transition.worded -> transition.open(sourceKey) { push(route, sourceKey) }
      else -> push(route, sourceKey)
    }
  }

  private fun push(route: R, sourceKey: String?, prepare: Boolean = false) {
    val frame = PageFrame(serial.incrementAndGet(), route, sourceKey, scope)
    if (prepare && sourceKey != null) frame.prepareCard = { transition.prepare(sourceKey) }
    refreshOrigin(frame)
    frame.lift = { if (frame.motion.wantsOpen) refreshOrigin(frame) }
    frame.motion.onHidden = {
      val last = frame.beforeGone
      if (last == null || frame.surface == null) remove(frame) else scope.launch { last(); remove(frame) }
    }
    if (route is PlayerRoute) top?.beforePlayerOpen?.invoke()
    _frames += frame
    if (_frames.size > maxDepth) _frames.removeAt(0).let { it.destroy(); it.sourceKey?.let(transition::restore) }
    frame.motion.request(true)
  }

  internal fun card(key: String): CardSource = cards[key] as? CardSource ?: CardSource().also { cards[key] = it }

  /** 把这张卡片带走的那一层。下拉时卡片留在原处，由变淡的页面慢慢让出来。 */
  internal fun lifter(key: String): PageFrame<R>? = _frames.lastOrNull { it.landingKey == key && it.flight != null && !it.pullingArtwork }

  internal fun hasReturned(prefix: String): Boolean = returned.any { it.startsWith(prefix) }

  internal fun takeReturned(prefix: String): List<String> =
    returned.filter { it.startsWith(prefix) }.also(returned::removeAll).map { it.removePrefix(prefix) }

  /** 返回 false 表示栈已空，由根页面处理。 */
  fun back(): Boolean {
    val frame = active ?: return _frames.isNotEmpty()
    if (frame.interceptBack?.invoke() == true) return true
    close(frame)
    return true
  }

  /** 有来源可落回时先滚回顶部再缩，连成一个动作；途中再按一次就直接缩。 */
  fun close(frame: PageFrame<R>) {
    if (!frame.motion.wantsOpen) return
    refreshOrigin(frame)
    val rewind = if (frame.leaving || frame.surface == null || frame.motion.phase != MotionPhase.SHOWN || frame.pull.active) null else frame.rewind?.invoke()
    frame.leaving = true
    frame.rewinding?.cancel()
    val prepare = frame.prepareReturn?.takeIf { !frame.pull.active && frame.motion.phase == MotionPhase.SHOWN }
    if (rewind == null && prepare == null) return leave(frame)
    frame.rewinding = scope.launch {
      prepare?.invoke()
      if (rewind != null) withTimeoutOrNull(REWIND_LIMIT) { rewind() }
      frame.rewinding = null
      leave(frame)
    }
  }

  private fun leave(frame: PageFrame<R>) {
    refreshOrigin(frame)
    frame.onClosing?.invoke()
    frame.motion.request(false)
  }

  /** 拖动返回开始时来源可能已滚动，用最新位置作为落点。 */
  fun refreshOrigin(frame: PageFrame<R>) {
    val key = frame.landingKey ?: return
    // 先判定整卡是否在屏幕内。封面或标题单独被列表裁掉，不能让同一种卡片换成整页淡出。
    val source = cards[key]
    val video = frame.route is Route.Video
    val folder = frame.route is Route.Folder
    // 按下时已由命中测试确认来源。不要让按压缩放或滚动容器短暂裁剪抹掉整卡。
    // 返回时仍须验证可见性，防止飞向已滚走的条目。
    val opening = frame.motion.phase == MotionPhase.HIDDEN || frame.motion.phase == MotionPhase.PREPARING && frame.motion.wantsOpen
    val whole = when {
      opening && source is CardSource && (video || frame.kind == PageKind.PARTS) -> source.capture(requireVisible = false)
      video || frame.kind == PageKind.PARTS -> source?.capture()
      else -> null
    }
    val probe = probes[key]
    val anchor = probe?.anchor(requireVisible = !(opening && (video || folder)) && whole == null) ?: sources[key].takeIf { probe == null || opening }
    val preparing = frame.motion.phase == MotionPhase.PREPARING && frame.motion.wantsOpen
    val lands = frame.kind == PageKind.SURFACE || frame.kind == PageKind.FLOATING || frame.landing ||
      frame.motion.phase == MotionPhase.HIDDEN || preparing && (video || folder)
    val previous = frame.origin
    frame.origin = if (lands) anchor ?: previous.takeIf { preparing } else null
    frame.picture = if (frame.origin == null || frame.kind != PageKind.COVER) null else probe?.picture()
    frame.flight = when {
      folder -> null
      // 参考 MusicOne PageMotion.kt 258–261 行。准备期重测只更新有效源，保留首轮已录好的标题和作者。
      video && preparing && whole != null && frame.flight != null -> {
        val kept = frame.flight!!.parts.filterValues { !it.layer.isReleased }
        CardFlight(whole.card, whole.colors ?: frame.flight?.colors, whole.rest, kept + whole.parts)
      }
      video || frame.kind == PageKind.PARTS -> whole ?: frame.flight.takeIf { preparing || video && anchor != null }
        ?: frame.origin?.let { (source as? CardSource)?.identity(it) }
      else -> frame.origin?.let { (source as? CardSource)?.identity(it) }
    }
  }

  /** 某个来源此刻的位置，不在屏幕上时为 null。 */
  fun anchorOf(key: String): MotionAnchor? = probes[key]?.anchor()

  /** 一次关闭全部页面：只让顶层播放退场，中间层直接移除，避免逐层倒放。 */
  fun clear() {
    val last = top ?: return
    _frames.filter { it !== last }.forEach(::remove)
    last.origin = null
    last.flight = null
    last.leaving = true
    last.motion.request(false)
  }

  /** 界面整个换掉时用：不做动画，立刻清空。 */
  fun drop() = _frames.toList().forEach(::remove)

  /** [frame]（空表示根页面）上面已经有一页完全盖住了它，不用再画。 */
  fun hidden(frame: PageFrame<R>?): Boolean {
    val from = if (frame == null) 0 else _frames.indexOf(frame) + 1
    return (from..<_frames.size).any { index -> _frames[index].let { it.kind != PageKind.FLOATING && it.motion.phase == MotionPhase.SHOWN && !it.leaving } }
  }

  /** 只提升卡片来源页的玻璃。搜索和设置仍由原按钮直接展开。 */
  fun cardAbove(owner: PageFrame<R>?): PageFrame<R>? {
    val index = if (owner == null) 0 else _frames.indexOf(owner) + 1
    return _frames.getOrNull(index)?.takeIf {
      val card = it.kind == PageKind.COVER || it.kind == PageKind.PARTS ||
        (it.kind == PageKind.SURFACE && it.sourceKey != null && it.route !is StageRoute)
      index == _frames.lastIndex && card && it.menu == null &&
        (it.motion.moving || it.motion.phase == MotionPhase.PREPARING)
    }
  }

  /** 页面盖住根页面的程度，底部胶囊按它让位。 */
  fun coverage(): Float = _frames.maxOfOrNull { it.coverage } ?: 0f

  /**
   * 指定层是否需要保留在组合中：栈顶、栈顶之下一层（返回时露出），以及仍在运动的层。
   * 再往下的一层等返回停稳以后才补上，不在动画途中整页重建。
   */
  fun shouldCompose(frame: PageFrame<R>): Boolean {
    val index = _frames.indexOf(frame)
    val opaqueTop = _frames.indexOfLast { it.motion.phase == MotionPhase.SHOWN && !it.leaving }
    return index >= opaqueTop || index == opaqueTop - 1 && (opaqueTop == _frames.lastIndex || _frames.last().motion.wantsOpen)
  }

  private fun remove(frame: PageFrame<R>) {
    frame.motion.onHidden = {}
    if (!_frames.remove(frame)) return
    frame.menu?.finish(frame.motion.phase == MotionPhase.HIDDEN)
    frame.menu = null
    frame.destroy()
    val key = frame.sourceKey ?: return
    transition.restore(key)
    if (!frame.landed) return
    returned.remove(key)
    returned += key
    if (returned.size > 16) returned.removeAt(0)
  }

  companion object {
    const val MAX_DEPTH = 8
    /** 滚回顶部最多等这么久。 */
    private const val REWIND_LIMIT = 420L
  }
}

/** 声明这里就是封面的落点。 */
@Composable
fun PageFrame<*>.Landing() = DisposableEffect(this) {
  landings++
  onDispose { landings-- }
}

val LocalPageStack = staticCompositionLocalOf<PageStack<Route>?> { null }
/** 整个进程里不重复：界面重建后播放器还活着，编号从头数会认错主人。 */
private val serial = java.util.concurrent.atomic.AtomicLong()

/** 当前内容所在的层；根页面为 null。来源 key 会带上层号，同一视频在不同层互不干扰。 */
val LocalPageFrame = staticCompositionLocalOf<PageFrame<*>?> { null }

@Composable
fun <R : Any> rememberPageStack(): PageStack<R> {
  val scope = rememberCoroutineScope()
  return remember(scope) { PageStack(scope) }
}
