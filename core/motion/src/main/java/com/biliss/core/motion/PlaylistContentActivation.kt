package com.biliss.core.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * 展开途中只有早就排好的骨架在动；完全停稳的下一帧才挂上列表，再整块淡入一次。返回时不再变。
 *
 * 参考 MusicOne PlaylistContentActivation.kt 16-59 行。改动：等待停稳写成 [awaitSettled]，数据的闸也用它。
 */
@Stable
class PlaylistContentActivation internal constructor(initiallyActivated: Boolean) {
    var mounted by mutableStateOf(initiallyActivated)
        private set
    private val entrance = Animatable(if (initiallyActivated) 1f else 0f)
    val progress: () -> Float = { entrance.value }

    internal suspend fun activateAfterShown(motion: PageMotion) {
        if (mounted) return
        motion.awaitSettled()
        mounted = true
        withFrameNanos { }
        entrance.animateTo(1f, motionTween(Pace.ENTRANCE))
    }
}

/** 从子页返回时本页已经完整展示过，直接恢复内容，不重播入场。 */
@Composable
fun rememberPlaylistContentActivation(motion: PageMotion): PlaylistContentActivation {
    val activation = remember(motion) { PlaylistContentActivation(motion.phase == MotionPhase.SHOWN) }
    LaunchedEffect(activation, motion) { activation.activateAfterShown(motion) }
    return activation
}

/** 停稳并且交接完，再过一帧。正在往回走的页面一直等下去，直到它被拆掉。 */
suspend fun PageMotion.awaitSettled() {
    while (true) {
        snapshotFlow { phase == MotionPhase.SHOWN && wantsOpen }.first { it }
        withFrameNanos { }
        if (phase == MotionPhase.SHOWN && wantsOpen) return
    }
}

/**
 * 页面数据的闸：网络照常提前请求，结果在展开和返回的途中扣着，停稳以后才交给界面，
 * 动画中间不会因为重新排版掉帧。不在页面里用时就是普通的收集。
 */
@Composable
fun <T> StateFlow<T>.collectSettled(): State<T> {
    val motion = LocalPageMotion.current
    val owner = LocalLifecycleOwner.current
    val held = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, motion, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            collect {
                motion?.awaitSettled()
                held.value = value
            }
        }
    }
    return held
}

/**
 * 数据首次到达时淡入一次；挂载时已有数据则直接为 1，返回时不重播。
 *
 * 参考 MusicOne EntityDataEntrance.kt 6-12 行，没有改动。
 */
@Composable
fun rememberEntityDataEntrance(ready: Boolean): () -> Float {
    val progress = remember { Animatable(if (ready) 1f else 0f) }
    LaunchedEffect(ready) { if (ready) progress.animateTo(1f, motionTween(Pace.ENTRANCE)) }
    return remember(progress) { { progress.value } }
}

/** 原地整块淡入，进度由外面给。 */
fun Modifier.pageReveal(entrance: () -> Float): Modifier = graphicsLayer { alpha = entrance().coerceIn(0f, 1f) }

/**
 * 页面里除主角以外的每一块：跟着页面那条进度显出，同时上浮归位；返回、下拉沿原路倒着走。
 * [kept] 用在底下那页同一个位置本来就有同一样东西的时候（播放页打开播放页的标签行）：一直在，只在下拉时跟着淡。
 *
 * 参考 MusicOne MotionElements.kt 66-76 行、MotionGeometry.kt 35 行。改动：加了 [kept]；[rise] 由页面给，设置那类是 28dp；下拉时留在原地，只淡不移。
 */
fun Modifier.playlistDetailReveal(kept: Boolean = false, rise: Dp = 24.dp): Modifier = composed {
    val motion = LocalPageMotion.current ?: return@composed this
    val pull = LocalPlaylistPull.current
    graphicsLayer {
        if (kept) {
            alpha = if (pull?.active == true) motion.value else 1f
            return@graphicsLayer
        }
        val reveal = contentReveal(motion.value)
        alpha = reveal
        translationY = if (MotionPreferences.reduceMotion || pull?.active == true) 0f else rise.toPx() * (1f - reveal)
    }
}

val LocalPlaylistPull = staticCompositionLocalOf<PlaylistPullState?> { null }

/** 转圈、出错、空白这些提示：出现时淡入，返回这一页时不重播。转圈给一点 [wait]，很快就到的数据不闪一下。 */
fun Modifier.appears(wait: Int = 0): Modifier = composed {
    var played by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(shown) {
        played = true
        if (shown.value < 1f) shown.animateTo(1f, motionTween(Pace.PART, wait))
    }
    graphicsLayer { alpha = shown.value }
}
