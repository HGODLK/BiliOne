package com.biliss.core.playerui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.settings.SubtitleHorizontalPosition
import com.biliss.core.settings.SubtitleStyle

/** 字幕按用户样式自绘，控件出现时上移让位。 */
@Composable
fun BoxScope.SubtitleLayer(controller: PlayerController, settled: Boolean) {
  val owned = controller.ownedSnapshot() ?: return
  if (owned.subtitles.selectedId == null || controller.ended) return
  var text by remember { mutableStateOf("") }
  DisposableEffect(controller) {
    val player = controller.engine.player
    fun read(group: CueGroup) {
      text = group.cues.mapNotNull { it.text?.toString() }.joinToString("\n")
    }
    read(player.currentCues)
    val listener = object : Player.Listener {
      override fun onCues(cueGroup: CueGroup) = read(cueGroup)
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }
  if (text.isBlank() || !settled) return
  // 两种排法各排一份，进出全屏的路上交叉渐变，停下时已经是最终的样子。
  StageSides(controller, Modifier.matchParentSize(), crossfade = true) { fullscreen ->
    val bottom = when {
      !controller.controlsVisible -> if (fullscreen) 34.dp else 14.dp
      fullscreen -> 118.dp
      controller.roomy(false) -> 96.dp
      else -> 52.dp
    }
    SubtitleText(text, LocalAppSettings.current.subtitleStyle, fullscreen || controller.roomy(false), Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
  }
}

@Composable
fun SubtitleText(text: String, style: SubtitleStyle, large: Boolean, modifier: Modifier = Modifier) {
  val alignment = when (style.horizontalPosition) {
    SubtitleHorizontalPosition.LEFT -> Alignment.CenterStart
    SubtitleHorizontalPosition.CENTER -> Alignment.Center
    SubtitleHorizontalPosition.RIGHT -> Alignment.CenterEnd
  }
  Box(modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = alignment) {
    Text(text,
      Modifier.widthIn(max = 720.dp).background(Color.Black.copy(alpha = style.backgroundOpacity), RoundedCornerShape(8.dp))
        .padding(horizontal = 12.dp, vertical = 4.dp),
      color = Color(style.textColor or 0xFF000000.toInt()).copy(alpha = style.textOpacity),
      fontSize = ((if (large) 21 else 15) * style.fontScale).sp, lineHeight = ((if (large) 28 else 20) * style.fontScale).sp,
      fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
  }
}
