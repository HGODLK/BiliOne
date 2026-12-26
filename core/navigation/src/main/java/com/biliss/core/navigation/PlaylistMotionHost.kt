package com.biliss.core.navigation

import com.biliss.core.design.rememberScreenCorner
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.EntityPageGlass
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.biliss.core.design.GlassBackdrop
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.glassBackdrop
import com.biliss.core.motion.LocalPageMotion
import com.biliss.core.motion.LocalPlaylistPull
import com.biliss.core.motion.MotionCorners
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.holdPortrait
import com.biliss.core.motion.motionCorners
import com.biliss.core.motion.motionRect
import com.biliss.core.motion.playerSurfaceReveal
import com.biliss.core.motion.playlistDetailReveal

/** 依次绘制页面栈。被盖住的层拆掉界面，但滚动、标签、展开状态都留着。 */
@Composable
fun PageHost(
  stack: PageStack<Route>,
  surfaceColor: Color,
  /** 根页面的画面，搜索那块玻璃从它上面长出来。 */
  root: GlassBackdrop,
  content: @Composable (PageFrame<Route>) -> Unit,
) {
  val places = rememberSaveableStateHolder()
  val known = remember { HashSet<Long>() }
  val alive = stack.frames.map { it.id }
  LaunchedEffect(alive) {
    (known - alive.toSet()).forEach { places.removeState(it); known -= it }
    known += alive
  }
  // 换了一页，旧页里的输入框就不再占着输入，否则第一次返回会先被输入法吃掉。要写在各页之前，新页自己要的输入才不会被它收走。
  val focus = LocalFocusManager.current
  LaunchedEffect(stack.top?.id) { focus.clearFocus() }
  stack.frames.forEach { frame ->
    key(frame.id) { if (stack.shouldCompose(frame)) places.SaveableStateProvider(frame.id) { PlaylistMotionHost(stack, frame, surfaceColor, root, content) } }
  }
  stack.frames.lastOrNull()?.let { MotionMeter(it) }
  BackHandler(stack.frames.isNotEmpty()) { stack.back() }
}

/**
 * 一页怎么长开，由下往上四层：底色、内容、单独飞的主角、挡触摸的一层。
 * 有来源时底色保持不透明，从来源的范围长到整页；下拉时整页留在原地淡掉，只有主角跟着手指。
 *
 * 参考 MusicOne PlaylistMotionHost.kt 24-85 行。
 * 改动：设置这类没有封面的页面底色先淡入（ExpandingPageSurface.kt 30-45 行），番剧搜索与设置共用按钮展开；
 * 图文动态多两层自己的文字和图（CardFlight.kt）。
 */
@Composable
private fun PlaylistMotionHost(stack: PageStack<Route>, frame: PageFrame<Route>, surfaceColor: Color, root: GlassBackdrop, content: @Composable (PageFrame<Route>) -> Unit) {
  val motion = frame.motion
  val pull = frame.pull
  val screenCorner = rememberScreenCorner()
  frame.screenCorner = screenCorner
  LaunchedEffect(motion.phase) { if (motion.phase == MotionPhase.SHOWN) pull.active = false }
  CompositionLocalProvider(
    com.biliss.core.design.LocalCardProgress provides stack.cardAbove(frame)?.let { { it.coverage } },
    LocalPageFrame provides frame,
    LocalPageMotion provides motion,
    LocalPlaylistPull provides pull,
    LocalViewModelStoreOwner provides frame,
    LocalGlassBackdrop provides if (frame.kind == PageKind.FLOATING) root else frame.sheet,
  ) {
    val sampling = LocalOverlay.current.samples(frame.scene)
    Box(Modifier.holdPortrait(stack.top !== frame).fillMaxSize().drawWithContent { if (!stack.hidden(frame)) drawContent() }.glassBackdrop(frame.scene, enabled = sampling && motion.phase == MotionPhase.SHOWN).onGloballyPositioned { motion.updateHost(it.boundsInRoot()); frame.space = it }.graphicsLayer {
      // 首次排版的两帧先不露面，来源还在原处；起飞的那一帧同时交接。
      if (motion.phase == MotionPhase.PREPARING) alpha = 0f

    }, propagateMinConstraints = true) {
      if (frame.kind == PageKind.FLOATING) content(frame)
      else {
        val menu = frame.menu
        if (menu != null) {
          // 参考 MusicOne EntityPageHost.kt 35–66 行。展开用干净快照，收回接回实时菜单。
          val returningMenu = menu.surfaceLayer?.takeIf { (frame.pull.active || !motion.wantsOpen) && !it.isReleased && it.size.width > 0 && it.size.height > 0 }
          ExpandingPageSurface(menu.bounds, { motion.value }, if (returningMenu == null) menu.image else null,
            translateContent = false, sourceDrift = 0.dp,
            sourceContent = returningMenu?.let { layer -> { EntityReturnMenuSurface(layer) } },
            backgroundContent = {
              Box(Modifier.fillMaxSize()) {
                EntityPageGlass(motion, menu.backdrop)
                frame.backdrop?.invoke()
              }
            }
          ) {
            // 参考 MusicOne ArtistScreen.kt 89 行。页面自身的背景随正文接手，避免落稳帧才切为纯色。
            // 主页自己的不透明底色也要录入，玻璃不能穿过正文取到菜单背后的画面。
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdrop(frame.sheet).background(surfaceColor))
              content(frame)
            }
          }
        } else {
          Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = when {
              motion.phase == MotionPhase.SHOWN -> 1f
              // 参考 MusicOne PlaylistMotionHost.kt 40 行。入口保留跟手裁切，只让白底按同一进度退场。
              frame.pullingArtwork || frame.surface == null || frame.entrySurface -> motion.value
              frame.kind == PageKind.SURFACE && !frame.pullingSurface -> playerSurfaceReveal(motion.value)
              else -> 1f
            }
            this.shape = frame.reveal(size)
            clip = motion.phase != MotionPhase.SHOWN
          }.consumeTouches()) {
            // 参考 MusicOne PlayerSurfaceReveal.kt 35–60 行。只交接底图，正文、画面和文字不再叠加透明度。
            Box(Modifier.fillMaxSize().glassBackdrop(frame.sheet).drawBehind {
              if (frame.route is Route.Video) drawVideoSurface(frame, surfaceColor) else drawRect(surfaceColor)
            }) {
              frame.backdrop?.let { background ->
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = frame.backdropProgress() }) { background() }
              }
            }
            if (frame.flight?.rest != null) {
              SideEffect { frame.surfaceColor = surfaceColor }
              Box(Modifier.fillMaxSize().drawBehind { drawCard(frame) })
            }
          }
          content(frame)
        }
        frame.flying?.invoke()
        if (frame.flight != null) Box(Modifier.fillMaxSize().graphicsLayer {
          this.shape = frame.reveal(size)
          clip = frame.flight?.rest != null
        }.drawBehind { drawParts(frame) })
      }
      // 动画中的透明页面仍消费触摸，防止点击穿透到底下。
      if (motion.phase == MotionPhase.PREPARING || motion.phase == MotionPhase.MOVING) Box(Modifier.fillMaxSize().consumeTouches())
    }
  }
}

/**
 * 底色此刻的范围：从来源长到整页，圆角跟着进度均匀变没。我的五个入口下拉时用手势边界。
 *
 * 参考 MusicOne PlaylistMotionHost.kt 70-85 行。改动：终点接上屏幕自己的圆角；图文动态的圆角还是晚一点才变。
 */
private fun PageFrame<*>.reveal(size: Size): Shape {
  val source = surface ?: return RectangleShape
  if (pullingArtwork || motion.phase == MotionPhase.SHOWN) return RectangleShape
  // 在图层更新时读取手势和进度，不能让缓存的轮廓沿用上一帧。
  val full = Rect(0f, 0f, size.width, size.height)
  val p = motion.value
  val round = if (kind == PageKind.PARTS) lateCorner(p) else p
  val corners = motionCorners(source.corners, MotionCorners(screenCorner), round)
  val rect = if (pullingSurface) artworkBounds(full) else motionRect(source.bounds, full, p)
  val edge = Outline.Rounded(corners.outline(rect))
  return object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = edge
  }
}

/** 页面正文的外框：展开和收回途中裁在底色范围内，不画到下层页面上去。图文动态往回缩时还要整张缩小。 */
fun Modifier.pageClip(): Modifier = composed {
  val frame = LocalPageFrame.current ?: return@composed this
  if (frame.menu != null) return@composed this
  val clipped = graphicsLayer {
    val inside = frame.surface != null && frame.motion.phase != MotionPhase.SHOWN && !frame.pullingArtwork
    shape = if (inside) frame.reveal(size) else RectangleShape
    clip = inside
  }
  if (frame.kind == PageKind.PARTS || frame.kind == PageKind.SURFACE) clipped.foldingPaper(frame) else clipped
}

/**
 * 正文跟着页面那条进度显出、上浮，返回、下拉原路倒走；里面的东西都不再单独淡。图文动态有自己的走法。
 * [kept] 见 [playlistDetailReveal]。
 */
fun Modifier.pageBody(kept: Boolean = false): Modifier = composed {
  val frame = LocalPageFrame.current ?: return@composed this
  if (frame.menu != null || frame.kind != PageKind.COVER && frame.kind != PageKind.SURFACE) return@composed this
  playlistDetailReveal(kept, if (frame.kind == PageKind.SURFACE) 28.dp else 24.dp).then(if (kept) Modifier else Modifier.onPlaced { frame.paper = it })
}

private fun Modifier.consumeTouches(): Modifier = pointerInput(Unit) {
  awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false).consume()
    do {
      val event = awaitPointerEvent()
      event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
  }
}
