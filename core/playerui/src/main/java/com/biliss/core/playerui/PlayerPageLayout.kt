package com.biliss.core.playerui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.biliss.core.design.CardCorner
import com.biliss.core.navigation.pageBody
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** 视频页各区域的像素位置。播放器飞行直接用这里的结果，不用等目标布局测量。 */
data class PlayerPageLayout(
  val player: Rect,
  val details: Rect,
  /** 宽屏时的右侧栏；窄屏为 null，内容并入 [details]。 */
  val side: Rect?,
  /** 竖着的视频拉大以后，画面比 [player] 多出来的高度，正文跟着往下让。 */
  val grown: () -> Float = { 0f },
)

// 左栏列表的裁切边界退到播放器圆角的起点，首项用同样的内边距补回来。
internal fun PlayerPageLayout.listBounds(overlap: Float): Rect =
  details.copy(top = details.top - overlap.coerceIn(0f, player.height))

@Composable
fun PlayerPageLayout.WideDetails(top: Dp, bottom: Dp, content: @Composable (PaddingValues) -> Unit) {
  val area = listBounds(with(LocalDensity.current) { CardCorner.toPx() })
  val inset = with(LocalDensity.current) { (details.top - area.top).toDp() }
  Box(Modifier.place(area).pageBody()) {
    content(PaddingValues(top = top + inset, bottom = bottom))
  }
}

/** 放在画面下面的正文：画面拉大时上沿跟着往下，下沿不动。 */
fun Modifier.below(layout: PlayerPageLayout): Modifier = layout { measurable, constraints ->
  val extra = layout.grown().roundToInt()
  val area = layout.details
  val child = measurable.measure(Constraints.fixed(area.width.roundToInt(), (area.height.roundToInt() - extra).coerceAtLeast(0)))
  layout(constraints.maxWidth, constraints.maxHeight) { child.place(area.left.roundToInt(), area.top.roundToInt() + extra) }
}

/** [phone] 横过来只是为了全屏，底下的正文仍按单栏排，否则分栏一变，标签会跟着跳。 */
fun playerPageLayout(host: Size, density: Float, topInset: Float, bottomInset: Float, phone: Boolean = false, sideInset: Float = 0f): PlayerPageLayout {
  val wide = !phone && host.width / density >= 840f && host.width > host.height
  if (!wide) {
    val inset = sideInset.coerceIn(0f, host.width / 2f)
    val height = ((host.width - 2f * inset) * 9f / 16f).coerceAtMost(host.height * .5f)
    val player = Rect(inset, topInset, host.width - inset, topInset + height)
    return PlayerPageLayout(player, Rect(0f, player.bottom, host.width, host.height), null)
  }
  val gap = 16f * density
  val outer = maxOf(gap, sideInset)
  val top = maxOf(topInset, 12f * density)
  val sideWidth = (host.width * .31f).coerceIn(320f * density, 460f * density)
  // 播放器下面至少留出标题与操作栏的高度。
  val maxHeight = host.height - top - bottomInset - 150f * density
  val width = (host.width - sideWidth - gap - outer * 2).coerceAtMost(maxHeight * 16f / 9f)
  val player = Rect(outer, top, outer + width, top + width * 9f / 16f)
  return PlayerPageLayout(
    player = player,
    details = Rect(outer, player.bottom, player.right, host.height),
    side = Rect(player.right + gap, top, host.width - outer, host.height),
  )
}

/** 画布大小：按屏幕横竖两种摆法里更大的那种定，旋转时只改缩放，不重建解码输出的缓冲。 */
fun canvasSize(host: Size, aspect: Float): Size {
  val long = maxOf(host.width, host.height)
  val short = minOf(host.width, host.height)
  return fitSize(if (aspect >= 1f) Size(long, short) else Size(short, long), aspect)
}

/** 视频按比例放进容器后的大小。 */
fun fitSize(container: Size, aspect: Float): Size =
  if (container.width <= 0f || container.height <= 0f || aspect <= 0f) Size.Zero
  else if (container.width / container.height > aspect) Size(container.height * aspect, container.height)
  else Size(container.width, container.width / aspect)
