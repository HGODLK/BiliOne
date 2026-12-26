package com.biliss.core.playerui

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.biliss.core.motion.MotionPhase
import com.biliss.core.motion.PageMotion
import com.biliss.core.motion.PixelPrecision
import com.biliss.core.motion.Pull
import com.biliss.core.motion.findActivity
import com.biliss.core.motion.fullscreenOrientation
import com.biliss.core.motion.isPhone
import com.biliss.core.motion.motionSpring
import com.biliss.core.motion.pageOrientation
import com.biliss.core.motion.showPageBars
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 参考 MusicOne FlyingPlayerControls.kt 157–186 行。转屏前收起控件，交接帧替直出画面转动。
 * 手机和平板共用视频方向，退出时先回到打开前的布局，再缩回原位。
 */
@Stable
class FullscreenControl internal constructor(private val scope: CoroutineScope, val motion: PageMotion, private val host: () -> Size) {
  internal var aspect by mutableFloatStateOf(16f / 9f)
  /** 转之前截下的一帧，盖着真画面替它转过去；停稳、真画面回来以后撤掉。 */
  internal var shot by mutableStateOf<Bitmap?>(null)
  /** 直接交给系统显示的画面另取了小图，玻璃底下有东西可以模糊。 */
  internal var mirrored by mutableStateOf(false)
  internal var waitingForControls by mutableStateOf(false)
    private set
  internal var hideControls: suspend () -> Unit = {}
  internal var controlsBlocked by mutableStateOf(false)
    private set

  internal fun unlockControls() {
    if (!waitingForControls && steady && shot == null && motion.wantsOpen == (motion.phase == MotionPhase.SHOWN)) controlsBlocked = false
  }

  internal var grab: suspend () -> Bitmap? = { null }
  private var grabJob: Job? = null
  /** 截不到画面，只能等系统自己转屏。 */
  internal val bySystem: Boolean
    get() = systemOnly || gaveUp
  private var systemOnly by mutableStateOf(false)
  private var sign by mutableIntStateOf(1)
  internal var push by mutableFloatStateOf(0f)
    private set
  /** 正等着屏幕转回进入前的方向。 */
  internal var returning by mutableStateOf(false)
    private set
  /** 屏幕是为这次全屏转过来的，退出时要转回去。 */
  private var flipped = false
  private var entryPortrait = true
  internal val atEntryOrientation get() = portrait == entryPortrait
  /** 系统拒绝转屏时回到实际窗口方向，不能永久停在交接帧。 */
  private var gaveUp by mutableStateOf(false)
  /** 两种排法都先排好再起步；这时还没开始动。 */
  internal var preparing by mutableStateOf(false)
    private set
  /** 画面朝哪边倒：1 顺时针，-1 逆时针；手机换一边拿时连续地转过去。 */
  private var lean by mutableFloatStateOf(1f)
  private var leanJob: Job? = null
  private var finger = 0f
  private var pushJob: Job? = null
  private var returnJob: Job? = null
  private var rotation = 0
  private var videoRotation: Int? = null
  internal var orient: (Int) -> Unit = {}

  private val portrait: Boolean
    get() = host().let { it.height > it.width }
  internal val wideVideo: Boolean
    get() = aspect > 1f
  private val needsTurn: Boolean
    get() = if (wideVideo) portrait else aspect > 0f && aspect < 1f && !portrait

  // 还原原布局后才释放方向锁，否则平板跟随传感器时可能在横屏里直接收回。
  private val returnOrientation: Int
    get() = if (entryPortrait) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

  /** 画面此刻要替屏幕转的方向，0 为不用转。 */
  internal val turn: Int
    get() = if (shot != null && !bySystem && needsTurn) sign else 0

  /** 转过的四分之一圈，换边拿的途中是小数。 */
  internal val tilt: Float
    get() = if (turn == 0) 0f else lean

  /** 停稳了。 */
  val steady: Boolean
    get() = !preparing && !returning && (motion.phase == MotionPhase.HIDDEN || motion.phase == MotionPhase.SHOWN && turn == 0)

  // 转屏期间保持控件收起，直到定格帧交还直出画面。
  internal val controlsCanMove: Boolean
    get() = !controlsBlocked && (!bySystem || steady)

  /** 控制器模式没有窗口态。 */
  internal var forced by mutableStateOf(false)

  /** 控件最终按哪种排法。 */
  val expanded: Boolean
    get() = forced || motion.wantsOpen

  /** 每次屏幕方向变化时记下系统角度，转回原方向的那一帧就要知道画面该朝哪边。 */
  internal fun observe(rotation: Int) {
    if (needsTurn) videoRotation?.let { point(turnBetween(rotation, it)); videoRotation = null }
    else if (motion.wantsOpen) videoRotation = rotation
    this.rotation = rotation
  }

  fun toggle() = request(!motion.wantsOpen)

  /** [right] 指手机往右边横过来；按钮和手势进全屏时按系统默认的方向。 */
  internal fun request(open: Boolean, right: Boolean = false) {
    if (returning) return
    if (open == motion.wantsOpen) {
      grabJob?.cancel()
      if (open && turn != 0 && wideVideo) face(turnBetween(rotation, landscapeRotation(rotation, portrait, right)))
      return
    }
    if (grabJob?.isActive == true) return
    if (motion.moving) return go(open, right)
    if (open && !motion.mounted) entryPortrait = portrait
    val turns = if (open) needsTurn else bySystem || !atEntryOrientation
    grabJob = scope.launch {
      try {
        if (turns) {
          // 按用户要求先让整组控件退完，再开始取帧和预排，避免露出另一方向的控件。
          waitingForControls = true
          controlsBlocked = true
          try { hideControls() } finally { waitingForControls = false }
        }
        preparing = true
        if (open) {
          gaveUp = false
          systemOnly = false
          aim(right)
        }
        if (turns && (open || !bySystem)) {
          val picture = withTimeoutOrNull(GRAB_TIMEOUT_MS) { grab() }
          shot = picture ?: shot
          systemOnly = shot == null
        }
        // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。先登记两套排版，再一起运动。
        repeat(2) { withFrameNanos { } }
        go(open, right)
      } finally {
        preparing = false
      }
    }
  }

  private fun aim(right: Boolean) {
    val wide = landscapeRotation(rotation, portrait, false)
    val target = if (wideVideo) landscapeRotation(rotation, portrait, right) else Math.floorMod(wide - 1, 4)
    point(turnBetween(rotation, target))
  }

  private fun point(to: Int) {
    leanJob?.cancel()
    sign = to
    lean = to.toFloat()
  }

  /** 全屏里换一边拿：画面连控件一起转过去，和 MusicOne 两种横屏互转同一条弹簧。 */
  internal fun face(to: Int) {
    if (to == sign || turn == 0) return
    sign = to
    leanJob?.cancel()
    leanJob = scope.launch { animate(lean, to.toFloat(), animationSpec = motionSpring(TurnStiffness, .0005f)) { value, _ -> lean = value } }
  }

  /** 平板拿到哪边，画面就朝哪边倒；窗口锁着，系统自己不转。 */
  internal fun settleTo(degrees: Int) {
    val upright = uprightRotation(degrees) ?: return
    if (turn != 0 && motion.phase == MotionPhase.SHOWN && Math.floorMod(upright - rotation, 2) == 1) face(turnBetween(rotation, upright))
  }

  /** 需要键盘时提前交给系统。窗口换向前，画面仍按原角度绘制。 */
  internal suspend fun level() {
    if (turn == 0 || !motion.wantsOpen) return
    handoff()
    repeat(2) { withFrameNanos { } }
  }

  private suspend fun handoff() {
    flipped = true
    val primary = landscapeRotation(rotation, portrait, false)
    val target = when {
      !wideVideo -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      primary == Math.floorMod(rotation + sign, 4) -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
      else -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
    }
    orient(target)
    withTimeoutOrNull(FLIP_TIMEOUT_MS) { snapshotFlow { needsTurn }.first { !it } }
    gaveUp = needsTurn
  }

  private fun go(open: Boolean, right: Boolean) {
    if (open) {
      if (motion.wantsOpen) return
      returnJob?.cancel()
      returning = false
      flipped = false
      gaveUp = false
      videoRotation = null
      aim(right)
      motion.request(true)
      releasePush()
      return
    }
    if (!motion.wantsOpen || returning) return
    if (atEntryOrientation) {
      // 在系统接受转屏请求前立刻返回，也要撤回尚未完成的方向请求。
      if (flipped || bySystem) orient(returnOrientation)
      flipped = false
      motion.request(false)
      releasePush()
      return
    }
    returning = true
    returnJob = scope.launch {
      try {
        orient(returnOrientation)
        withTimeoutOrNull(FLIP_TIMEOUT_MS) { snapshotFlow { atEntryOrientation }.first { it } }
        // 等来时方向的布局稳定再预排窗口控件。
        preparing = true
        repeat(2) { withFrameNanos { } }
      } finally {
        preparing = false
        returning = false
        flipped = false
      }
      motion.request(false)
      releasePush()
    }
  }

  /** 只有全屏动画走完才交出方向。系统拒绝旋转时回到实际窗口。 */
  internal suspend fun flip() {
    if (motion.phase != MotionPhase.SHOWN || !motion.wantsOpen || returning || flipped) return
    handoff()
  }

  internal fun beginPush(): Boolean {
    if (returning || motion.moving) return false
    pushJob?.cancel()
    finger = 0f
    return true
  }

  internal fun movePush(delta: Float, upward: Boolean) {
    finger += delta
    val limited = if (upward) finger.coerceAtMost(0f) else finger.coerceAtLeast(0f)
    push = pushed(limited, host().minDimension * .6f)
  }

  internal fun releasePush(velocity: Float = 0f) {
    pushJob?.cancel()
    if (push == 0f) return
    pushJob = scope.launch { animate(push, 0f, velocity, motionSpring(Pull.STAGE, PixelPrecision)) { value, _ -> push = value } }
  }
}

private const val FLIP_TIMEOUT_MS = 800L
private const val GRAB_TIMEOUT_MS = 200L
/** MusicOne 手机播放页转屏的弹簧刚度。 */
private const val TurnStiffness = 160f

/** 全屏期间的系统栏、屏幕方向，以及手机横过来自动进出全屏。 */
@Composable
internal fun FullscreenWindow(control: FullscreenControl, controller: PlayerController, follow: Boolean) {
  val view = LocalView.current
  val width = LocalConfiguration.current.smallestScreenWidthDp
  val activity = view.context.findActivity()
  val open = control.motion.wantsOpen
  val mounted = control.motion.mounted
  control.orient = { activity?.requestedOrientation = it }
  LaunchedEffect(control.controlsBlocked, control.steady, control.shot, open, control.motion.phase, control.preparing, control.waitingForControls) {
    if (control.controlsBlocked && control.steady && control.shot == null && !control.waitingForControls) {
      withFrameNanos { }
      control.unlockControls()
    }
  }
  val own = mounted && !control.bySystem
  DisposableEffect(own) {
    val window = activity?.window
    val before = window?.attributes?.rotationAnimation
    // 画面自己转过去，不要系统再转一遍。
    if (own) window?.rotate(WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT)
    onDispose { if (own && before != null) window.rotate(before) }
  }
  // 自绘旋转途中保持窗口边界不变，落稳后再恢复系统栏。系统旋转仍随请求切换。
  val hideBars = if (control.bySystem) open else mounted
  val target = fullscreenOrientation(width, control.aspect)
  DisposableEffect(hideBars, control.bySystem) {
    if (hideBars && activity != null) {
      WindowCompat.getInsetsController(activity.window, view).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
      }
    }
    onDispose { if (hideBars && activity != null) activity.window.showPageBars(width) }
  }
  // 缩回去、停稳了才把方向交还系统，路上不会突然转。
  DisposableEffect(mounted) { onDispose { if (mounted) activity?.requestedOrientation = pageOrientation(width) } }
  val settled = open && control.motion.phase == MotionPhase.SHOWN && !control.returning && !control.preparing && !control.bySystem
  val turned = control.turn != 0
  val systemTurn = open && control.bySystem && !control.returning
  LaunchedEffect(settled, turned, target, systemTurn) {
    // 未取得交接帧、转屏超时和正常接管使用同一目标。恢复窗口时不再抢方向。
    when {
      systemTurn -> control.orient(target)
      settled && turned -> control.flip()
      settled -> control.orient(target)
    }
  }
  val phone = isPhone(width)
  if (follow && (phone || control.wideVideo && control.turn != 0)) FollowPosture(control, controller, phone)
}

private fun android.view.Window.rotate(animation: Int) {
  attributes = attributes.apply { rotationAnimation = animation }
}

/** 手机横过来进全屏，立起来退出；系统锁了方向就不管。 */
@Composable
private fun FollowPosture(control: FullscreenControl, controller: PlayerController, phone: Boolean) {
  val context = LocalView.current.context
  val current by rememberUpdatedState(control)
  DisposableEffect(context) {
    val watch = PostureWatch()
    val listener = object : OrientationEventListener(context) {
      override fun onOrientationChanged(degrees: Int) {
        if (Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 0) return
        if (!phone) return current.settleTo(degrees)
        val posture = watch.moved(degrees) ?: return
        if (controller.locked || !current.wideVideo) return
        if (posture == Posture.UPRIGHT) current.request(false) else current.request(true, right = posture == Posture.RIGHT)
      }
    }
    if (listener.canDetectOrientation()) listener.enable()
    onDispose { listener.disable() }
  }
}
