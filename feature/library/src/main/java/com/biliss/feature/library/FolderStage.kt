package com.biliss.feature.library

import com.biliss.core.motion.playlistPullGesture
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.BiliPink
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.RoundAction
import com.biliss.core.design.SharpCover
import com.biliss.core.design.Spinner
import com.biliss.core.design.formatDuration
import com.biliss.core.design.pressable
import com.biliss.core.motion.MotionPhase
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.PlayerRoute
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.PlaybackStatus
import com.biliss.core.player.PlayerEngine
import com.biliss.core.player.RecentVideo
import com.biliss.core.player.RecentVideoStore
import com.biliss.core.playerui.PanelPlayer
import com.biliss.core.playerui.PanelStage
import com.biliss.core.playerui.PanelVideo
import com.biliss.core.playerui.PlayerClock
import kotlin.math.roundToInt

/** 收藏夹左边那块画面：点列表里的视频或播放按钮就在这里放，离开收藏夹就停。 */
@Stable
internal class FolderStage(private val frame: PageFrame<Route>, val stack: PageStack<Route>, private val sourceKey: String, val panel: PanelPlayer, private val context: Context, private val videos: () -> List<FeedCard>, private val more: () -> Unit) {
  val engine = PlayerEngine.get(context)
  val clock = PlayerClock(engine.player)
  /** 摆在左边的视频；还没放过就是 null，显示收藏夹自己的封面。 */
  val current: PanelVideo?
    get() = panel.video.takeIf { panel.host == frame.key }
  private var last = -1

  private fun index(): Int {
    val aid = (current?.route as? Route.Video)?.card?.aid
    val at = videos().indexOfFirst { it.aid == aid }
    if (at >= 0) last = at
    return last
  }

  fun select(card: FeedCard) {
    val selected = current?.route as? Route.Video
    if (selected?.card?.aid == card.aid) open() else play(card)
  }

  private fun play(card: FeedCard) {
    val video = card.mini()
    panel.rest(frame.key, video)
    RecentVideoStore.get(context).remember(RecentVideo(card.bvid, card.aid, card.title, card.coverUrl, card.uploaderName, 0L, card.durationSeconds * 1000, 1, card.cid))
    panel.start(video, PlaybackRequest(PanelPlayer.KEY, (video.route as Route.Video).url, video.title, video.note, video.cover))
  }

  /** 前一个或后一个；没有了返回 false。 */
  fun step(by: Int): Boolean {
    val list = videos()
    val at = index() + by
    if (at >= list.size - 3) more()
    play(list.getOrNull(at) ?: return false)
    return true
  }

  fun toggle() {
    val video = current
    when {
      video == null -> step(1)
      panel.active -> panel.toggle()
      else -> videos().firstOrNull { it.aid == (video.route as? Route.Video)?.card?.aid }?.let(::play) ?: step(1)
    }
  }

  fun open() {
    val video = current ?: return
    // 左侧预览是唯一的播放来源。首次布局就确定手势返回位置，不再等播放页落稳。
    stack.open(video.route, sourceKey)
    stack.top?.takeIf { it.route === video.route }?.returnKey = sourceKey
  }
}

private fun FeedCard.mini(route: Route.Video = Route.Video(this)) = PanelVideo(route, title, uploaderName, coverUrl)

@Composable
internal fun rememberFolderStage(frame: PageFrame<Route>, videos: () -> List<FeedCard>, more: () -> Unit): FolderStage {
  val context = LocalContext.current.applicationContext
  val stack = requireStack()
  val list by rememberUpdatedState(videos)
  val load by rememberUpdatedState(more)
  val key = rememberSourceKey("folder", "stage")
  val stage = remember(frame, key) { FolderStage(frame, stack, key, PanelPlayer.get(context), context, { list() }, { load() }) }
  DisposableEffect(stage) { onDispose { if (frame !in stack.frames) stage.panel.vacate(frame.key) } }
  val snapshot by stage.engine.snapshot.collectAsStateWithLifecycle()
  val auto = LocalAppSettings.current.autoPlayNext
  if (stage.current != null && snapshot.key == PanelPlayer.KEY) LaunchedEffect(stage, auto) { stage.clock.run(500L) { if (it && auto && frame.motion.wantsOpen) stage.step(1) } }
  return stage
}

/** 左边的画面，和页面一起进出；上面又开了别的页面时先停下，只留封面。 */
@Composable
internal fun FolderStageLayer(stage: FolderStage, frame: PageFrame<Route>, atTop: () -> Boolean, region: () -> Rect?) {
  val stack = requireStack()
  val key = rememberSourceKey("folder", "stage")
  val video = stage.current ?: return
  val snapshot by stage.engine.snapshot.collectAsStateWithLifecycle()
  val live = snapshot.key == PanelPlayer.KEY
  val corner = with(LocalDensity.current) { FeatureCorner.toPx() }
  val motion = frame.motion
  val above = stack.frames.dropWhile { it !== frame }.drop(1).lastOrNull { it.covers }
  // 页面准备时画布继续留在原位，播放页开始运动时才换宿主。
  val handingOver = above?.sourceKey == key && above.motion.phase == MotionPhase.PREPARING
  LaunchedEffect(above, motion.wantsOpen) { if (above != null && above.route !is PlayerRoute || !motion.wantsOpen) stage.panel.pause() }
  // 参考 MusicOne FlyingPlaylistArtwork.kt 49–55 行、FlyingPlayerControls.kt 170–180 行。
  // 只改变容器的可用范围，视频始终等比放进容器。用浮点位置交接，避免整像素底座引入位移。
  Box(Modifier.layout { measurable, constraints ->
    val home = region() ?: Rect.Zero
    val area = if (frame.artworkFlying && !home.isEmpty) frame.artworkBounds(home) else home
    val child = measurable.measure(Constraints.fixed(area.width.roundToInt().coerceAtLeast(0), area.height.roundToInt().coerceAtLeast(0)))
    layout(constraints.maxWidth, constraints.maxHeight) {
      child.placeWithLayer(0, 0) {
        translationX = area.left
        translationY = area.top
        alpha = if (frame.artworkFlying) motion.value else 1f
      }
    }
  }.pageSource(key, corner).graphicsLayer {
    shape = RoundedCornerShape(corner)
    clip = true
  }.playlistPullGesture(motion, frame.pull, { stack.close(frame) }) { _, _ -> atTop() }
    .pressable(pressedScale = 1f) { stage.open() }) {
    val receiving = above?.returnKey == key && !above.motion.wantsOpen
    val attached = (handingOver || live && (above == null || receiving && stage.panel.still != null)) && !stage.panel.landing
    if (attached) {
      PanelStage(stage.engine, video.aspect, stage.panel.still, Modifier.fillMaxSize())
    }
    // 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。先挂预览层，收到首帧再揭开封面。
    val covered = androidx.compose.animation.core.animateFloatAsState(
      if ((attached || stage.panel.landing) && (snapshot.firstFrameRendered || stage.panel.still != null)) 0f else 1f,
      com.biliss.core.motion.motionTween(com.biliss.core.motion.Pace.TOUCH), label = "预览封面")
    Box(Modifier.matchParentSize().graphicsLayer { alpha = covered.value }) { SharpCover(video.cover) }
    if (live && snapshot.status == PlaybackStatus.Loading) Spinner(Modifier.align(Alignment.Center), 34.dp, Color.White)
  }
}

/** 进入收藏夹就显示完整控制栏，预览尚未开始时播放第一条。 */
@Composable
internal fun FolderControls(stage: FolderStage, ready: Boolean) {
  val snapshot by stage.engine.snapshot.collectAsStateWithLifecycle()
  val live = stage.current != null && snapshot.key == PanelPlayer.KEY
  val clock = stage.clock
  val playing = live && clock.playing
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
      Text(formatDuration(if (live) clock.positionMs / 1000 else 0L), color = muted, style = MaterialTheme.typography.labelMedium)
      val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f)
      Box(Modifier.weight(1f).height(24.dp).pointerInput(clock, live) { detectTapGestures { at -> if (live && clock.durationMs > 0) stage.engine.player.seekTo((at.x / size.width * clock.durationMs).toLong()) } }.drawBehind {
        val bar = 4.dp.toPx()
        val y = (size.height - bar) / 2
        val done = if (live && clock.durationMs > 0) (clock.positionMs / clock.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        drawRoundRect(track, Offset(0f, y), Size(size.width, bar), CornerRadius(bar))
        drawRoundRect(BiliPink, Offset(0f, y), Size(size.width * done, bar), CornerRadius(bar))
      })
      Text(formatDuration(if (live) clock.durationMs / 1000 else 0L), color = muted, style = MaterialTheme.typography.labelMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
      RoundAction(Icons.Rounded.SkipPrevious, "上一个", { stage.step(-1) })
      InkButton(if (playing) "暂停" else "播放", stage::toggle, Modifier.width(150.dp), if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, enabled = ready || live)
      RoundAction(Icons.Rounded.SkipNext, "下一个", { stage.step(1) })
    }
  }
}
