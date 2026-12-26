package com.biliss.core.playerui

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 离开播放页时画面往哪去。 */
internal enum class Leaving {
  /** 声音停下，画面定格，缩回途中化成封面。 */
  COVER,
  /** 从收藏夹左边那块画面点开的，原样缩回那里接着放。 */
  PANEL,
}

/** 要完整看到过播放页、画面正常才能原样缩回；HDR 画面直接交给系统显示，换不了地方。 */
internal fun leavingFor(carried: Boolean, landed: Boolean, status: PlaybackStatus?, picture: Boolean, highRange: Boolean): Leaving =
  if (carried && landed && status == PlaybackStatus.Ready && picture && !highRange) Leaving.PANEL else Leaving.COVER

/** 播放页打开和离开时画面的交接。 */
@Stable
internal class StageHandoff(private val frame: PageFrame<Route>, private val controller: PlayerController, private val panel: PanelPlayer, private val scope: CoroutineScope) {
  private val engine = controller.engine
  /** 从那块画面接过来的，飞行途中就是画面，不用封面顶着。 */
  val carried = panel.release(frame.key, frame.route)
  var landed by mutableStateOf(false)
  var leaving by mutableStateOf<Leaving?>(null)
    private set
  /** 垫在（或代替）真视频的一帧。 */
  var still by mutableStateOf(if (carried) panel.still else null)
    private set
  /** 真视频已经撤下，只剩 [still]。 */
  var frozen by mutableStateOf(false)
    private set

  init {
    if (carried) controller.adoptSpeed(engine.player.playbackParameters.speed)
  }

  // 同一引擎换视频时快照会立即清空，底页保留自己的画面，不能跟随新视频回到封面。
  var underPlayer by mutableStateOf<Bitmap?>(null)
    private set

  private var holding: kotlinx.coroutines.Job? = null

  fun holdUnderPlayer() {
    val state = engine.snapshot.value
    if (state.key != frame.key || !state.firstFrameRendered) return
    underPlayer = engine.canvas.recentPicture() ?: still
    holding?.cancel()
    holding = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
      engine.canvas.outgoingPicture(PanelPlayer.STILL_WIDTH)?.let { underPlayer = it }
    }
  }

  fun resumePicture() {
    holding?.cancel()
    underPlayer = null
  }

  private var from = 1f
  var returnPicture by mutableStateOf<Bitmap?>(null)
    private set

  /** 参考 MusicOne FlyingPlaylistArtwork.kt 45–94 行。直出层留在原处，当前帧跟着外框走。 */
  suspend fun takePicture(direct: Boolean) {
    if (returnPicture != null || !engine.isActive(frame.key) || !engine.snapshot.value.firstFrameRendered) return
    if (direct && !carried) engine.pause(frame.key)
    val picture = kotlinx.coroutines.withTimeoutOrNull(96L) { engine.canvas.capture(1280) } ?: return
    if (engine.isActive(frame.key)) returnPicture = picture
  }

  fun cancelPicture() {
    if (leaving == null) returnPicture = null
  }

  /** 从开始往回缩那一刻算起走了几分；下拉到一半松手时，封面从头化进来，不会一下子盖上去。 */
  fun homeward(progress: Float): Float = (1f - progress / from.coerceAtLeast(.001f)).coerceIn(0f, 1f)

  /** 开始往回缩。 */
  fun leave(video: PanelVideo?) {
    if (leaving != null) return
    from = frame.motion.value
    val state = engine.snapshot.value.takeIf { it.key == frame.key }
    val hosted = frame.returnKey != null
    val picture = state?.firstFrameRendered == true
    val target = leavingFor(carried && hosted && video != null && frame.origin != null, landed, state?.status, picture, controller.highRange)
    if (target == Leaving.PANEL) {
      panel.adopt(frame.key, video!!)
      // 缩到位以后先让那块画面画出来，再撤上面的。
      frame.beforeGone = {
        still = returnPicture ?: kotlinx.coroutines.withTimeoutOrNull(200L) { engine.canvas.capture(PanelPlayer.STILL_WIDTH) } ?: engine.canvas.recentPicture()
        frozen = still != null
        panel.land(still)
        repeat(3) { withFrameNanos { } }
      }
    } else {
      engine.pause(frame.key)
      // 视频层原地暂停，手势和直接返回都按归位进度显出封面。
      if (hosted && video != null) panel.host?.let { panel.rest(it, video) }
    }
    leaving = target
  }

  /** 页面离开以后，那块画面接手了就不停。 */
  fun finish(): Boolean {
    if (leaving == Leaving.PANEL) panel.land(still)
    return leaving == Leaving.PANEL
  }
}
