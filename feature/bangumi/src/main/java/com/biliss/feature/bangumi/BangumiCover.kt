package com.biliss.feature.bangumi

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.design.CoverImage
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PageEdge
import com.biliss.core.design.Panes
import com.biliss.core.design.PanesState
import com.biliss.core.design.PosterHeight
import com.biliss.core.design.PosterWidth
import com.biliss.core.design.cardPress
import com.biliss.core.design.coverScrim
import com.biliss.core.design.rememberCoverTextTone
import com.biliss.core.design.sheetInk
import com.biliss.core.design.rememberCardColors
import com.biliss.core.design.sheet
import com.biliss.core.design.sheetEnd
import com.biliss.core.motion.appears
import com.biliss.core.motion.motionSmooth
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.rememberBreath
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.bangumiPanel
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import kotlinx.coroutines.delay

/** 本期推荐：整屏一部，左右换片，底下一个往上的箭头。竖屏用海报，横屏用横版大图，都铺到状态栏和底栏后面。 */
@Composable
internal fun BangumiCover(items: List<CoverItem>, pager: PanesState, state: BangumiHomeState, active: Boolean, lifted: () -> Float, bottom: PaddingValues,
  onRetry: () -> Unit, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
  val stack = requireStack()
  val tall = maxHeight > maxWidth
  val foot = bottom.calculateBottomPadding()
  if (items.isEmpty()) {
    if (state.error != null) MessagePane(state.error, Modifier.fillMaxSize(), onRetry) else LoadingPane(Modifier.fillMaxSize())
  } else {
    val at = pager.settled.coerceIn(items.indices)
    val held by pager.touches.collectIsDraggedAsState()
    val quiet = active && stack.frames.isEmpty()
    LaunchedEffect(quiet, at, held, items.size) {
      if (!quiet || held || items.size < 2) return@LaunchedEffect
      delay(TurnMillis)
      pager.slideTo((at + 1) % items.size)
    }
    Panes(pager, Modifier.fillMaxSize(), key = { items.getOrNull(it)?.id ?: it }) { index -> items.getOrNull(index)?.let { CoverSlide(it, tall, foot + TextFloor) } }
    if (items.size > 1) Row(Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = stack.transition.around() }.padding(start = PageEdge, bottom = foot + TextFloor - 22.dp), Arrangement.spacedBy(6.dp)) {
      repeat(items.size) { index ->
        val on by animateFloatAsState(if (index == pager.target) 1f else 0f, motionTween(), label = "dot")
        Box(Modifier.width(6.dp + 14.dp * on).height(6.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .24f + .6f * on), CircleShape))
      }
    }
  }
  // 状态栏后面垫一点页面底色，时间和图标在哪张图上都看得清。
  val haze = MaterialTheme.colorScheme.background
  Box(Modifier.fillMaxWidth().height(72.dp).graphicsLayer { alpha = stack.transition.around() }.drawBehind { drawRect(Brush.verticalGradient(listOf(haze.copy(alpha = .5f), haze.copy(alpha = 0f)))) })
  if (stack.frames.isEmpty()) UpHint(lifted, Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = stack.transition.around() }.padding(bottom = foot + HintFloor))
}

/** 一整屏：画面占满（竖屏的海报占上面大半，往下化进封面自己的颜色），片名和简介压在下面。 */
@Composable
private fun CoverSlide(item: CoverItem, tall: Boolean, foot: androidx.compose.ui.unit.Dp) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val key = rememberSourceKey("bangumi-featured", item.id)
  val anchors = cardAnchors(key, 0.dp)
  DisposableEffect(stack, key) { stack.transition.filling += key; onDispose { stack.transition.filling -= key } }
  val poster = tall && item.poster.isNotBlank()
  val picture = if (poster) item.poster else item.banner
  val size = LocalContext.current.let { remember(it, poster) { featuredSize(it, poster) } }
  val route = (item.route as? Route.Bangumi)?.copy(coverUrl = picture) ?: item.route
  val colors = rememberCardColors(picture)
  val sheet = colors.sheet()
  val tone = rememberCoverTextTone(colors)
  val footColor = if (poster) sheet.value else tone.background(sheet.value)
  val sheetEnd = colors.sheetEnd()
  Box(Modifier.fillMaxSize().then(tone.bounds).cardPress({ stack.open(route, key) }, (route as? Route.Bangumi)?.let { { overlay.bangumiPanel(it, item.note, stack) } })
    .drawBehind { drawRect(Brush.horizontalGradient(listOf(sheet.value, sheetEnd.value))) }) {
    Box(Modifier.fillMaxWidth().fillMaxHeight(if (poster) PosterShare else 1f).then(anchors.cover).clipToBounds()) {
      // 底下先垫列表里用的小图，按屏幕大小取的那张到了再淡进来；点开时飞的就是眼前这张。
      if (poster) CoverImage(picture, Modifier.fillMaxSize(), PosterWidth, PosterHeight, crop = false, onImage = colors::feed) else CoverImage(picture, Modifier.fillMaxSize(), onImage = colors::feed)
      CoverImage(picture, Modifier.fillMaxSize(), size.width, size.height, crop = false, background = false, onImage = if (poster) null else tone::feed)
    }
    Box(Modifier.matchParentSize().then(anchors.words)) {
      Box(Modifier.fillMaxSize().drawWithCache {
        val end = if (poster) PosterShare else 1f
        val sink = Brush.verticalGradient(*Array(9) { step -> (end - Fade + Fade * step / 8f) to sheet.value.copy(alpha = motionSmooth(step / 8f)) })
        val foot = coverScrim(footColor, .4f)
        val side = Brush.horizontalGradient(*Array(7) { step -> step / 6f * .6f to footColor.copy(alpha = .72f * (1f - motionSmooth(step / 6f))) })
        onDrawBehind { if (poster) drawRect(sink) else { drawRect(foot); if (!tall) drawRect(side) } }
      })
      val strong = sheetInk(footColor)
      val soft = strong.copy(alpha = .84f)
      val heading = if (tall) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall
      Column(Modifier.align(Alignment.BottomStart).then(tone.words).fillMaxWidth(if (tall) 1f else .5f).padding(start = PageEdge, end = PageEdge, bottom = foot), Arrangement.spacedBy(10.dp)) {
        Text("本期推荐", color = soft, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(item.title, color = strong, style = heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          if (item.highlight.isNotBlank()) Text(item.highlight, color = strong, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1)
          Text(item.note, color = soft, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(item.summary, color = soft, style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/** 往上推的提示，慢慢呼吸；封面走了它也跟着走。 */
@Composable
private fun UpHint(lifted: () -> Float, modifier: Modifier) {
  val beat by rememberBreath(BreathMillis)
  val ink = MaterialTheme.colorScheme.onSurface
  Box(modifier.appears(600).graphicsLayer {
    val rest = (1f - lifted() * 3f).coerceIn(0f, 1f)
    alpha = (.38f + .54f * beat) * rest
    translationY = (6f - 10f * beat) * density * rest
  }.size(42.dp, 38.dp)) {
    Icon(Icons.Rounded.KeyboardArrowUp, "向上滑，看全部频道", Modifier.align(Alignment.TopCenter).size(30.dp), tint = ink.copy(alpha = .55f))
    Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.align(Alignment.BottomCenter).size(30.dp), tint = ink)
  }
}

private val HintFloor = 96.dp
private val TextFloor = 166.dp
internal const val PosterShare = .8f
private const val Fade = .42f
private const val TurnMillis = 8_000L
private const val BreathMillis = 1_050
