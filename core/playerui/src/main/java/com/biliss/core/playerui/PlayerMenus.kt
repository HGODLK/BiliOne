package com.biliss.core.playerui

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.VideoChapter
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.OverlayState
import com.biliss.core.design.SubtitleStyleRows
import com.biliss.core.design.formatDuration
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import com.biliss.core.player.PlaybackSnapshot
import com.biliss.core.settings.SettingsStore

private val Speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** 点播播放菜单，全部走应用统一浮层。 */
class PlayerMenus internal constructor(
  internal val controller: PlayerController,
  private val overlay: OverlayState,
  private val stack: PageStack<Route>,
  private val snapshot: PlaybackSnapshot?,
  internal val composer: DanmakuComposer,
  val episodes: ((Rect) -> Unit)?,
  /** 断网看缓存时发不出弹幕，入口一并收起。 */
  val canSend: Boolean,
  /** 正在放第几集，写在选集按钮上。 */
  val episodeLabel: String? = null,
) {
  private val data = snapshot?.playData
  private val engine = controller.engine
  private val key = controller.key
  val chapters: List<VideoChapter> = data?.chapters.orEmpty()
  val hasSubtitles = snapshot?.subtitles?.tracks?.isNotEmpty() == true
  val subtitleOn = snapshot?.subtitles?.selectedId != null
  val hasPremiumAudio = snapshot?.offline == false && (data?.dolbyAudioUrl != null || data?.hiResAudioUrl != null)
  val premiumAudioOn = data?.premiumAudioMode != null
  val qualityLabel = data?.streams?.getOrNull(data.currentStreamIndex)?.quality ?: "画质"

  fun quality(at: Rect) {
    val current = data ?: return
    if (snapshot?.offline == true) return overlay.menu("画质", at, listOf(MenuOption(qualityLabel, "已缓存", selected = true) {},
      MenuOption("在线播放", "可以选其他画质") { engine.goOnline(key) }))
    overlay.menu("画质", at, current.streams.mapIndexed { index, stream ->
      MenuOption(stream.quality, selected = index == current.currentStreamIndex) { engine.selectQuality(key, index) }
    })
  }

  fun speed(at: Rect) = overlay.menu("倍速", at, Speeds.reversed().map { value ->
    MenuOption("${value}x", selected = value == controller.speed) { controller.changeSpeed(value) }
  })

  fun subtitles(at: Rect) {
    val state = snapshot?.subtitles ?: return
    overlay.menu("字幕", at, listOf(MenuOption("字幕样式", "字号、颜色和位置", Icons.Rounded.Tune) { overlay.panel(at) { SubtitleStylePanel() } },
      MenuOption("关闭", selected = state.selectedId == null) { engine.selectSubtitle(key, null) }) +
      state.tracks.map { track ->
        MenuOption(track.displayLabel, selected = track.id == state.selectedId) { engine.selectSubtitle(key, track.id) }
      })
  }

  fun audio(at: Rect) = overlay.menu("音质", at, buildList {
    val mode = data?.premiumAudioMode
    add(MenuOption("普通音质", selected = mode == null) { mode?.let { engine.togglePremiumAudio(key, it) } })
    fun option(label: String, wanted: PremiumAudioMode) = MenuOption(label, selected = mode == wanted) {
      if (mode != wanted) engine.togglePremiumAudio(key, wanted)
    }
    if (data?.dolbyAudioUrl != null) add(option("杜比全景声", PremiumAudioMode.DOLBY))
    if (data?.hiResAudioUrl != null) add(option("Hi-Res 无损", PremiumAudioMode.HI_RES))
  })

  fun chapters(at: Rect) {
    val now = controller.clock.positionMs
    overlay.menu("章节", at, chapters.map { chapter ->
      MenuOption(chapter.title, formatDuration(chapter.startMs / 1000), selected = now in chapter.startMs until chapter.endMs) {
        controller.seekTo(chapter.startMs)
      }
    })
  }

  fun danmakuSettings(at: Rect? = null) = overlay.panel(at) { DanmakuSettingsPanel() }

  fun sendDanmaku() {
    if (stack.top?.key != key) return
    if (!com.biliss.core.bili.AccountCenter.signedIn) return controller.leaveFullscreen { stack.requireLogin() }
    controller.compose()
  }

  fun more(at: Rect) = overlay.menu(null, at, buildList {
    add(MenuOption("画质", qualityLabel, Icons.Rounded.HighQuality) { quality(at) })
    add(MenuOption("倍速", "${controller.speed}x", Icons.Rounded.Speed) { speed(at) })
    if (hasSubtitles) add(MenuOption("字幕", if (subtitleOn) "已开启" else "已关闭", Icons.Rounded.Subtitles) { subtitles(at) })
    if (hasPremiumAudio) add(MenuOption("音质", icon = Icons.Rounded.GraphicEq) { audio(at) })
    if (chapters.size > 1) add(MenuOption("章节", icon = Icons.Rounded.Timeline) { chapters(at) })
    episodes?.let { open -> add(MenuOption("选集", icon = Icons.AutoMirrored.Rounded.FormatListBulleted) { open(at) }) }
    if (canSend) add(MenuOption("发送弹幕", icon = Icons.Rounded.Edit) { sendDanmaku() })
    add(MenuOption("弹幕设置", icon = Icons.Rounded.Tune) { danmakuSettings() })
  })
}

@Composable
fun rememberPlayerMenus(controller: PlayerController, danmaku: VodDanmaku, episodes: ((Rect) -> Unit)? = null, episodeLabel: String? = null): PlayerMenus =
  PlayerMenus(controller, LocalOverlay.current, requireStack(), controller.ownedSnapshot(), rememberDanmakuComposer(controller, danmaku), episodes,
    controller.ownedSnapshot()?.offline != true || LocalContext.current.online(), episodeLabel)

@Composable
private fun SubtitleStylePanel() {
  val store = SettingsStore.get(LocalContext.current)
  val settings by store.state.collectAsStateWithLifecycle()
  Text("字幕样式", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  SubtitleStyleRows(settings.subtitleStyle) { change -> store.update { it.copy(subtitleStyle = it.subtitleStyle.change()) } }
}

private fun Context.online(): Boolean {
  val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  return manager.activeNetworkInfo?.isConnected == true
}
