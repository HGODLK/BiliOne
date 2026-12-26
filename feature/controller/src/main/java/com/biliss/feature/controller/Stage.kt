package com.biliss.feature.controller

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.BiliPink
import com.biliss.core.design.Corner
import com.biliss.core.design.GlassTone
import com.biliss.core.design.PadKeys
import com.biliss.core.design.Spinner
import com.biliss.core.design.formatDuration
import com.biliss.core.design.glass
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackStatus
import com.biliss.core.playerui.FullStage
import com.biliss.core.playerui.PlayerClock
import com.biliss.core.playerui.PlayerController
import com.biliss.core.playerui.PlayerHud
import com.biliss.core.playerui.ownedSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 一次打开：从哪张卡放大，[flies] 为 false 时是在画面里直接换成下一个。 */
@Stable
class PadPlay internal constructor(val route: Route, val cover: String, val flies: Boolean, serial: Int) {
  val key = "pad:$serial"
}

/** 播放页和主页之间要说的几句话。 */
@Stable
internal class PadStageHost(
  /** 卡片封面此刻的位置。 */
  val from: () -> Rect?,
  val onOpen: PadOpen,
  /** 开始往回缩，把看到哪里交出来。 */
  val onLeaving: (PadRecent?) -> Unit,
  /** 已经缩回卡片。 */
  val onClosed: () -> Unit,
)

/** 播完以后能接着看的。 */
internal class PadNext(val title: String, val cover: String, val play: () -> Unit)

/**
 * 控制器模式的播放：平时只有画面。
 * 左右快退快进 5 秒，按一下确认暂停，按住 3 倍速，下键出面板，菜单键出点赞这些，返回一层层退。
 */
@Composable
internal fun PadStage(
  play: PadPlay,
  controller: PlayerController,
  host: PadStageHost,
  title: String,
  note: String,
  /** 变化时重新加载；为 null 表示资料还没准备好。 */
  mediaKey: Any?,
  onLoad: (ready: Boolean) -> Unit,
  recent: () -> PadRecent?,
  buttons: (PadDeck) -> List<PadItem>,
  menu: ((PadDeck) -> PadBoard)? = null,
  next: PadNext? = null,
  related: List<FeedCard> = emptyList(),
  /** 放不了的原因；[onRetry] 不为 null 时按确认重试。 */
  trouble: String? = null,
  onRetry: (() -> Unit)? = null,
  underlay: @Composable BoxScope.(settled: Boolean) -> Unit,
) {
  val live = !controller.seekable
  val deck = remember { PadDeck() }
  val scope = rememberCoroutineScope()
  val engine = controller.engine
  val progress = remember { Animatable(if (play.flies) 0f else 1f) }
  var settled by remember { mutableStateOf(!play.flies) }
  var leaving by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    // 第一次排版最重，画完再起步。
    repeat(2) { withFrameNanos { } }
    progress.animateTo(1f, motionTween(Pace.STAGE))
    settled = true
  }
  fun close() {
    if (leaving) return
    leaving = true
    deck.hide()
    host.onLeaving(recent())
    engine.pause(controller.key)
    scope.launch {
      progress.animateTo(0f, motionTween(Pace.STAGE_BACK))
      host.onClosed()
    }
  }

  val load by rememberUpdatedState(onLoad)
  LaunchedEffect(mediaKey) {
    if (mediaKey == null || leaving) return@LaunchedEffect
    controller.ended = false
    load(settled)
  }
  LaunchedEffect(settled) { if (settled && !leaving) engine.play(controller.key) }
  DisposableEffect(Unit) { onDispose { engine.stop(controller.key) } }

  val status = controller.ownedSnapshot()?.status
  val failure = trouble ?: (status as? PlaybackStatus.Failed)?.message
  val retry = if (trouble != null) onRetry else ({ engine.retry(controller.key) })

  // 播完了接着放下一集，没有就给几个推荐。
  val ending = remember { PadEnding(controller, host) }
  ending.next = next
  ending.related = related
  ending.cover = play.cover
  LaunchedEffect(controller.ended, next?.title) {
    if (!controller.ended || live || leaving) return@LaunchedEffect
    deck.open(ending.board)
    if (next == null || !controller.settings.autoPlayNext) return@LaunchedEffect
    for (left in controller.settings.autoNextCountdownSeconds.coerceIn(3, 10) downTo 1) {
      ending.left = left
      delay(1_000)
    }
    ending.left = 0
    deck.hide()
    next.play()
  }
  LaunchedEffect(controller.ended) { if (!controller.ended) { ending.left = 0; if (deck.board === ending.board) deck.hide() } }

  // 放着的时候面板自己收起；停着、播完了或者正在挑选项就留着。
  val clock = controller.clock
  LaunchedEffect(deck.shown, deck.board, deck.touches, clock.playing) {
    if (!deck.shown || controller.ended || !live && !clock.playing) return@LaunchedEffect
    delay(if (deck.board == null) controller.settings.controlsTimeoutSeconds.coerceIn(1, 15) * 1_000L else 12_000L)
    deck.hide()
  }

  val hold = remember { arrayOfNulls<Job>(1) }
  val fast = remember { booleanArrayOf(false) }
  val pulse = remember { longArrayOf(0L) }
  var peek by remember { mutableIntStateOf(0) }
  var peeking by remember { mutableStateOf(false) }
  LaunchedEffect(peek) {
    if (peek == 0) return@LaunchedEffect
    peeking = true
    delay(1_400)
    peeking = false
  }
  fun toggle() {
    controller.togglePlay()
    if (deck.shown) deck.touches++ else if (clock.playing) deck.hide() else deck.main(true)
  }
  fun seek(step: Long) {
    peek++
    controller.seekBy(step)
  }
  PadKeys { press ->
    if (leaving) return@PadKeys true
    deck.touches++
    // 松手只对按住倍速有意义。
    if (!press.down) {
      hold[0]?.let { job ->
        job.cancel()
        hold[0] = null
        if (fast[0]) controller.holdSpeed(false) else toggle()
        fast[0] = false
      }
      return@PadKeys true
    }
    val act = stageAct(press.key, deck.shown, deck.board != null, deck.onBar, live, failure != null)
    val repeats = act == StageAct.SEEK_BACK || act == StageAct.SEEK_AHEAD || act == StageAct.MOVE
    if (press.repeat > 0) {
      if (!repeats) return@PadKeys true
      // 系统连发很密，快进按固定的节奏走。
      val now = SystemClock.uptimeMillis()
      if (act != StageAct.MOVE && now - pulse[0] < 140L) return@PadKeys true
      pulse[0] = now
    }
    when (act) {
      StageAct.NONE -> Unit
      StageAct.CLOSE -> close()
      StageAct.BACK -> if (controller.ended) close() else deck.back()
      StageAct.SEEK_BACK -> seek(-STEP_MS)
      StageAct.SEEK_AHEAD -> seek(STEP_MS)
      StageAct.HOLD -> {
        hold[0]?.cancel()
        hold[0] = scope.launch {
          delay(HOLD_MS)
          fast[0] = true
          controller.holdSpeed(true)
        }
      }
      StageAct.TOGGLE -> toggle()
      StageAct.SHOW -> { deck.main(!live); deck.cursor.select(MAIN, 0) }
      StageAct.SHOW_MENU -> menu?.let { deck.open(it(deck)) }
      StageAct.HIDE -> deck.hide()
      StageAct.TO_BAR -> deck.bar(true)
      StageAct.TO_BUTTONS -> deck.bar(false)
      StageAct.MOVE -> deck.cursor.move(press.key)
      StageAct.PICK -> deck.cursor.item?.act?.invoke()
      StageAct.RETRY -> retry?.invoke()
    }
    true
  }

  BoxWithConstraints(Modifier.fillMaxSize()) {
    val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val corner = with(LocalDensity.current) { 14.dp.toPx() }
    FullStage(controller, play.cover, size, host.from, corner, { progress.value }, settled, leaving, deck.shown || peeking, underlay) {
      PadCanvas {
        val dim by animateFloatAsState(if (controller.ended || failure != null) .6f else 0f, motionTween(), label = "dim")
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = dim) })
        if (failure != null) Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
          Text(failure, color = Color.White, style = MaterialTheme.typography.titleMedium)
          if (retry != null) Text("按确认重试", color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodyMedium)
        } else if (status == PlaybackStatus.Loading || status == null || clock.buffering) Spinner(Modifier.align(Alignment.Center), 42.dp, Color.White)
        Hud(controller.hud)
        Slim(clock, peeking && !deck.shown && !live)
        Panel(deck, controller, title, note, live) { buttons(deck) }
      }
    }
  }
}

/** 播完以后那一排：下一集在最前，然后是重播和推荐。 */
@Stable
private class PadEnding(private val controller: PlayerController, private val host: PadStageHost) {
  var next by mutableStateOf<PadNext?>(null)
  var related by mutableStateOf(emptyList<FeedCard>())
  var left by mutableIntStateOf(0)
  var cover = ""

  val board = PadBoard("end", "接着看", ShelfKind.COVER) {
    buildList {
      next?.let { add(PadItem("next", it.title, if (left > 0) "$left 秒后播放" else "下一集", it.cover, "下一集") { it.play() }) }
      add(PadItem("again", "重新播放", "", cover, "重播") { controller.seekTo(0L); controller.engine.play(controller.key) })
      addAll(related.take(12).map { it.pad(host.onOpen) })
    }
  }
}

@Composable
private fun BoxScope.Hud(hud: PlayerHud?) {
  var last by remember { mutableStateOf(hud) }
  if (hud != null) last = hud
  AnimatedVisibility(hud != null, Modifier.align(Alignment.TopCenter).padding(top = 40.dp), enter = fadeIn(motionTween(Pace.TOUCH)), exit = fadeOut(motionTween(Pace.TOUCH))) {
    Row(Modifier.glass(CircleShape, GlassTone.MEDIA).padding(horizontal = 18.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      last?.let { if (it.icon == Icons.Rounded.FastForward) Icon(it.icon, it.label, Modifier.size(24.dp), tint = Color.White) else Text(it.label, color = Color.White, style = MaterialTheme.typography.titleSmall) }
    }
  }
}

/** 没开面板就快退快进时，底边露一条细细的进度。 */
@Composable
private fun BoxScope.Slim(clock: PlayerClock, shown: Boolean) {
  AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter).padding(horizontal = 40.dp, vertical = 26.dp), enter = fadeIn(motionTween(Pace.TOUCH)), exit = fadeOut(motionTween())) {
    Row(Modifier.glass(CircleShape, GlassTone.MEDIA).padding(horizontal = 18.dp, vertical = 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Times(clock) { Line(clock, Modifier.weight(1f)) { 0f } } }
  }
}

@Composable
private fun Times(clock: PlayerClock, line: @Composable () -> Unit) {
  Text(formatDuration(clock.shownMs / 1000), color = Color.White, style = MaterialTheme.typography.labelLarge)
  line()
  Text(formatDuration(clock.durationMs / 1000), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Line(clock: PlayerClock, modifier: Modifier, on: () -> Float) {
  Canvas(modifier.height(22.dp)) {
    val y = size.height / 2
    val stroke = (3f + 4f * on()).dp.toPx()
    val total = clock.durationMs.coerceAtLeast(1L).toFloat()
    fun line(fraction: Float, color: Color) { if (fraction > 0f) drawLine(color, Offset(0f, y), Offset(size.width * fraction.coerceAtMost(1f), y), stroke, StrokeCap.Round) }
    line(1f, Color.White.copy(alpha = .24f))
    line(clock.bufferedMs / total, Color.White.copy(alpha = .28f))
    val played = (clock.shownMs / total).coerceIn(0f, 1f)
    line(played, BiliPink)
    if (on() > 0f) drawCircle(Color.White, 8.dp.toPx() * on(), Offset(size.width * played, y))
  }
}

/** 底下那块玻璃。里面换层时只换那一排，玻璃跟着长高变矮。 */
@Composable
private fun BoxScope.Panel(deck: PadDeck, controller: PlayerController, title: String, note: String, live: Boolean, buttons: () -> List<PadItem>) {
  val shown = animateFloatAsState(if (deck.shown) 1f else 0f, motionTween(), label = "panel")
  val mounted by remember { derivedStateOf { shown.value > 0f } }
  if (!mounted && !deck.shown) return
  val main = PadBoard(MAIN, title, ShelfKind.WORDS, buttons)
  // 收起的路上保持原来那一层。
  val board = deck.board ?: main
  val shelf = PadShelf(board.id, "", board.items(), board.kind)
  Column(Modifier.align(Alignment.BottomCenter).padding(24.dp).fillMaxWidth().graphicsLayer {
    alpha = shown.value
    translationY = (1f - shown.value) * 40.dp.toPx()
  }.glass(RoundedCornerShape(Corner.Panel), GlassTone.MEDIA).animateContentSize(motionTween()).padding(vertical = 16.dp), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
      Text(board.title, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (deck.board == null && note.isNotBlank()) Text(note, color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    val bar = animateFloatAsState(if (deck.onBar) 1f else 0f, motionTween(), label = "bar")
    if (deck.board == null && !live) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
      Times(controller.clock) { Line(controller.clock, Modifier.weight(1f)) { bar.value } }
    }
    SideEffect { deck.cursor.shelves = listOf(shelf) }
    val on = animateFloatAsState(if (deck.onBar) 0f else 1f, motionTween(), label = "buttons")
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
      key(shelf.id) {
        if (shelf.items.isEmpty()) Text("这里还没有内容", Modifier.padding(start = 24.dp, bottom = 12.dp), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodyMedium)
        else Shelf(shelf, deck.cursor, { on.value }, maxWidth.value - 48f, 24f)
      }
    }
  }
}

internal const val MAIN = "main"
private const val STEP_MS = 5_000L
private const val HOLD_MS = 450L
