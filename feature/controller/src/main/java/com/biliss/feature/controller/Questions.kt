package com.biliss.feature.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.biliss.core.design.ControllerMode
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.PadKey
import com.biliss.core.design.PadKeys
import com.biliss.core.design.PadQuestion
import com.biliss.core.design.WatchControllers
import com.biliss.core.design.pressable
import com.biliss.core.motion.motionTween
import com.biliss.core.player.PlayerEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal class PadChoice(val label: String, val icon: ImageVector? = null, val act: () -> Unit)

/** 能用手柄选、手指也能点的几个选项，放在统一的玻璃面板里。 */
@Composable
internal fun ColumnScope.PadChoices(title: String, note: String, choices: List<PadChoice>, start: Int, onBack: () -> Unit) {
  var at by remember { mutableIntStateOf(start) }
  val colors = MaterialTheme.colorScheme
  PadKeys { press ->
    if (press.down) when (press.key) {
      PadKey.UP, PadKey.LEFT -> at = (at - 1).coerceAtLeast(0)
      PadKey.DOWN, PadKey.RIGHT -> at = (at + 1).coerceAtMost(choices.lastIndex)
      PadKey.OK -> if (press.first) choices[at].act()
      PadKey.BACK -> if (press.first) onBack()
      PadKey.MENU -> Unit
    }
    true
  }
  // 控制器模式里离得远，跟着整套界面一起放大。
  val screen = LocalWindowInfo.current.containerDpSize
  CompositionLocalProvider(LocalDensity provides if (ControllerMode.active) padDensity(screen.width.value, screen.height.value) else LocalDensity.current) {
    Column(Modifier.widthIn(min = 320.dp).padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleLarge)
      if (note.isNotBlank()) Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      Spacer(Modifier.height(4.dp))
      choices.forEachIndexed { index, choice ->
        val on = animateFloatAsState(if (index == at) 1f else 0f, motionTween(), label = "choice")
        Row(Modifier.fillMaxWidth().height(50.dp).pressable { choice.act() }.clip(CircleShape).drawBehind { drawRect(lerp(colors.onSurface.copy(alpha = .08f), colors.onSurface, on.value)) }.padding(horizontal = 20.dp),
          Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
          val ink = lerp(colors.onSurface, colors.surface, on.value)
          choice.icon?.let { Icon(it, null, Modifier.size(20.dp), tint = ink) }
          Text(choice.label, color = ink, style = MaterialTheme.typography.titleSmall)
        }
      }
    }
  }
}

/**
 * 触屏和控制器之间的几个询问。问的时候先停下正在放的，不换就接着放。
 * [onEnter] 在切换之前调用，用来记下刚才看的是什么。
 */
@Composable
fun ControllerQuestions(onEnter: () -> Unit) {
  val overlay = LocalOverlay.current
  val engine = PlayerEngine.get(LocalContext.current)
  val question = ControllerMode.question
  WatchControllers()
  LaunchedEffect(question) {
    if (question == null) return@LaunchedEffect
    val key = engine.snapshot.value.key?.takeIf { engine.player.playWhenReady }
    key?.let(engine::pause)
    val stay = { overlay.dismiss() }
    val enter = { overlay.dismiss(); onEnter(); ControllerMode.enter() }
    val leave = { overlay.dismiss(); ControllerMode.leave() }
    overlay.panel() {
      when (question) {
        PadQuestion.ENTER -> PadChoices("要用手柄来操作吗？", "控制器模式是另一套界面，适合离远了看。", listOf(PadChoice("转为控制器模式", Icons.Rounded.SportsEsports, enter), PadChoice("继续触屏", Icons.Rounded.TouchApp, stay)), 0, stay)
        PadQuestion.LEAVE -> PadChoices("返回触屏模式？", "", listOf(PadChoice("返回触屏模式", Icons.Rounded.TouchApp, leave), PadChoice("留在这里", Icons.Rounded.SportsEsports, stay)), 0, stay)
        PadQuestion.UNPLUGGED -> PadChoices("手柄断开了", "重新接上会自动接着用。", listOf(PadChoice("返回触屏模式", Icons.Rounded.TouchApp, leave), PadChoice("等手柄接上", Icons.Rounded.SportsEsports, stay)), 0, stay)
      }
    }
    try {
      snapshotFlow { overlay.open }.first { !it }
      // 换了模式的话这里已经不是同一个问题。
      if (ControllerMode.question == question) ControllerMode.dismiss()
      if (question == PadQuestion.ENTER && !ControllerMode.active || question != PadQuestion.ENTER && ControllerMode.active) key?.let(engine::play)
    } catch (e: CancellationException) {
      // 手柄自己接上了，问题也就不用再问。
      if (ControllerMode.question == null) {
        overlay.dismiss()
        if (question == PadQuestion.UNPLUGGED && ControllerMode.active) key?.let(engine::play)
      }
      throw e
    }
  }
}
