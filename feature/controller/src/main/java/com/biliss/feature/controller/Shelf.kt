package com.biliss.feature.controller

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.biliss.core.design.CoverImage
import com.biliss.core.design.PadKey
import com.biliss.core.design.rememberCardColors
import com.biliss.core.motion.motionTween
import kotlin.math.abs
import kotlinx.coroutines.flow.filter

/** 一排里的一格；[act] 是按确认要做的事。 */
@Immutable
data class PadItem(
  val id: String,
  val title: String,
  val note: String = "",
  val cover: String = "",
  /** 封面角上的小字：时长、第几话。 */
  val corner: String = "",
  val progress: Float? = null,
  val icon: ImageVector? = null,
  /** 当前就是它：正在放的那集、正在用的画质。 */
  val chosen: Boolean = false,
  val act: () -> Unit,
)

/** 一排的样子；宽高是没选中时的，整屏按 960×540 排再放大。 */
enum class ShelfKind(val width: Float, val height: Float, val words: Float, val gap: Float) {
  /** 横版大封面，字在下面。 */
  COVER(204f, 115f, 40f, 20f),
  POSTER(118f, 157f, 40f, 18f),
  /** 圆头像。 */
  FACE(84f, 84f, 26f, 26f),
  /** 只有字的胶囊。 */
  PILL(112f, 38f, 0f, 12f),
  /** 字多一点的胶囊：搜索词、清晰度。 */
  WORDS(176f, 38f, 0f, 12f);

  val step: Float
    get() = width + gap
}

@Immutable
data class PadShelf(val id: String, val title: String, val items: List<PadItem>, val kind: ShelfKind = ShelfKind.COVER, val more: (() -> Unit)? = null,
  /** 还没有内容时在原位说一句。 */
  val hint: String = "",
  /** 第一次露面时去取内容。 */
  val appear: (() -> Unit)? = null)

/** 一排占的高度：标题、内容和下面的空。 */
internal fun PadShelf.space(): Float = (if (title.isBlank()) 0f else TITLE) + kind.height + kind.words + if (kind.words > 0f) 18f else 16f

private const val TITLE = 34f

/** 选中的尽量停在中间，两头顶到边就不再滑。 */
internal fun shelfScroll(index: Int, count: Int, step: Float, gap: Float, room: Float): Float {
  val total = count * step - gap
  return (index * step + (step - gap) / 2 - room / 2).coerceIn(0f, (total - room).coerceAtLeast(0f))
}

/** 选中的那一排停在中间，第一排之前、最后一排之后不多留空。 */
internal fun stackScroll(tops: List<Float>, heights: List<Float>, row: Int, room: Float): Float {
  if (tops.isEmpty()) return 0f
  val at = row.coerceIn(tops.indices)
  val total = tops.last() + heights.last()
  return (tops[at] + heights[at] / 2 - room / 2).coerceIn(0f, (total - room).coerceAtLeast(0f))
}

/** 光标在第几排第几格；换页面、排里多了东西都记得住。 */
@Stable
class ShelfCursor {
  internal var row by mutableStateOf("")
  internal val columns = mutableStateMapOf<String, Int>()
  internal val rects = HashMap<String, LayoutCoordinates>()
  internal var shelves by mutableStateOf(emptyList<PadShelf>())

  internal val index: Int
    get() = shelves.indexOfFirst { it.id == row }.coerceAtLeast(0)
  internal val shelf: PadShelf?
    get() = shelves.getOrNull(index)
  val item: PadItem?
    get() = shelf?.let { it.items.getOrNull(column(it)) }

  internal fun column(shelf: PadShelf): Int = (columns[shelf.id] ?: 0).coerceIn(0, (shelf.items.size - 1).coerceAtLeast(0))

  fun select(row: String, column: Int = 0) {
    this.row = row
    columns[row] = column
  }

  /** 移到头了返回 false，由外面决定去哪。 */
  fun move(key: PadKey): Boolean {
    val now = shelf ?: return false
    val at = column(now)
    when (key) {
      PadKey.LEFT -> if (at > 0) columns[now.id] = at - 1 else return false
      PadKey.RIGHT -> if (at < now.items.lastIndex) columns[now.id] = at + 1 else return false
      PadKey.UP, PadKey.DOWN -> row = shelves.getOrNull(index + if (key == PadKey.UP) -1 else 1)?.id ?: return false
      else -> return false
    }
    // 快到头了先去取后面的。
    shelf?.let { if (it.items.size - column(it) < 6) it.more?.invoke() }
    if (index >= shelves.size - 2) shelves.lastOrNull()?.more?.invoke()
    return true
  }

  /** 选中的那一格现在在屏幕上的位置，画面从这里放大。 */
  fun rect(): Rect? = rects[spot(shelf?.id ?: return null, item?.id ?: return null)]?.takeIf { it.isAttached }?.boundsInRoot()?.takeIf { it.width > 1f }

  internal fun spot(shelf: String, item: String) = "$shelf/$item"
}

/** 上下叠着的几排。只摆看得见的几排几格，滑多远都不变慢。 */
@Composable
fun Shelves(shelves: List<PadShelf>, cursor: ShelfCursor, focused: Boolean, modifier: Modifier = Modifier, start: Float = 0f, top: Float = 0f, onColor: (Color?) -> Unit = {}) {
  SideEffect { cursor.shelves = shelves }
  BoxWithConstraints(modifier.fillMaxSize()) {
    // [top] 只是第一排的起点，滚起来能一直到屏幕顶边。
    val room = maxHeight.value - top
    val wide = maxWidth.value - start
    val heights = shelves.map { it.space() }
    val tops = remember(heights) { heights.runningFold(0f) { sum, it -> sum + it }.dropLast(1) }
    val row = shelves.indexOfFirst { it.id == cursor.row }.coerceAtLeast(0)
    val target = stackScroll(tops, heights, row, room)
    val scroll = remember { Animatable(target) }
    val before = remember { arrayOf<Any?>(null, 0f) }
    LaunchedEffect(target, shelves.getOrNull(row)?.id) {
      val id = shelves.getOrNull(row)?.id
      val top = tops.getOrElse(row) { 0f }
      // 上面多出几排时，眼前这排不动。
      if (before[0] == id && top != before[1]) scroll.snapTo((scroll.value + top - before[1] as Float).coerceAtLeast(0f))
      before[0] = id
      before[1] = top
      scroll.animateTo(target, motionTween())
    }
    val density = LocalDensity.current.density
    val seen by remember(tops, room) { derivedStateOf {
      val from = scroll.value - top - 60f
      tops.indices.filter { tops[it] + heights[it] > from && tops[it] < scroll.value + room + 60f }
    } }
    seen.forEach { index ->
      val shelf = shelves.getOrNull(index) ?: return@forEach
      key(shelf.id) {
        val on by animateFloatAsState(if (focused && index == row) 1f else 0f, motionTween(), label = "row")
        Column(Modifier.graphicsLayer { translationY = (top + tops[index] - scroll.value) * density }) {
          if (shelf.title.isNotBlank()) Text(shelf.title, Modifier.height(TITLE.dp).padding(start = start.dp).graphicsLayer { alpha = .62f + .38f * on },
            style = MaterialTheme.typography.titleMedium, maxLines = 1)
          if (shelf.appear != null) LaunchedEffect(shelf.id) { shelf.appear() }
          if (shelf.items.isEmpty()) Text(shelf.hint, Modifier.height((shelf.kind.height + shelf.kind.words).dp).padding(start = start.dp, top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
          else Shelf(shelf, cursor, { on }, wide, start, if (index == row) onColor else null)
        }
      }
    }
  }
}

/** 一排。光标和滑动各走各的弹簧，按住方向键时一直是连续的。 */
@Composable
fun Shelf(shelf: PadShelf, cursor: ShelfCursor, on: () -> Float, room: Float, start: Float = 0f, onColor: ((Color?) -> Unit)? = null) {
  val kind = shelf.kind
  val column = cursor.column(shelf)
  val density = LocalDensity.current.density
  val at = remember { Animatable(column.toFloat()) }
  val target = shelfScroll(column, shelf.items.size, kind.step, kind.gap, room)
  val scroll = remember { Animatable(target) }
  LaunchedEffect(column) { at.animateTo(column.toFloat(), motionTween()) }
  LaunchedEffect(target) { scroll.animateTo(target, motionTween()) }
  val seen by remember(shelf.items.size, room) { derivedStateOf {
    val first = ((scroll.value - start) / kind.step).toInt() - 1
    first.coerceAtLeast(0)..(((scroll.value + room) / kind.step).toInt() + 1).coerceAtMost(shelf.items.lastIndex)
  } }
  Box(Modifier.fillMaxWidth().height((kind.height + kind.words).dp)) {
    for (index in seen) {
      val item = shelf.items.getOrNull(index) ?: continue
      key(item.id) {
        // 重新排序时自己滑到新的位置。
        val slot = animateFloatAsState(index.toFloat(), motionTween(), label = "slot")
        val near = { (1f - abs(at.value - index)).coerceIn(0f, 1f) * on() }
        Box(Modifier.graphicsLayer {
          translationX = (start + slot.value * kind.step - scroll.value) * density
        }.zIndex(if (index == column) 1f else 0f)) {
          Tile(item, kind, near, Modifier.onGloballyPositioned { cursor.rects[cursor.spot(shelf.id, item.id)] = it }, onColor?.takeIf { index == column })
        }
        DisposableEffect(shelf.id) { onDispose { cursor.rects.remove(cursor.spot(shelf.id, item.id)) } }
      }
    }
  }
}

/** 选中的那一格放大，外面一圈细线；其余的安静待着。 */
@Composable
private fun Tile(item: PadItem, kind: ShelfKind, near: () -> Float, place: Modifier, onColor: ((Color?) -> Unit)?) {
  val colors = MaterialTheme.colorScheme
  val pill = kind.words == 0f
  val corner = when (kind) { ShelfKind.FACE -> kind.width / 2; ShelfKind.COVER, ShelfKind.POSTER -> 14f; else -> kind.height / 2 }
  val shape = remember(corner) { RoundedCornerShape(corner.dp) }
  Column(Modifier.width(kind.width.dp)) {
    if (pill) Pill(item, kind, near, shape) else {
      val palette = rememberCardColors(item.cover)
      LaunchedEffect(palette.main, onColor != null) { onColor?.invoke(palette.main) }
      Box(Modifier.size(kind.width.dp, kind.height.dp).graphicsLayer { val s = 1f + GROW * near(); scaleX = s; scaleY = s }.then(place)
        .drawWithContent {
          drawContent()
          val n = near()
          if (n > 0f) {
            val line = 2.5.dp.toPx()
            val out = line * 1.5f
            val r = corner.dp.toPx() + out
            drawRoundRect(colors.onSurface.copy(alpha = n), Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(r, r), Stroke(line))
          }
        }.clip(shape).background(colors.surfaceContainer), contentAlignment = Alignment.Center) {
        if (item.cover.isNotBlank()) CoverImage(item.cover, Modifier.fillMaxSize(), width = if (kind == ShelfKind.POSTER) 360 else if (kind == ShelfKind.FACE) 200 else 672,
          height = if (kind == ShelfKind.POSTER) 480 else if (kind == ShelfKind.FACE) 200 else 378, onImage = palette::feed)
        else item.icon?.let { Icon(it, null, Modifier.size(30.dp), tint = colors.onSurface) }
        if (item.corner.isNotBlank()) Text(item.corner, Modifier.align(Alignment.BottomEnd).padding(7.dp).background(Color.Black.copy(alpha = .58f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
          color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        if (item.chosen) Text(if (kind == ShelfKind.FACE) "在用" else "正在放", Modifier.align(if (kind == ShelfKind.FACE) Alignment.BottomCenter else Alignment.TopStart).padding(7.dp).background(colors.primary, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
          color = colors.onPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        item.progress?.let { value ->
          Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .35f)).drawBehind { drawRect(colors.primary, size = size.copy(width = size.width * value.coerceIn(0f, 1f))) })
        }
      }
      // 字跟着让开放大的那一圈，不跟着一起变大。
      Column(Modifier.height(kind.words.dp).graphicsLayer { translationY = near() * GROW * kind.height / 2 * density; alpha = .72f + .28f * near() }.padding(top = 6.dp),
        horizontalAlignment = if (kind == ShelfKind.FACE) Alignment.CenterHorizontally else Alignment.Start) {
        Text(item.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (kind == ShelfKind.FACE) TextAlign.Center else TextAlign.Start)
        if (item.note.isNotBlank() && kind != ShelfKind.FACE) Text(item.note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun Pill(item: PadItem, kind: ShelfKind, near: () -> Float, shape: Shape) {
  val colors = MaterialTheme.colorScheme
  Box(Modifier.size(kind.width.dp, kind.height.dp).graphicsLayer { val s = 1f + PILL_GROW * near(); scaleX = s; scaleY = s }.clip(shape)
    .drawBehind { drawRect(lerp(colors.onSurface.copy(alpha = .09f), colors.onSurface, near())) }) {
    // 两份字叠着，底色翻过来时字也跟着翻。
    PillWords(item, colors.onSurface, if (item.chosen) colors.primary else null) { 1f - near() }
    PillWords(item, colors.surface, null, near)
  }
}

@Composable
private fun PillWords(item: PadItem, ink: Color, mark: Color?, shown: () -> Float) {
  Row(Modifier.fillMaxSize().graphicsLayer { alpha = shown() }.padding(horizontal = 12.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    val icon = item.icon ?: if (item.chosen) Icons.Rounded.Check else null
    icon?.let { Icon(it, null, Modifier.size(17.dp), tint = mark ?: ink) }
    Text(item.title, Modifier.weight(1f, false), color = mark ?: ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (item.note.isNotBlank()) Text(item.note, color = ink.copy(alpha = .66f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
  }
}

/** 光标的快慢；连着按时下一格从当前位置和速度接着走。 */
private const val GROW = .1f
private const val PILL_GROW = .05f
