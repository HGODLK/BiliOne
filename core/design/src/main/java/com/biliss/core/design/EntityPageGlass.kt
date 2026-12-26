package com.biliss.core.design

import androidx.compose.ui.graphics.nativeCanvas
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.PageMotion

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import kotlin.math.roundToInt

// 参考 MusicOne EntityPageGlass.kt 23–72 行、FlyingPlayerGlass.kt 339–342 行。用独立的上一页渲染节点作来源，省去专辑分支。
/** 复用播放页的降采样预模糊，整个转场背景共用一张毛玻璃图，文字和头像单独做交接。 */
@Composable
fun EntityPageGlass(motion: PageMotion, layer: GlassBackdrop?) {
    val glass = LocalAppSettings.current.glassEffects
    val blurred = rememberGraphicsLayer()
    val position = remember { GlassPosition() }
    val surface = MaterialTheme.colorScheme.surface
    val background = MaterialTheme.colorScheme.background
    val fallback = MaterialTheme.colorScheme.surfaceContainer
    Canvas(Modifier.fillMaxSize().glassPosition(position)) {
        if (!motion.moving) {
            drawRect(background)
            return@Canvas
        }
        if (glass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && layer != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawRect(fallback)
            // 与原菜单共享同一渲染节点；移动期间按实时矩阵重新取景，不能冻结首帧。
            sample(layer, position, blurred, GlassTone.PANEL.radius.toPx(), fallback,
                playerGlassSampleScale(size.width.roundToInt(), size.height.roundToInt()))
            // 起始态保持和歌曲菜单一样的 24dp 模糊和 72% 底色，收起末段无缝交给原菜单快照。
            drawRect(surface.copy(alpha = motionLerp(.72f, .16f, motion.value)))
        } else drawRect(fallback)
    }
}

internal fun playerGlassSampleScale(widthPx: Int, heightPx: Int): Float {
    val longEdge = maxOf(widthPx, heightPx).coerceAtLeast(1)
    return minOf(.4f, 1_440f / longEdge).coerceAtLeast(.25f)
}
