package com.biliss.core.playerui

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.PageMotion
import com.biliss.core.motion.StageEnterAnimation
import com.biliss.core.motion.StageGestureSettlement
import com.biliss.core.motion.StageReturnAnimation
import com.biliss.core.motion.pageGestureTarget
import com.biliss.core.player.PlayerEngine
import com.biliss.core.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 手势期间在画面顶上露一下的图标；亮度、音量再带一条细进度。[label] 只给读屏用。 */
data class PlayerHud(val icon: ImageVector, val label: String, val fraction: Float? = null)

/** 播放页的交互状态：全屏转场、控件显隐，以及所有手势落到哪个动作上。 */
@Stable
class PlayerController(
  val key: String,
  val engine: PlayerEngine,
  private val activity: Activity?,
  context: Context,
  private val scope: CoroutineScope,
  val clock: PlayerClock,
) : PlayerGestureTarget {
  val fullscreen =
    PageMotion(scope, false, 480, 360, StageReturnAnimation, StageEnterAnimation,
      StageGestureSettlement, immediateGestureHandoff = true).apply { waitForTarget = false }
  /** 进出全屏都走这里，它管转屏和手指推动的位移。 */
  val screen = FullscreenControl(scope, fullscreen) { host }
  var controlsVisible by mutableStateOf(false)
  internal val controlOpacity = androidx.compose.animation.core.Animatable(0f)
  internal val backOpacity = androidx.compose.animation.core.Animatable(0f)

  init {
    screen.hideControls = {
      controlsVisible = false
      snapshotFlow { controlOpacity.value == 0f && backOpacity.value == 0f }.first { it }
    }
  }
  /** 每次操作都更新，控件自动隐藏的倒计时据此重来。 */
  var interaction by mutableStateOf(0)
    private set
  var hud by mutableStateOf<PlayerHud?>(null)
    private set
  var seeking by mutableStateOf(false)
    private set
  /** 手指上滑到取消区，松手不跳。 */
  var seekCancelling by mutableStateOf(false)
    private set
  /** 正在写弹幕：输入框展开，控件不自动收起。 */
  var composing by mutableStateOf(false)
  var locked by mutableStateOf(false)
  /** 正在放 HDR 或杜比视界：亮度由播放页接管。 */
  internal var highRange by mutableStateOf(false)
  /** 全屏时右上角小字底下有多亮，字色跟着换。 */
  internal var cornerLight by mutableFloatStateOf(0f)
  private var editing = false
  /** 本页播到结尾；从子页返回后仍保持，直到重播或换集。 */
  var ended by mutableStateOf(false)
  /** 只影响当前页面，不改设置里的默认值。 */
  var danmakuOn by mutableStateOf(true)
  var speed by mutableFloatStateOf(1f)
    private set
  var aspect: Float
    get() = screen.aspect
    internal set(value) {
      screen.aspect = value
    }
  /** 直播没有进度，横滑、长按倍速和双击暂停都不启用。 */
  var seekable = true
  /** 控件是否放得下整排文字按钮。 */
  val roomy: Boolean
    get() = roomy(screen.expanded)
  internal fun roomy(expanded: Boolean): Boolean = (if (expanded) fullSize.width / density else inlineWidthDp) >= 560f
  internal var inlineWidthDp by mutableFloatStateOf(0f)
  /** 窗口里那块画面的大小。 */
  internal var inlineBase by mutableStateOf(Size.Zero)
  internal val inlineSize: Size
    get() = Size(inlineBase.width, inlineBase.height + stretch.grown)
  /** 全屏时画面自己的宽高，屏幕竖着时是对调过的。 */
  internal val fullSize: Size
    get() = if (screen.turn != 0) Size(host.height, host.width) else host
  /** 停稳以后的大小，竖着的视频算要去的那一头。 */
  internal fun restSize(expanded: Boolean): Size = if (expanded) fullSize else Size(inlineBase.width, inlineBase.height + if (stretch.goal) stretch.room else 0f)
  internal fun sideSize(expanded: Boolean): Size = if (expanded) fullSize else inlineSize
  /** 正在进出全屏，或者两头正在排好准备起步。 */
  val changing: Boolean
    // request 先改目标再启动动画。准备帧与退出起步帧仍按实际进度排两套控件。
    get() = screen.preparing || fullscreen.moving || fullscreen.phase == MotionPhase.PREPARING ||
      (fullscreen.wantsOpen && fullscreen.phase == MotionPhase.HIDDEN) ||
      (!fullscreen.wantsOpen && fullscreen.phase == MotionPhase.SHOWN)
  /** 竖着的视频往下拉大。 */
  val stretch = PictureStretch(scope)
  var host by mutableStateOf(Size.Zero)
  internal var safeArea by mutableStateOf(PlayerSafeArea(0f, 0f, 0f, 0f, 0f))

  /** 真画面、旋转定格帧、人物防挡和玻璃取样共用同一个等比缩放。 */
  internal fun pictureScale(): Float {
    val progress = if (screen.forced) 1f else fullscreen.value.coerceIn(0f, 1f)
    if (progress == 0f) return 1f
    val target = safeArea.rotated(screen.turn).pictureScale(fullSize, aspect)
    return 1f + (target - 1f) * progress
  }
  var density = 1f
  var settings = AppSettings()

  private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val resolver = context.contentResolver
  private var level = 0f

  fun touch() {
    interaction++
  }

  fun toggleFullscreen() = screen.toggle()

  /** 从全屏里打开其他页面前先退出全屏，避免新页面继承横屏。 */
  fun leaveFullscreen(then: () -> Unit) {
    if (!fullscreen.mounted) return then()
    screen.request(false)
    scope.launch {
      snapshotFlow { fullscreen.phase }.first { it == MotionPhase.HIDDEN }
      then()
    }
  }

  /** 开始写弹幕、说话：画面替屏幕转着的先切成真横屏，键盘才是正的。 */
  fun compose(then: () -> Unit = { composing = true }) {
    if (screen.controlsBlocked) return
    showControls()
    if (screen.turn == 0 || !fullscreen.wantsOpen) then() else scope.launch { screen.level(); then() }
  }

  fun showControls() {
    if (screen.controlsBlocked) return
    controlsVisible = true
    touch()
  }

  fun toggleLock() {
    if (screen.controlsBlocked) return
    locked = !locked
    showControls()
  }

  fun changeSpeed(value: Float) {
    speed = value
    engine.setSpeed(key, value)
  }

  /** 从底栏接过来的保持原来的倍速。 */
  internal fun adoptSpeed(value: Float) {
    speed = value
  }

  fun togglePlay() {
    ended = false
    engine.togglePlay(key)
    clock.sync()
    touch()
  }

  fun seekTo(positionMs: Long) {
    ended = false
    engine.seekTo(key, positionMs)
    clock.sync()
    touch()
  }

  fun seekBy(deltaMs: Long) {
    clock.sync()
    if (!seekable || clock.durationMs <= 0L) return
    seekTo((clock.positionMs + deltaMs).coerceIn(0L, clock.durationMs))
    flash(PlayerHud(if (deltaMs > 0) Icons.Rounded.Forward5 else Icons.Rounded.Replay5, if (deltaMs > 0) "快进 ${deltaMs / 1000} 秒" else "快退 ${-deltaMs / 1000} 秒"))
  }

  private var flashJob: Job? = null

  private fun flash(next: PlayerHud) {
    hud = next
    flashJob?.cancel()
    flashJob = scope.launch {
      delay(650)
      hud = null
    }
  }

  override fun pinch(open: Boolean) {
    if (settings.twoFingerFullscreenGesture && open != fullscreen.wantsOpen) toggleFullscreen()
  }

  override fun twoFingerDoubleTap(right: Boolean) {
    if (settings.twoFingerSeekGesture) seekBy(if (right) 5_000L else -5_000L)
  }

  override fun chooseVertical(xFraction: Float, downward: Boolean) =
    if (!fullscreen.wantsOpen && stretches(downward) && sideAction(xFraction, settings.brightnessGesture && !highRange, settings.volumeGesture) == null) VerticalAction.STRETCH
    else verticalAction(fullscreen.wantsOpen, xFraction, downward, settings.brightnessGesture && !highRange, settings.volumeGesture)

  private fun stretches(downward: Boolean) = if (downward) stretch.canGrow else stretch.grown > 0f

  /** 从这里往下拉是不是要返回；两侧留给亮度和音量。 */
  internal fun pullsPage(xFraction: Float): Boolean = sideAction(xFraction, settings.brightnessGesture && !highRange, settings.volumeGesture) == null

  /** 亮度只在播放页里有效，离开时交还系统。 */
  internal fun releaseBrightness() {
    if (highRange) return
    activity?.window?.let { it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
  }

  override fun beginVertical(action: VerticalAction): Boolean =
    when (action) {
      // 进全屏时画面只跟着手指往上顶，出全屏时往下拉，都是松手才开始变大变小。
      VerticalAction.ENTER_FULLSCREEN -> screen.beginPush()
      VerticalAction.EXIT_FULLSCREEN -> screen.beginPush()
      VerticalAction.STRETCH -> true
      VerticalAction.BRIGHTNESS -> {
        level = currentBrightness()
        true
      }
      VerticalAction.VOLUME -> {
        level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        true
      }
    }

  override fun moveVertical(action: VerticalAction, deltaPx: Float) {
    when (action) {
      VerticalAction.ENTER_FULLSCREEN -> screen.movePush(deltaPx, upward = true)
      VerticalAction.EXIT_FULLSCREEN -> screen.movePush(deltaPx, upward = false)
      VerticalAction.STRETCH -> stretch.drag(deltaPx)
      VerticalAction.BRIGHTNESS -> {
        level = (level - deltaPx / levelRange).coerceIn(.01f, 1f)
        activity?.window?.let { window ->
          window.attributes = window.attributes.apply { screenBrightness = level }
        }
        hud = PlayerHud(brightnessIcon(level), "亮度", level)
      }
      VerticalAction.VOLUME -> {
        level = (level - deltaPx / levelRange).coerceIn(0f, 1f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * maxVolume), 0)
        hud = PlayerHud(volumeIcon(Math.round(level * maxVolume)), "音量", level)
      }
    }
  }

  override fun endVertical(action: VerticalAction, velocityPx: Float, distancePx: Float, completed: Boolean) {
    hud = null
    val velocityDp = velocityPx / density
    val distanceDp = distancePx / density
    when (action) {
      VerticalAction.ENTER_FULLSCREEN -> {
        val open = pageGestureTarget(-distancePx / fullscreenRange, -velocityDp, -distanceDp, original = false, completed = completed, threshold = .5f, commitDistanceDp = 72f)
        if (open) screen.request(true) else screen.releasePush(velocityPx)
      }
      VerticalAction.EXIT_FULLSCREEN -> {
        val stay = pageGestureTarget(1f - distancePx / fullscreenRange, -velocityDp, -distanceDp, original = true, completed = completed, threshold = .5f, commitDistanceDp = 72f)
        if (stay) screen.releasePush(velocityPx) else screen.request(false)
      }
      VerticalAction.STRETCH -> stretch.settle(velocityPx)
      VerticalAction.BRIGHTNESS,
      VerticalAction.VOLUME -> Unit
    }
  }

  override fun tap() {
    if (screen.controlsBlocked) return
    if (composing) {
      composing = false
      return
    }
    controlsVisible = !controlsVisible
    touch()
  }

  override fun doubleTap() {
    if (seekable) togglePlay() else tap()
  }

  override fun holdSpeed(active: Boolean) {
    if (!seekable) return
    engine.setSpeed(key, if (active) HOLD_SPEED else speed)
    hud = if (active) PlayerHud(Icons.Rounded.FastForward, "倍速播放") else null
  }

  override fun beginSeek(): Boolean {
    clock.sync()
    if (!seekable || !settings.horizontalSeekGesture || clock.durationMs <= 0L || !engine.isActive(key)) return false
    scrubTo(clock.positionMs, false)
    return true
  }

  /** 手指直接按在进度条上，或横划画面。 */
  internal fun scrubTo(positionMs: Long, cancel: Boolean) {
    seeking = true
    seekCancelling = cancel
    clock.scrubMs = positionMs.coerceIn(0L, clock.durationMs)
    touch()
  }

  override fun moveSeek(deltaFraction: Float, cancel: Boolean) {
    // 横划整个画面对应 90 秒，短视频不超过总时长。
    val span = minOf(90_000L, clock.durationMs)
    scrubTo(((clock.scrubMs ?: 0L) + deltaFraction * span).toLong(), cancel)
  }

  override fun endSeek(commit: Boolean) {
    val target = clock.scrubMs
    seeking = false
    if (commit && !seekCancelling && target != null) seekTo(target) else clock.scrubMs = null
    seekCancelling = false
  }

  private val maxVolume
    get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
  private fun volumeIcon(step: Int) = when {
    step <= 0 -> Icons.AutoMirrored.Rounded.VolumeOff
    step < maxVolume / 2f -> Icons.AutoMirrored.Rounded.VolumeDown
    else -> Icons.AutoMirrored.Rounded.VolumeUp
  }
  /** 从头到尾调满要滑多远；没全屏时画面矮，手指走半个屏幕宽就够。 */
  private val levelRange
    get() = (if (fullscreen.wantsOpen) host.height * .7f else host.minDimension * .6f).coerceAtLeast(1f)
  private val fullscreenRange
    get() = (host.height * .5f).coerceAtLeast(1f)

  /** 写长评论时先停下，写完再接着放；原本就停着的不动。 */
  fun pauseWhileEditing(open: Boolean) {
    if (open && clock.playing) {
      editing = true
      engine.pause(key)
    } else if (!open && editing) {
      editing = false
      engine.play(key)
    }
  }

  internal fun systemBrightness(): Float = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f

  private fun currentBrightness(): Float {
    val window = activity?.window?.attributes?.screenBrightness ?: -1f
    if (window >= 0f) return window
    return systemBrightness()
  }
}

private fun brightnessIcon(level: Float) = when {
  level < .34f -> Icons.Rounded.BrightnessLow
  level < .67f -> Icons.Rounded.BrightnessMedium
  else -> Icons.Rounded.BrightnessHigh
}

private const val HOLD_SPEED = 3f
