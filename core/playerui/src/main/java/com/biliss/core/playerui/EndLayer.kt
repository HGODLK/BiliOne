package com.biliss.core.playerui

import androidx.compose.ui.graphics.Brush
import com.biliss.core.design.CardPart
import com.biliss.core.design.Corner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.CoverImage
import com.biliss.core.design.pressable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import kotlinx.coroutines.delay

data class NextItem(val title: String, val coverUrl: String, val play: () -> Unit)

/** 播完后的画面：有下一集就倒计时连播，否则给出重播和推荐。 */
@Composable
fun BoxScope.EndLayer(
  controller: PlayerController,
  /** 停稳着才计时、才能点；返回途中只跟着画面一起缩小。 */
  active: Boolean,
  next: NextItem?,
  recommendations: List<FeedCard>,
  onReplay: () -> Unit,
  onOpen: (FeedCard, String) -> Unit,
) {
  AnimatedVisibility(controller.ended, Modifier.matchParentSize(), enter = fadeIn(motionTween()), exit = fadeOut(motionTween(Pace.TOUCH))) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .74f)).pressable(role = null, pressedScale = 1f) {}) {
      if (next != null) NextEpisode(controller, next, active, onReplay) else Finished(controller, recommendations, onReplay, onOpen)
      Box(Modifier.align(Alignment.BottomEnd).padding(6.dp)) { FullscreenButton(controller) }
    }
  }
}

@Composable
private fun BoxScope.NextEpisode(controller: PlayerController, next: NextItem, active: Boolean, onReplay: () -> Unit) {
  val total = controller.settings.autoNextCountdownSeconds.coerceIn(3, 10)
  // 小于 0 表示不自动连播：用户取消了，或设置里关闭了。
  var left by remember(next.title) { mutableIntStateOf(if (controller.settings.autoPlayNext) total else -1) }
  LaunchedEffect(next.title, left, active) {
    if (left < 0 || !active) return@LaunchedEffect
    if (left == 0) return@LaunchedEffect next.play()
    delay(1_000)
    left--
  }
  Row(Modifier.align(Alignment.Center).padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
    CoverImage(next.coverUrl, Modifier.width(if (controller.roomyHere()) 220.dp else 128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)))
    Column(Modifier.widthIn(max = 300.dp), Arrangement.spacedBy(10.dp)) {
      Text(if (left > 0) "$left 秒后播放下一集" else "接下来", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall)
      Text(next.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold)
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WhitePill("立即播放", onClick = next.play)
        GhostPill(if (left > 0) "取消" else "重播") { if (left > 0) left = -1 else onReplay() }
      }
    }
  }
}

@Composable
private fun BoxScope.Finished(controller: PlayerController, cards: List<FeedCard>, onReplay: () -> Unit, onOpen: (FeedCard, String) -> Unit) {
  Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
    Text("看完啦 (´▽`)", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    WhitePill("重新播放", onClick = onReplay)
    if (controller.roomyHere() && cards.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      cards.take(3).forEach { card ->
        val key = rememberSourceKey("end", card.aid.toString())
        val anchors = cardAnchors(key, Corner.Card)
        Box(Modifier.width(196.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(Corner.Card))
          .pressable(pressedScale = 1f) { onOpen(card, key) }.then(anchors.part(CardPart.CARD, corner = Corner.Card))) {
          CoverImage(card.coverUrl, Modifier.matchParentSize().then(anchors.cover))
          Box(Modifier.matchParentSize().then(anchors.words).background(
            Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = .8f))))
          Text(card.title, Modifier.align(Alignment.BottomStart).padding(10.dp)
            .then(anchors.part(CardPart.TITLE, MaterialTheme.typography.bodySmall.fontSize)),
            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}

@Composable
private fun GhostPill(text: String, onClick: () -> Unit) =
  Text(text, Modifier.pressable(onClick = onClick).background(Color.White.copy(alpha = .2f), CircleShape)
    .padding(horizontal = 20.dp, vertical = 9.dp), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
