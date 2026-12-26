@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.biliss.core.playerui

import androidx.compose.foundation.layout.safeDrawing
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.biliss.core.design.CardCorner
import com.biliss.core.design.ControlSize
import com.biliss.core.design.GlassTone
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.LocalPicturePaper
import com.biliss.core.design.PictureGlow
import com.biliss.core.design.PicturePaper
import com.biliss.core.design.Spinner
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPicturePaper
import com.biliss.core.motion.HighRefreshRateWhile
import com.biliss.core.motion.MotionAnchor
import com.biliss.core.motion.MotionCorners
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.Pace
import com.biliss.core.motion.PlaylistContentActivation
import com.biliss.core.motion.appears
import com.biliss.core.motion.awaitSettled
import com.biliss.core.motion.contentReveal
import com.biliss.core.motion.findActivity
import com.biliss.core.motion.flightCorners
import com.biliss.core.motion.isPhone
import com.biliss.core.motion.motionCorners
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.playlistPullGesture
import com.biliss.core.motion.rememberPlaylistContentActivation
import com.biliss.core.navigation.Landing
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.drawSource
import com.biliss.core.navigation.pageClip
import com.biliss.core.player.PlaybackSnapshot
import com.biliss.core.player.PlaybackStatus
import com.biliss.core.player.PlayerEngine
import com.biliss.core.player.isHighRange
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun rememberPlayerController(frame: PageFrame<Route>): PlayerController = rememberPlayerController(frame.key)

@Composable
fun rememberPlayerController(key: String): PlayerController {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val settings = LocalAppSettings.current
  val controller = remember {
    val engine = PlayerEngine.get(context)
    PlayerController(key, engine, context.findActivity(), context, scope, PlayerClock(engine.player))
      .apply { danmakuOn = settings.defaultShowDanmaku }
  }
  controller.settings = settings
  controller.fullscreen.instant = settings.disableFullscreenAnimation
  return controller
}

/** 本页当前拥有的播放快照；播放器被别的页面占用时为 null。 */
@Composable
fun PlayerController.ownedSnapshot(): PlaybackSnapshot? {
  val snapshot by engine.snapshot.collectAsStateWithLifecycle()
  return snapshot.takeIf { it.key == key }
}

/**
 * 视频、番剧、直播共用的播放页框架：封面展开、舞台飞行、全屏、手势、锁定和播放归属。
 * 各页面只提供正文、控件和舞台上的附加图层。
 */
@Composable
fun PlayerPage(
  frame: PageFrame<Route>,
  stack: PageStack<Route>,
  controller: PlayerController,
  coverUrl: String,
  /** 变化时重新加载媒体；为 null 表示资料还没准备好。直接从数据源那边听，页面还在展开、界面上扣着没更新时也能先去取地址。 */
  media: Flow<Any?>,
  onLoad: suspend (playWhenReady: Boolean) -> Unit,
  /** 返回后能在底栏接着放的内容；直播这类放不了的给 null。 */
  mini: () -> PanelVideo? = { null },
  onForeground: (Boolean) -> Unit = {},
  /** 弹幕、字幕：位于手势和控件之下。 */
  underlay: @Composable BoxScope.(settled: Boolean) -> Unit = {},
  controls: @Composable BoxScope.() -> Unit,
  /** 结束层等：盖在控件之上。返回途中也在，只是不能点、不计时。 */
  above: @Composable BoxScope.(active: Boolean) -> Unit = {},
  body: @Composable (PlayerPageLayout, PlaylistContentActivation) -> Unit,
) {
  val density = LocalDensity.current
  val engine = controller.engine
  val owned = controller.ownedSnapshot()
  val motion = frame.motion
  val fullscreen = controller.fullscreen

  val highRange = isHighRange(owned?.playData?.let { it.streams.getOrNull(it.currentStreamIndex)?.id })
  SideEffect { controller.highRange = highRange }
  val brighten = highRange && motion.phase == MotionPhase.SHOWN && stack.top === frame && owned?.firstFrameRendered == true && !controller.ended
  HighRangeBrightness(brighten, controller::systemBrightness, engine.canvas::headroom)
  val screen = controller.screen
  screen.grab = { engine.canvas.capture(ShotWidth) }
  FullscreenWindow(screen, controller, follow = motion.phase == MotionPhase.SHOWN && stack.top === frame && owned != null)
  KeepScreenOn(controller.settings.keepScreenOn && owned != null && controller.clock.playing)
  HighRefreshRateWhile(frame.pull.active || fullscreen.phase == MotionPhase.DRAGGING)
  DisposableEffect(fullscreen.wantsOpen, controller.composing) {
    if (!fullscreen.wantsOpen) controller.locked = false
    frame.interceptBack = if (!fullscreen.wantsOpen && !controller.composing) null else {
      {
        if (controller.composing) controller.composing = false
        else if (controller.locked) controller.showControls()
        else screen.request(false)
        true
      }
    }
    onDispose { frame.interceptBack = null }
  }
  LaunchedEffect(fullscreen.wantsOpen) {
    // 输入框跟着画面换地方，换之前先收起，草稿留着。
    controller.composing = false
  }

  val activation = rememberPlaylistContentActivation(motion)
  // 从同一种播放页点开的，那一排标签本来就在屏幕上，不重新进场。
  val kept = remember { stack.frames.getOrNull(stack.frames.indexOf(frame) - 1)?.route?.let { it::class == frame.route::class } == true }
  frame.Landing()
  val scope = rememberCoroutineScope()
  val handoff = remember { StageHandoff(frame, controller, PanelPlayer.get(engine.context), scope) }
  DisposableEffect(frame, handoff) {
    frame.beforePlayerOpen = handoff::holdUnderPlayer
    onDispose { frame.beforePlayerOpen = null }
  }
  val painted = owned?.firstFrameRendered == true
  LaunchedEffect(stack.top === frame, painted) {
    if (stack.top === frame && painted) handoff.resumePicture()
  }
  // 亮度只在这一页放着的时候有效。
  val front = stack.top === frame
  DisposableEffect(front) { onDispose { if (front) controller.releaseBrightness() } }
  PlaybackOwnership(frame, stack, controller, handoff, media, activation.mounted, onLoad, onForeground) {
    mini()?.copy(aspect = controller.aspect)
  }
  val bounds = remember { arrayOfNulls<PlayerPageLayout>(1) }
  // 主角是画面：下拉时它单独跟着手指，其余留在原地淡掉。参考 MusicOne PlaylistPullGesture.kt 60-142 行。
  // 参考 MusicOne PlaylistPullGesture.kt 60–159 行，仅视频画面内允许自由跟手。保留进度条、全屏、亮度和音量各自的手势区域。
  val pull = Modifier.playlistPullGesture(motion, frame.pull, { stack.close(frame) }) { position, _ ->
    val area = bounds[0]
    when {
      // 只允许从画面起手，正文滚到顶也不接管。
      area == null || fullscreen.mounted -> false
      // 控件显示时底部是进度条，留给拖动。
      controller.stretch.canGrow -> false
      area.player.let { it.copy(bottom = it.bottom + controller.stretch.grown) }.contains(position) -> controller.pullsPage((position.x - area.player.left) / area.player.width) &&
        (!controller.controlsVisible || position.y < area.player.bottom + controller.stretch.grown - controlBarHeight(controller.roomy) * density.density)
      else -> false
    }
  }
  BoxWithConstraints(Modifier.fillMaxSize().then(pull)) {
    val host = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    // 系统栏重新显示会逐帧上报中间值，窗口终点始终使用可见时的完整边距。
    val phone = isPhone(LocalConfiguration.current.smallestScreenWidthDp)
    val safe = playerSafeArea()
    controller.safeArea = safe
    val top = maxOf(WindowInsets.safeDrawing.getTop(density).toFloat(), safe.radius,
      if (phone) WindowInsets.statusBarsIgnoringVisibility.getTop(density).toFloat() else 0f)
    val bottom = WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toFloat()
    // 全屏会隐藏系统栏，窗口态布局必须沿用隐藏前的边距，否则收回时落点会跳。
    val insets = remember { floatArrayOf(top, bottom, safe.horizontal) }
    if (!fullscreen.mounted) {
      insets[0] = top
      insets[1] = bottom
      insets[2] = safe.horizontal
    }
    val layout = remember(host, insets[0], insets[1], insets[2], phone, density) { playerPageLayout(host, density.density, insets[0], insets[1], phone, insets[2]).copy(grown = { controller.stretch.grown }) }
    if (!fullscreen.mounted) SideEffect { controller.stretch.fit(stretchRoom(host, layout.player, controller.aspect, phone)) }
    bounds[0] = layout
    controller.host = host
    // 画面替屏幕转过去时，菜单和提示跟着它的方向。
    val overlay = LocalOverlay.current
    val leaning = if (stack.top === frame && fullscreen.wantsOpen) screen.turn else 0
    DisposableEffect(overlay, leaning) {
      overlay.turn = leaning
      onDispose { overlay.turn = 0 }
    }
    @Suppress("DEPRECATION")
    LocalView.current.display?.rotation?.let(screen::observe)
    controller.density = density.density
    controller.inlineWidthDp = layout.player.width / density.density
    controller.inlineBase = layout.player.size
    val inlineCorner = if (layout.side != null) with(density) { CardCorner.toPx() } else 0f
    val inline = { layout.player.let { it.copy(bottom = it.bottom + controller.stretch.grown) } }
    val artwork = { frame.artworkBounds(inline()) }
    val pose = { stagePose(artwork(), host, fullscreen.value, screen.tilt, screen.push) }
    val stageRect = { pose().rect }
    val stageCorner = {
      val rest = MotionAnchor(inline(), inlineCorner)
      // 参考 MusicOne FlyingPlaylistArtwork.kt 55 行。全屏终点沿用设备圆角。
      motionCorners(flightCorners(frame.origin ?: rest, rest, artwork(), motion.value), MotionCorners(safe.radius), fullscreen.value)
    }

    val surround = LocalAppSettings.current.fullscreenBackgroundBrightness
    val paper = rememberPicturePaper(coverUrl)
    val glow = paper.glow
    SideEffect { paper.playerBounds = inline }
    // 画面和框的比例对不上，两边露着底。
    val barred = abs(controller.aspect - layout.player.width / layout.player.height.coerceAtLeast(1f)) > .02f
    WatchPicture(controller, paper, glow, barred || screen.expanded && surround > 0f || !screen.expanded && paper.followed,
      motion.phase == MotionPhase.SHOWN && activation.mounted && stack.top === frame && owned?.firstFrameRendered == true && (fullscreen.phase == MotionPhase.HIDDEN || screen.steady) && (paper.followed || screen.expanded || barred))
    val corner = if (owned?.firstFrameRendered != true) 0f else statusBackdrop(host, controller.aspect, density.density, paper, surround)
    SideEffect { controller.cornerLight = corner }
    BackPlace(frame, stack, controller, inline, host, activation.mounted)
    // 进出全屏时页面本身不变淡，由画面长大把它盖住；盖严以后不再画。
    Box(Modifier.fillMaxSize().pageClip().nestedScroll(controller.stretch.connection)) {
      if (fullscreen.phase != MotionPhase.SHOWN || screen.preparing || screen.returning && screen.atEntryOrientation) CompositionLocalProvider(LocalTabsKept provides kept, LocalPicturePaper provides paper) { body(layout, activation) }
    }
    // HDR 画面很亮，把周围压暗，注意力留在画面上。
    val dim = animateFloatAsState(if (brighten) .48f else 0f, motionTween(), label = "dim")
    if (dim.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim.value }.background(Color.Black))
    // 飞行途中始终是封面，落位后再换成视频画面。
    val carried = handoff.carried
    // 从那块画面接过来的一直有画面，刚换手那一刻也不拿封面盖。
    val waiting = handoff.underPlayer == null && !(carried && handoff.still != null) &&
      (!painted || !activation.mounted && !carried)
    val loadingCover by animateFloatAsState(if (waiting) 1f else 0f, motionTween(Pace.TOUCH), label = "cover")
    // 从竖版海报上点开的，来回都用那张海报。
    val tall = remember { frame.origin?.bounds?.let { it.height > it.width * 1.1f } == true }
    // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。首帧刚到时立即返回，从当前封面透明度接续。
    val startAlpha = remember(handoff.leaving) { loadingCover }
    val coverAlpha = {
      when (handoff.leaving) {
        null -> loadingCover
        Leaving.PANEL -> 0f
        Leaving.COVER -> motionLerp(startAlpha, 1f, handoff.homeward(motion.value))
      }
    }
    val controlsSampling by remember(controller) {
      derivedStateOf { controller.controlsVisible || controller.controlOpacity.value > 0f || controller.backOpacity.value > 0f }
    }
    PlayerStage(
      engine = engine,
      modifier = Modifier.graphicsLayer { alpha = frame.artworkAlpha() },
      active = (owned != null && (activation.mounted || carried) || handoff.leaving == Leaving.PANEL) && !handoff.frozen && motion.phase != MotionPhase.PREPARING,
      tall = tall,
      still = handoff.underPlayer ?: handoff.still,
      coverUrl = coverUrl,
      // 缩回的路上一点点化成封面，快落位时已经只剩封面，和卡片接得上；要缩回收藏夹那块画面的始终是画面。
      coverVisible = coverAlpha,
      host = host,
      rect = stageRect,
      pictureScale = controller::pictureScale,
      corners = stageCorner,
      shadow = { (motion.value * (1f - fullscreen.value)).coerceIn(0f, 1f) },
      onAspect = { controller.aspect = it },
      expected = owned?.playData?.let { it.streams.getOrNull(it.currentStreamIndex) }?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width / it.height.toFloat() },
      surround = { surround * fullscreen.value },
      // 没全屏时两边也是跟着画面变的光，亮度至少留到 InlineGlow；进了全屏才按“全屏黑边亮度”。
      glow = { area -> glow.draw(this, area, 1f, motionLerp(maxOf(surround, InlineGlow), surround, fullscreen.value.coerceIn(0f, 1f))) },
      // 收藏夹那块画面的底是黑的，来回的路上慢慢接过去。
      paper = if (paper.followed) ({ sidePaper(paper.color(), surround, fullscreen.value).let { if (carried || handoff.leaving == Leaving.PANEL) lerp(Color.Black, it, motion.value.coerceIn(0f, 1f)) else it } }) else null,
      shot = screen.shot,
      returnPicture = handoff.returnPicture,
      onShotGone = { if (screen.steady) screen.shot = null },
      steady = screen.steady,
      angle = { pose().angle },
      under = { pose().let { PoseArea(it.rect, it.angle) } },
      onMirror = { screen.mirrored = it },
      // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行的同图交接。保留来源封面上的渐变，按开合进度交给播放器。
      source = { area ->
        if (!carried) drawSource(frame, area, if (frame.route is Route.Video) 1f - motion.value else 1f)
      },
      sampled = controlsSampling || controller.hud != null || controller.seeking || overlay.samples(frame.scene),
      menuScene = frame.scene,
      front = front,
    ) {
      val enabled = activation.mounted && motion.phase == MotionPhase.SHOWN
      underlay(enabled)
      // 出错提示、播完那一层就是播放器此刻的样子：返回时跟着画面一起缩小，途中化成封面。
      var failure by remember { mutableStateOf<PlaybackStatus.Failed?>(null) }
      val status = owned?.status
      if (enabled) failure = status as? PlaybackStatus.Failed
      val leave = Modifier.matchParentSize().steadyLayout(moving = motion.phase != MotionPhase.SHOWN).graphicsLayer { alpha = contentReveal(motion.value) }
      // 画面可能还是亮色封面，写字之前先压暗；控件在它上面，不跟着变灰。
      if (failure != null) Box(leave) { Box(Modifier.matchParentSize().appears().background(Color.Black.copy(alpha = .6f))) }
      StageOverlay(controller, owned?.status, enabled, controls)
      Box(leave) {
        failure?.let { FailureNote(controller, it) }
        StageSides(controller, Modifier.matchParentSize(), crossfade = true) { above(enabled) }
      }
    }
  }
}

/** 告诉那颗唯一的返回键该停在画面的哪个角、什么时候跟着控件收起。进出全屏的路上一直贴着画面那个角走。 */
@Composable
private fun BackPlace(frame: PageFrame<Route>, stack: PageStack<Route>, controller: PlayerController, player: () -> Rect, host: Size, mounted: Boolean) {
  val screen = controller.screen
  val held = remember(controller) { booleanArrayOf(controller.controlsVisible) }
  val settled = frame.motion.phase == MotionPhase.SHOWN && mounted
  val wanted = when {
    screen.controlsBlocked -> false
    settled -> (controller.ended || controller.controlsVisible && !controller.locked && screen.controlsCanMove).also { held[0] = it }
    // 回主页的路上保持原样，回上一页时那一页本来就有返回键。
    stack.frames.firstOrNull() === frame -> held[0]
    else -> true
  }
  // 和画面上其他控件同一时刻、同一条进度淡入淡出。
  val shown = controller.backOpacity
  LaunchedEffect(shown, wanted) {
    shown.animateTo(if (wanted) 1f else 0f, motionTween(if (wanted) Pace.PART else Pace.TOUCH))
  }
  val density = LocalDensity.current
  val inlineSafe = controller.controlCutout(false)
  val fullSafe = controller.controlCutout(true)
  val near = with(density) { controller.controlEdge(false).toPx() to controller.controlHeight(false).toPx() }
  val far = with(density) { controller.controlEdge(true).toPx() to controller.controlHeight(true).toPx() }
  SideEffect {
    val spot = frame.back
    val place = {
      val value = controller.fullscreen.value
      val pose = stagePose(player(), host, value, screen.tilt, screen.push)
      val size = motionLerp(near.second, far.second, value)
      val safe = with(density) {
        Offset(motionLerp(inlineSafe.left.toPx(), fullSafe.left.toPx(), value), motionLerp(inlineSafe.top.toPx(), fullSafe.top.toPx(), value))
      }
      Rect(backCorner(pose, motionLerp(near.first, far.first, value) + size / 2, safe), size / 2) to pose.angle
    }
    spot.live = place
    spot.rect = Snapshot.withoutReadObservation { place().first }
    spot.media = true
    spot.alpha = { shown.value }
    spot.seen = screen.mirrored || screen.shot != null
    spot.home = { controller.leaveFullscreen(stack::clear) }
  }
}

/** 氛围光和背景共用一次取图。暂停只看一帧，转场和后台停取；耗时恢复后逐档提频。 */
@Composable
private fun WatchPicture(controller: PlayerController, paper: PicturePaper, glow: PictureGlow, edges: Boolean, active: Boolean) {
  val owner = LocalLifecycleOwner.current
  val playing = controller.clock.playing
  LaunchedEffect(paper, active, playing, owner, edges) {
    if (!active) return@LaunchedEffect
    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      val cadence = PictureCadence()
      var paperAt = 0L
      while (true) {
        val start = SystemClock.uptimeMillis()
        controller.engine.canvas.capture(GlanceWidth)?.let {
          if (!edges || start >= paperAt) {
            paper.look(it)
            paperAt = start + PaperInterval
          }
          if (edges) glow.look(it, this)
        }
        if (!playing) break
        val elapsed = SystemClock.uptimeMillis() - start
        delay(if (edges) cadence.waitAfter(elapsed) else (PaperInterval - elapsed).coerceAtLeast(GlanceMillis))
      }
    }
  }
}

/** 全屏时右上角那几个小字底下有多亮：画面够得着就看画面，落在黑边上就看黑边。 */
private fun statusBackdrop(host: Size, aspect: Float, density: Float, paper: PicturePaper, surround: Float): Float {
  val picture = fitArea(Rect(Offset.Zero, Size(host.maxDimension, host.minDimension)), aspect)
  return when {
    picture.right > host.maxDimension - 110f * density && picture.top < 20f * density -> paper.corner
    else -> paper.corner * surround
  }
}

private const val GlanceMillis = 50L
private const val PaperInterval = 200L

internal class PictureCadence {
  private var interval = GlanceMillis
  private var quick = 0

  fun waitAfter(cost: Long): Long {
    if (cost > GlanceBudget) {
      interval = (interval * 2).coerceAtMost(PaperInterval)
      quick = 0
    } else if (++quick >= 4) {
      interval = (interval / 2).coerceAtLeast(GlanceMillis)
      quick = 0
    }
    return (interval - cost).coerceAtLeast(GlanceMillis / 2)
  }
}
/** 取图加计算超过这么久，说明这台设备吃力。 */
private const val GlanceBudget = 40L
private const val GlanceWidth = 48
private const val ShotWidth = 1920
/** 没全屏时画面两边的光有多亮。 */
private const val InlineGlow = .3f

/** 正文的标签行是不是从底下那页接着来的，见 [com.biliss.core.motion.playlistDetailReveal]。 */
val LocalTabsKept = staticCompositionLocalOf { false }

/** 画面两侧（或上下）的黑边：平时和页面一个颜色，全屏时再按“全屏黑边亮度”压暗，调到最低就是纯黑。 */
internal fun sidePaper(paper: Color, brightness: Float, fullscreen: Float): Color =
  lerp(paper, lerp(Color.Black, paper, (brightness / .3f).coerceIn(0f, 1f)), fullscreen.coerceIn(0f, 1f))

/** 画面左上角那颗按钮的圆心，画面转到哪它就在哪。 */
internal fun backCorner(pose: StagePose, inset: Float, safe: Offset = Offset.Zero): Offset {
  val from = pose.rect.topLeft + Offset(inset, inset) + safe - pose.rect.center
  val turn = Math.toRadians(pose.angle.toDouble())
  return pose.rect.center + Offset((from.x * cos(turn) - from.y * sin(turn)).toFloat(), (from.x * sin(turn) + from.y * cos(turn)).toFloat())
}

/** 只有真正位于栈顶的页面才占用播放器：离开这一页就停，回来以后原本在放的从上次位置接着放。 */
@Composable
private fun PlaybackOwnership(
  frame: PageFrame<Route>,
  stack: PageStack<Route>,
  controller: PlayerController,
  handoff: StageHandoff,
  media: Flow<Any?>,
  settled: Boolean,
  onLoad: suspend (Boolean) -> Unit,
  onForeground: (Boolean) -> Unit,
  mini: () -> PanelVideo?,
) {
  val engine = controller.engine
  val onTop = stack.top === frame
  val open = frame.motion.wantsOpen
  val load by rememberUpdatedState(onLoad)
  val loaded = remember { arrayOfNulls<Any>(1) }
  val ready by rememberUpdatedState(settled)
  // 离开那一刻是不是正在放。
  val wasPlaying = remember { booleanArrayOf(true) }
  LaunchedEffect(onTop, media) {
    onForeground(onTop)
    if (!onTop && open && engine.isActive(frame.key)) {
      wasPlaying[0] = engine.player.playWhenReady
      engine.pause(frame.key)
    }
    if (onTop) media.distinctUntilChanged().collectLatest { mediaKey ->
    if (mediaKey == null) return@collectLatest
    // 从那块画面接过来的已经在放，不用再加载。
    if (loaded[0] == null && handoff.carried && engine.isActive(frame.key)) loaded[0] = mediaKey
    val same = loaded[0] == mediaKey
    // 看完后去了别的页面，回来保持结束状态，不自动重播。
    if (same && (engine.isActive(frame.key) || controller.ended)) {
      if (wasPlaying[0] && !controller.ended && ready) engine.play(frame.key)
      return@collectLatest
    }
    if (!same) wasPlaying[0] = true
    loaded[0] = mediaKey
    controller.ended = false
    // 地址在路上就取好，页面停稳了才解码。
    // 引擎那边没有界面的帧时钟，等的时候借这里的。
    val frames = currentCoroutineContext()[MonotonicFrameClock]
    engine.hold = { if (frames != null) withContext(frames) { frame.motion.awaitSettled() } }
    load(ready && wasPlaying[0])
    engine.hold = null
    if (controller.seekable) engine.setSpeed(frame.key, controller.speed)
    }
  }
  // 数据边飞边取，落位后才出声；展开途中就返回则一直不播。
  val next by rememberUpdatedState(mini)
  // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。直接返回在第一帧位移前交接原画面，手势仍从松手进度接续。
  DisposableEffect(frame, handoff) {
    frame.prepareReturn = { handoff.takePicture(direct = true) }
    frame.onClosing = { handoff.leave(next()) }
    onDispose {
      frame.prepareReturn = null
      frame.onClosing = null
    }
  }
  LaunchedEffect(frame.pull.active) {
    if (frame.pull.active) handoff.takePicture(direct = false)
    else if (!frame.leaving) handoff.cancelPicture()
  }
  LaunchedEffect(open, settled) {
    if (!open) handoff.leave(next())
    else if (settled && !handoff.landed) {
      handoff.landed = true
      if (!handoff.carried) engine.play(frame.key)
    } else if (settled) engine.play(frame.key)
  }
  DisposableEffect(frame) {
    onDispose { if (frame !in stack.frames && !handoff.finish()) engine.stop(frame.key) }
  }
}

@Composable
internal fun KeepScreenOn(active: Boolean) {
  val view = LocalView.current
  DisposableEffect(active) {
    val window = view.context.findActivity()?.window
    if (active) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose { if (active) window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }
}

@Composable
private fun BoxScope.StageOverlay(
  controller: PlayerController,
  status: PlaybackStatus?,
  enabled: Boolean,
  controls: @Composable BoxScope.() -> Unit,
) {
  val clock = controller.clock
  // 换向时先淡出，直至交接帧撤下都不允许触摸重新唤出。
  val visible = controller.controlsVisible && enabled && !controller.ended && controller.screen.controlsCanMove
  LaunchedEffect(clock, visible, status != null) {
    if (status != null) clock.run(if (visible) 250L else 1_000L) { controller.ended = it }
  }
  LaunchedEffect(visible, controller.interaction, clock.playing, controller.composing) {
    if (visible && !controller.composing && (clock.playing || controller.locked)) {
      delay(controller.settings.controlsTimeoutSeconds.coerceIn(1, 15) * 1000L)
      controller.controlsVisible = false
    }
  }
  ReleaseScrubWhenSettled(clock, controller.seeking)
  if (controller.locked) {
    Box(Modifier.matchParentSize().pointerInput(controller) { detectTapGestures { controller.tap() } })
  } else {
    Box(Modifier.matchParentSize().playerGestures(enabled && !controller.screen.controlsBlocked, controller))
  }
  if (enabled && status !is PlaybackStatus.Failed && (status == PlaybackStatus.Loading || clock.buffering)) {
    Spinner(Modifier.align(Alignment.Center), 38.dp, Color.White)
  }
  val shown = controller.controlOpacity
  LaunchedEffect(shown, visible) {
    shown.animateTo(if (visible) 1f else 0f, motionTween(if (visible) Pace.PART else Pace.TOUCH))
  }
  val mounted by remember { derivedStateOf { shown.value > 0f } }
  if (visible || mounted) {
    // 点一下画面，所有控件一起原地淡入淡出，不分方向和先后。
    Box(Modifier.matchParentSize().steadyLayout(moving = !enabled).graphicsLayer { alpha = shown.value }) {
      StageSides(controller, Modifier.matchParentSize()) { expanded ->
        if (!controller.locked) controls()
        if (expanded) PlayerGlassButton(if (controller.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, if (controller.locked) "解锁" else "锁定", ControlSize.Normal,
          Modifier.align(Alignment.CenterStart).padding(start = 22.dp).morph("lock")) { controller.toggleLock() }
      }
    }
  }
  Hud(controller.hud)
  if (controller.seekable) SeekPreview(controller)
}

@Composable
private fun BoxScope.FailureNote(controller: PlayerController, status: PlaybackStatus.Failed) {
  Column(Modifier.align(Alignment.Center).appears().padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
    Text(status.message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    WhitePill("重试") { controller.engine.retry(controller.key) }
  }
}

/** 手势提示：顶上中间一小块，只有图标，原地短快地淡入淡出；连着触发时不重新闪。 */
@Composable
private fun BoxScope.Hud(hud: PlayerHud?) {
  var last by remember { mutableStateOf(hud) }
  if (hud != null) last = hud
  val shown = animateFloatAsState(if (hud != null) 1f else 0f, motionTween(Pace.TOUCH), label = "hud")
  val present by remember { derivedStateOf { shown.value > 0f } }
  val now = last ?: return
  if (hud == null && !present) return
  val ink = MaterialTheme.colorScheme.onSurface
  Row(Modifier.align(Alignment.TopCenter).padding(top = 28.dp).graphicsLayer { alpha = shown.value }.glass(CircleShape, GlassTone.MEDIA).padding(horizontal = 18.dp, vertical = 11.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Icon(now.icon, now.label, Modifier.size(26.dp), tint = ink)
    now.fraction?.let { value ->
      Box(Modifier.size(120.dp, 4.dp).background(ink.copy(alpha = .2f), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).background(ink, CircleShape))
      }
    }
  }
}

@Composable
fun WhitePill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Text(text, modifier.pressable(onClick = onClick).background(Color.White, CircleShape).padding(horizontal = 22.dp, vertical = 9.dp),
    color = Color.Black, style = MaterialTheme.typography.titleSmall, maxLines = 1)
}

/** [moving] 时保持开始那一刻的尺寸，只跟着外框整体缩放。 */
@Composable
internal fun Modifier.steadyLayout(moving: Boolean): Modifier {
  val steady = remember { arrayOf(IntSize.Zero) }
  return layout { measurable, constraints ->
    val room = IntSize(constraints.maxWidth, constraints.maxHeight)
    if (!moving || steady[0] == IntSize.Zero) steady[0] = room
    val base = steady[0]
    val placeable = measurable.measure(Constraints.fixed(base.width, base.height))
    layout(room.width, room.height) {
      placeable.placeWithLayer((room.width - base.width) / 2, (room.height - base.height) / 2) {
        val scale = minOf(room.width / base.width.coerceAtLeast(1).toFloat(), room.height / base.height.coerceAtLeast(1).toFloat())
        scaleX = scale
        scaleY = scale
      }
    }
  }
}

/** 把像素矩形换成 Compose 摆放。 */
@Composable
fun Modifier.place(rect: Rect): Modifier = with(LocalDensity.current) {
  this@place.offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
    .size(rect.width.toDp(), rect.height.toDp())
}
