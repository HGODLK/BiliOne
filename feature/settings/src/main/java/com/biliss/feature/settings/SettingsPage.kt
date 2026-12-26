package com.biliss.feature.settings

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.design.BigTitle
import com.biliss.core.design.IconSize
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.OverlayState
import com.biliss.core.design.SettingRow
import com.biliss.core.design.anchored
import com.biliss.core.design.pressable
import com.biliss.core.navigation.LocalPageFrame
import com.biliss.core.navigation.PageBarHeight
import com.biliss.core.navigation.PageFrame
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.requireStack
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.SettingsStore
import kotlinx.coroutines.flow.update

/** 各组共用的取值、修改和弹出层。 */
internal class SettingsScope(val value: AppSettings, val overlay: OverlayState, val context: Context, val version: String, private val store: SettingsStore) {
  fun set(change: AppSettings.() -> AppSettings) = store.update { it.change() }
}

/** 首页放不下的收进下一级。 */
internal enum class SettingsLevel(val title: String, val note: String, val content: @Composable (SettingsScope) -> Unit) {
  QUALITY("画质与音质", "默认画质、高级音质和设备解锁", { SettingsCard { Quality(it) } }),
  DANMAKU("弹幕", "视频和直播的弹幕样式、屏蔽", { DanmakuLevel(it) }),
  GESTURES("手势", "亮度、音量、进度和双指操作", { SettingsCard { Gestures(it) } }),
  SUBTITLES("字幕", "默认打开和字幕样式", { SettingsCard { Subtitles(it) } }),
  BACKGROUNDS("背景与启动画面", "首页、播放页、全屏两边和启动时的画面", { SettingsCard { Backgrounds(it) } }),
}

/**
 * 设置，排法和里面的过渡都搬自 MusicOne：标题和返回写在页面里跟着滚，分组卡片，多的收进下一级；
 * 上下级之间淡入淡出加一点横移，某一项要用到时从上往下展开。
 */
@Composable
fun SettingsPage(version: String) {
  val context = LocalContext.current
  val stack = requireStack()
  @Suppress("UNCHECKED_CAST") val frame = checkNotNull(LocalPageFrame.current) as PageFrame<Route>
  val store = remember { SettingsStore.get(context) }
  val settings by store.state.collectAsStateWithLifecycle()
  val scope = SettingsScope(settings, LocalOverlay.current, context, version, store)
  var level by rememberSaveable { mutableStateOf<SettingsLevel?>(null) }
  val home = rememberLazyListState()
  DisposableEffect(level) {
    frame.interceptBack = if (level == null) null else { { level = null; true } }
    onDispose { frame.interceptBack = null }
  }
  // 设置全在本机，起飞前就按整页排好，途中只浮上来。
  PageScaffold("", atTop = { level == null && !home.canScrollBackward }, early = true, ownBack = true) { padding ->
    val area = PaddingValues(20.dp, padding.calculateTopPadding() - PageBarHeight + 20.dp, 20.dp, padding.calculateBottomPadding())
    AnimatedContent(level, Modifier.fillMaxSize(), transitionSpec = { settingsStep(targetState != null) }, label = "settings") { shown ->
      LazyColumn(Modifier.fillMaxSize(), if (shown == null) home else rememberLazyListState(), area, verticalArrangement = Arrangement.spacedBy(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item(key = "title") { SettingsHeader(shown?.title ?: "设置") { stack.back() } }
        if (shown != null) item(key = "level") { Column(Modifier.settingsWidth(), Arrangement.spacedBy(24.dp)) { shown.content(scope) } }
        else SettingsHome(scope) { level = it }
      }
    }
  }
}

private fun LazyListScope.SettingsHome(scope: SettingsScope, open: (SettingsLevel) -> Unit) {
  @Composable fun Entry(level: SettingsLevel) = EntryRow(level.title, level.note) { open(level) }
  fun part(key: String, content: @Composable ColumnScope.() -> Unit) = item(key = key) { Column(Modifier.settingsWidth(), content = content) }
  // 常用的几个入口单独放在最前面。
  part("often") { SettingsCard {
    Entry(SettingsLevel.QUALITY)
    Entry(SettingsLevel.DANMAKU)
    Entry(SettingsLevel.GESTURES)
  } }
  part("play") { SettingsSection("播放") {
    SettingsCard { Playback(scope); Entry(SettingsLevel.SUBTITLES) }
  } }
  part("look") { SettingsSection("界面") {
    SettingsGroup("主题") { Theme(scope) }
    SettingsGroup("显示") { Display(scope); Entry(SettingsLevel.BACKGROUNDS) }
    SettingsGroup("动画与性能") { Performance(scope) }
  } }
  part("reading") { SettingsSection("评论与搜索") { SettingsCard { Reading(scope) } } }
  part("storage") { SettingsSection("存储与账号") { SettingsCard { Storage(scope) } } }
  part("about") { SettingsSection("关于") { SettingsCard { About(scope) } } }
}

/** 平板上不拉满，免得标题和开关离得太远。 */
private fun Modifier.settingsWidth() = widthIn(max = 820.dp).fillMaxWidth()

@Composable
private fun SettingsHeader(title: String, onBack: () -> Unit) = Row(Modifier.settingsWidth(), verticalAlignment = Alignment.CenterVertically) {
  Box(Modifier.pressable(onClick = onBack).size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回上一级", Modifier.size(IconSize.Normal)) }
  Text(title, Modifier.padding(start = 5.dp), style = BigTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** 点开是一个贴着这一行的选单。 */
@Composable
internal fun <T> PickRow(scope: SettingsScope, title: String, selected: T, options: List<T>, label: (T) -> String, describe: (T) -> String? = { null }, note: String? = null,
  allowed: (T) -> Boolean = { true }, refusal: String = "", onPick: (T) -> Unit) {
  SettingRow(title, Modifier.anchored { at ->
    scope.overlay.menu(title, at, options.map { option ->
      MenuOption(label(option), describe(option), selected = option == selected) { if (allowed(option)) onPick(option) else scope.overlay.toast(refusal) }
    })
  }, note) { Value(label(selected)) }
}

/** 右侧的当前值，后面跟一个“›”。 */
@Composable
private fun Value(text: String) = Row {
  Text(text, Modifier.widthIn(max = 168.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
  Text(" ›", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun EntryRow(title: String, note: String?, onClick: () -> Unit) = SettingRow(title, description = note, onClick = onClick) { Value("") }

@Composable
internal fun ActionRow(title: String, description: String?, action: String, enabled: Boolean = true, onClick: () -> Unit) =
  SettingRow(title, description = description, enabled = enabled, onClick = onClick) { Value(action) }
