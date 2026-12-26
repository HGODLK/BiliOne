package com.biliss.core.playerui

import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.CoverImage
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.Gap
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.SharpCover
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberCardColors
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.player.PreviewPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** 主推位里的一项。[previewKey] 为 null 的只显示海报。 */
class ShowcaseItem(
  val id: String,
  val title: String,
  val note: String,
  val picture: String,
  val route: Route,
  val face: String? = null,
  val previewKey: String? = null,
  val play: PreviewPlayer.() -> Unit = {},
)

/** 直播首页的主推位：大图静音预览，旁边（窄屏在下方）是可切换的其余几项，隔一会儿自动换下一个。 */
@Composable
fun Showcase(items: List<ShowcaseItem>, section: String, wide: Boolean, active: Boolean, modifier: Modifier = Modifier, onSelect: (ShowcaseItem) -> Unit = {}) {
  var selected by rememberSaveable(items.first().id) { mutableIntStateOf(0) }
  val index = selected.coerceIn(items.indices)
  val stack = requireStack()
  LaunchedEffect(items[index].id) { onSelect(items[index]) }
  // 有页面盖在上面时停住，返回时卡片还在原处。
  LaunchedEffect(active, index, stack.frames.isEmpty()) {
    if (!active || stack.frames.isNotEmpty() || items.size < 2) return@LaunchedEffect
    delay(SWITCH_MS)
    selected = (index + 1) % items.size
  }
  if (wide) Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(Gap.XL)) {
    PreviewCard(items[index], section, active, Modifier.weight(1.7f))
    AnimatedContent(index / ROWS, Modifier.weight(1f).fillMaxHeight(), transitionSpec = {
      // 换一组左右交叉着走，不原地叠两层字。
      val side = if (targetState > initialState) 1 else -1
      (fadeIn(motionTween(Pace.SWITCH)) + slideInHorizontally(motionTween(Pace.SWITCH)) { side * it / 8 }) togetherWith (fadeOut(motionTween(Pace.SWITCH)) + slideOutHorizontally(motionTween(Pace.SWITCH)) { -side * it / 8 })
    }, label = "rows") { page ->
      Column(Modifier.fillMaxHeight()) {
        repeat(ROWS) { at ->
          val item = items.getOrNull(page * ROWS + at)
          if (item == null) Spacer(Modifier.weight(1f)) else ShowcaseRow(item, page * ROWS + at == index, Modifier.weight(1f)) { selected = page * ROWS + at }
        }
      }
    }
  } else Column(modifier, Arrangement.spacedBy(12.dp)) {
    PreviewCard(items[index], section, active, Modifier.fillMaxWidth())
    val list = rememberLazyListState()
    LaunchedEffect(index) { list.animateScrollToItem((index - 1).coerceAtLeast(0)) }
    ShelfRow(state = list, gap = 8.dp) {
      itemsIndexed(items, key = { _, item -> item.id }) { at, item ->
        val dim by animateFloatAsState(if (at == index) 1f else .5f, motionTween(), label = "thumb")
        Box(Modifier.size(92.dp, 52.dp).pressable { selected = at }.graphicsLayer { alpha = dim }.clip(RoundedCornerShape(12.dp))) {
          CoverImage(item.picture, Modifier.matchParentSize())
        }
      }
    }
  }
}

@Composable
private fun PreviewCard(item: ShowcaseItem, section: String, active: Boolean, modifier: Modifier) {
  val stack = requireStack()
  val key = rememberSourceKey(section, item.id)
  var muted by rememberSaveable { mutableStateOf(true) }
  val preview = rememberPreview(item, active, muted)
  val visible by preview.visible
  val anchors = cardAnchors(key, FeatureCorner, 0.dp)
  val colors = rememberCardColors(item.picture)
  val top = RoundedCornerShape(topStart = FeatureCorner, topEnd = FeatureCorner)
  Column(modifier.cardPress({ stack.open(item.route, key) }).cardSurface(colors, RoundedCornerShape(FeatureCorner))) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
      Box(Modifier.matchParentSize().then(anchors.cover).clip(top)) {
        PreviewTexture(preview.player)
        // 正放着的画面直接被新封面盖过去；停在封面上时新封面叠着旧的显出来。任何时候都只有两层。
        AnimatedContent(item, Modifier.matchParentSize().graphicsLayer { alpha = 1f - visible },
          transitionSpec = { (if (visible > .02f) EnterTransition.None else fadeIn(motionTween())) togetherWith (if (visible > .02f) ExitTransition.None else ExitTransition.KeepUntilTransitionsFinished) },
          contentKey = { it.id }, label = "cover") { SharpCover(it.picture, if (it === item) colors::feed else null) }
      }
      if (visible > 0f) MuteButton(muted, { visible }, Modifier.align(Alignment.TopEnd).then(anchors.words).padding(14.dp)) { muted = !muted }
    }
    // 旧的字先走完，新的再来，不会两行字叠在一起。
    AnimatedContent(item, anchors.words.fillMaxWidth(), transitionSpec = { fadeIn(motionTween(Pace.TOUCH, Pace.HUSH)) togetherWith fadeOut(motionTween(Pace.HUSH)) }, contentKey = { it.id }, label = "words") { now ->
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        now.face?.takeIf(String::isNotBlank)?.let { Avatar(it, AvatarSize.Row) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
          Text(now.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(now.note, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

internal class Preview(val player: PreviewPlayer, val visible: State<Float>)

/** 只有停在这一项、上面没有盖着别的页面时才放；出画了才盖住封面。 */
@Composable
internal fun rememberPreview(item: ShowcaseItem, active: Boolean, muted: Boolean): Preview {
  val stack = requireStack()
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val player = remember { PreviewPlayer(context, scope) }
  val shown by player.shown.collectAsStateWithLifecycle()
  val playing = active && stack.frames.isEmpty() && item.previewKey != null
  LaunchedEffect(muted) { player.setMuted(muted) }
  LifecycleStartEffect(item.previewKey, playing) {
    if (playing) item.play(player) else player.stop()
    onStopOrDispose { player.stop() }
  }
  val visible = animateFloatAsState(if (item.previewKey != null && shown == item.previewKey) 1f else 0f, motionTween(), label = "preview")
  return remember(player, visible) { Preview(player, visible) }
}

@Composable
internal fun MuteButton(muted: Boolean, visible: () -> Float, modifier: Modifier, onClick: () -> Unit) =
  Icon(if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (muted) "打开声音" else "静音",
    modifier.pressable(onClick = onClick).graphicsLayer { alpha = visible() }.background(Color.Black.copy(alpha = .4f), CircleShape).padding(9.dp).size(20.dp), tint = Color.White)

@Composable
internal fun PreviewTexture(preview: PreviewPlayer) {
  val holder = remember { arrayOfNulls<TextureView>(1) }
  AndroidView({ TextureView(it).also { view -> holder[0] = view; preview.attach(view) } }, Modifier.fillMaxSize())
  DisposableEffect(preview) { onDispose { holder[0]?.let(preview::detach) } }
}

@Composable
private fun ShowcaseRow(item: ShowcaseItem, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val on by animateFloatAsState(if (selected) 1f else 0f, motionTween(), label = "featured")
  Row(modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = onClick).background(colors.onSurface.copy(alpha = .06f * on), RoundedCornerShape(20.dp)).padding(8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(RowCoverCorner))) { CoverImage(item.picture, Modifier.matchParentSize()) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
      Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (item.note.isNotBlank()) Text(item.note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

private const val ROWS = 5
private const val SWITCH_MS = 18_000L
