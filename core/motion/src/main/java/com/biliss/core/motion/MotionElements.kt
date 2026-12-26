package com.biliss.core.motion

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * 登记共享元素的起点或终点，并在飞行期间隐藏真实控件。
 * [partial] 用于列表卡片：被裁掉一部分也按完整位置飞行。
 */
fun Modifier.motionAnchor(
    motion: PageMotion?,
    key: String,
    target: Boolean,
    corner: Float = 0f,
    hideDuringMotion: Boolean = true,
    partial: Boolean = false,
): Modifier = composed {
    if (motion == null) return@composed this
    val map = if (target) motion.targets else motion.sources
    val owned = remember(motion, key, target) { arrayOfNulls<MotionAnchor>(1) }
    DisposableEffect(motion, key, target) {
        // 旧布局卸载时不能删掉新布局登记的同名锚点。
        onDispose { if (map[key] === owned[0]) map.remove(key) }
    }
    onGloballyPositioned {
        val visible = it.boundsInRoot()
        val full = it.findRootCoordinates().localBoundingBoxOf(it, clipBounds = false)
        val clipped = visible.width < full.width - 1f || visible.height < full.height - 1f
        val usable = visible.width > 1f && visible.height > 1f && (partial || !clipped)
        if (usable) {
            val anchor = MotionAnchor(full, corner, visible = visible.takeIf { clipped })
            map[key] = anchor
            owned[0] = anchor
        } else map.remove(key)
    }.graphicsLayer {
        val flying = hideDuringMotion && motion.moving &&
            motion.sourceSnapshot[key] != null && motion.targetSnapshot[key] != null
        alpha = if (flying) 0f else 1f
    }
}
