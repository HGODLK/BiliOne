package com.biliss.core.navigation

// 参考 MusicOne ExpandingPageSurface.kt 19–87 行。仅替换包名、圆角常量及减弱动效设置。
import com.biliss.core.motion.MotionPreferences
import com.biliss.core.design.PanelCorner

import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.*

/** 从来源区域展开成全屏的过渡容器：内容始终按全屏排版，动画期间只做圆角裁剪和位移。 */
@Composable
internal fun ExpandingPageSurface(origin: Rect, progress: () -> Float, snapshot: ImageBitmap? = null,
    translateContent: Boolean = true,
    surfaceReveal: (Float) -> Float = { 1f },
    contentReveal: (Float) -> Float = { ((it - .18f) / .82f).coerceIn(0f, 1f) },
    sourceCorner: Dp = PanelCorner,
    sourceDrift: Dp = 20.dp,
    sourceContent: (@Composable () -> Unit)? = null,
    backgroundContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val shape = remember(origin, sourceCorner) { ExpandingPageShape(origin, { bounds }, progress, sourceCorner) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInRoot() }
        .graphicsLayer {
            val p = progress()
            this.shape = shape
            clip = true
            alpha = if (origin.isEmpty) p else surfaceReveal(p)
        }
        .then(if (backgroundContent == null) Modifier.background(MaterialTheme.colorScheme.background) else Modifier)
        .clickable(remember { MutableInteractionSource() }, null) {}) {
        backgroundContent?.invoke()
        Box(Modifier.fillMaxSize().graphicsLayer {
            val p = progress()
            alpha = contentReveal(p)
            translationY = if (!translateContent || MotionPreferences.reduceMotion) 0f else 28.dp.toPx() * (1f - p)
        }) { content() }
        if (sourceContent != null && !origin.isEmpty) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            Box(Modifier.size(with(density) { origin.width.toDp() }, with(density) { origin.height.toDp() })
                .graphicsLayer {
                    val p = progress()
                    translationX = origin.left - bounds.left
                    translationY = origin.top - bounds.top - sourceDrift.toPx() * p
                    alpha = (1f - p / .45f).coerceIn(0f, 1f)
                }, contentAlignment = androidx.compose.ui.Alignment.Center) { sourceContent() }
        }
        if (snapshot != null) Canvas(Modifier.fillMaxSize()) {
            val p = progress()
            val alpha = (1f - p / .45f).coerceIn(0f, 1f)
            val source = origin.translate(-bounds.left, -bounds.top)
            if (alpha <= 0f || snapshot.width <= 0 || snapshot.height <= 0 || source.width <= 0f || source.height <= 0f) return@Canvas
            val driftPx = sourceDrift.toPx() * p
            // 使用浮点平移与缩放绘制来源快照，与上方浮点 sourceContent 保持亚像素对齐。
            withTransform({
                translate(source.left, source.top - driftPx)
                scale(source.width / snapshot.width.toFloat(), source.height / snapshot.height.toFloat(), Offset.Zero)
            }) {
                drawImage(snapshot, alpha = alpha)
            }
        }
    }
}

private class ExpandingPageShape(
    val origin: Rect,
    val bounds: () -> Rect,
    val progress: () -> Float,
    val sourceCorner: Dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = progress()
        val host = bounds()
        val rect = if (origin.isEmpty || MotionPreferences.reduceMotion) Rect(Offset.Zero, size)
            else lerp(origin.translate(-host.left, -host.top), Rect(Offset.Zero, size), p)
        return Outline.Rounded(RoundRect(rect, CornerRadius(with(density) { sourceCorner.toPx() } * (1f - p))))
    }
}
