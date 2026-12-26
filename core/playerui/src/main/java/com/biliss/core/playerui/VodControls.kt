package com.biliss.core.playerui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.biliss.core.design.IconSize
import com.biliss.core.design.MenuOption
import com.biliss.core.design.anchored
import com.biliss.core.design.formatDuration
import com.biliss.core.design.pressable

/** 点播控件：宽舞台两行，进度条独占上面一行；窄舞台一行，其余收进“播放设置”。 */
@Composable
fun BoxScope.VodControls(
  controller: PlayerController,
  menus: PlayerMenus,
  title: String,
  onNext: (() -> Unit)? = null,
  /** 右上角“更多”里的几项。 */
  extras: List<MenuOption> = emptyList(),
) {
  val clock = controller.clock
  val fullscreen = controller.expandedHere()
  val roomy = controller.roomyHere()
  val compact = !fullscreen && (!roomy || androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT)
  val ink = MaterialTheme.colorScheme.onSurface
  // 竖屏共用全屏的播放键与进度条锚点。顶部菜单保留画质、弹幕和发送入口。
  if (compact) Box(Modifier.align(Alignment.Center)) { PlayPause(controller, glass = true) }
  val menuHost = com.biliss.core.design.LocalOverlay.current
  val actions = if (!compact) extras else extras + listOf(
    MenuOption(if (controller.danmakuOn) "关闭弹幕" else "打开弹幕") {
      controller.danmakuOn = !controller.danmakuOn
      controller.touch()
    },
    MenuOption("播放设置", icon = Icons.Rounded.Settings) { menus.more(menuHost.here() ?: androidx.compose.ui.geometry.Rect.Zero) },
  )
  ControlFrame(controller, title, actions) {
    val seekBar: @Composable RowScope.() -> Unit = {
      TimeText(clock.shownMs, Modifier.morph("time"))
      SeekBar(controller, Modifier.weight(1f).morph("seek", stretch = true), menus.chapters)
      TimeText(clock.durationMs, Modifier.morph("total"))
    }
    if (!compact) {
      val line = remember { ComposerRow() }
      Row(Modifier.padding(horizontal = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically, seekBar)
      Row(Modifier.fillMaxWidth().onPlaced { line.place = it }, Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Row(Modifier.yieldTo(menus.composer), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
          PlayPause(controller)
          onNext?.let { Morph("next") { PlayerButton(Icons.Rounded.SkipNext, "下一集", onClick = it) } }
          DanmakuToggle(controller)
          if (roomy) Morph("look") { PlayerAnchorButton("弹幕设置", { menus.danmakuSettings(it) }) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(IconSize.Normal), tint = MaterialTheme.colorScheme.onSurface)
          } }
        }
        if (menus.canSend) Box(Modifier.zIndex(1f).morph("composer")) {
          DanmakuField(menus, line, "发弹幕", 84.dp, 38.dp, Modifier.background(ink.copy(alpha = .1f), CircleShape), ink)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.yieldTo(menus.composer), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { if (roomy) {
          menus.episodes?.let { open -> Morph("episodes") { PlayerTextButton(menus.episodeLabel ?: "选集", onClick = open) } }
          if (menus.hasSubtitles) Morph("subtitles") { PlayerTextButton("字幕", menus.subtitleOn, menus::subtitles) }
          if (menus.hasPremiumAudio) Morph("audio") { PlayerTextButton("音质", menus.premiumAudioOn, menus::audio) }
          Morph("speed") { PlayerTextButton(speedLabel(controller.speed), controller.speed != 1f, menus::speed) }
          Morph("quality") { PlayerTextButton(menus.qualityLabel, onClick = menus::quality) }
        } else MoreButton(menus)
        FullscreenButton(controller) }
      }
    } else {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        seekBar()
        FullscreenButton(controller)
      }
    }
  }
}

@Composable
fun PlayPause(controller: PlayerController, glass: Boolean = false) {
  val playing = controller.clock.playing
  // 参考 MusicOne FlyingPlayerControls.kt 157–186 行。底板和图标共用同一个移动位置。
  Morph("play") {
    Box(if (glass) Modifier.playerGlass(CircleShape) else Modifier) {
      PlayerButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "暂停" else "播放", onClick = controller::togglePlay)
    }
  }
}

@Composable
fun FullscreenButton(controller: PlayerController) {
  val fullscreen = controller.screen.expanded
  Morph("fullscreen") { PlayerButton(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "退出全屏" else "全屏",
    onClick = controller::toggleFullscreen) }
}

@Composable
private fun MoreButton(menus: PlayerMenus) = Morph("settings") { PlayerAnchorButton("播放设置", { menus.more(it) }) {
  Icon(Icons.Rounded.Settings, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
} }

/** “弹”字开关：打开为主题色实心，关闭为描边。 */
@Composable
fun DanmakuToggle(controller: PlayerController) {
  val on = controller.danmakuOn
  val accent = MaterialTheme.colorScheme.primary
  Box(Modifier.morph("danmaku").pressable { controller.danmakuOn = !on; controller.touch() }.size(40.dp)
    .semantics { contentDescription = if (on) "关闭弹幕" else "打开弹幕" }, contentAlignment = Alignment.Center) {
    val shape = RoundedCornerShape(7.dp)
    Text("弹", (if (on) Modifier.background(accent, shape) else Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), shape))
      .padding(horizontal = 5.dp, vertical = 1.dp), color = if (on) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = .7f),
      style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
  }
}

@Composable
fun PlayerAnchorButton(description: String, onClick: (Rect) -> Unit, content: @Composable () -> Unit) {
  Box(Modifier.anchored(onClick).size(42.dp).semantics { contentDescription = description }, contentAlignment = Alignment.Center) { content() }
}

@Composable
fun PlayerTextButton(text: String, active: Boolean = false, onClick: (Rect) -> Unit) {
  Text(text, Modifier.anchored(onClick).padding(horizontal = 9.dp, vertical = 11.dp), maxLines = 1,
    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun TimeText(ms: Long, modifier: Modifier) =
  Text(formatDuration(ms / 1000), modifier, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, maxLines = 1)

internal fun speedLabel(speed: Float) = if (speed == 1f) "倍速" else "${speed.toString().trimEnd('0').trimEnd('.')}x"
