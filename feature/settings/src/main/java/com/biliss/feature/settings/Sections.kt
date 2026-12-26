package com.biliss.feature.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.design.Choices
import com.biliss.core.design.Corner
import com.biliss.core.design.SettingRow
import com.biliss.core.design.SliderRow
import com.biliss.core.design.SubtitleStyleRows
import com.biliss.core.design.SwitchRow
import com.biliss.core.design.formatBytes
import com.biliss.core.design.pressable
import com.biliss.core.design.sample
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.requireStack
import com.biliss.core.settings.AdvancedAudioPriority
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.CdnRegionPreference
import com.biliss.core.settings.DeviceMediaCapabilities
import com.biliss.core.settings.PreferredResolutionMode
import com.biliss.core.settings.SimAvailability
import com.biliss.core.settings.ThemeAccent
import com.biliss.core.settings.ThemeMode
import com.biliss.core.settings.canSelectPreferredResolution
import com.biliss.core.settings.detectSimAvailability
import com.biliss.feature.account.AppAuthPanel
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Theme(scope: SettingsScope) {
  val value = scope.value
  Group("主题") { Choices(ThemeMode.entries, value.themeMode, { scope.set { copy(themeMode = it) } }, Modifier.padding(horizontal = 12.dp)) { it.title } }
  Group("主题色") { Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
    ThemeAccent.entries.forEach { accent ->
      val on by animateFloatAsState(if (accent == value.themeAccent) 1f else 0f, motionTween(), label = "accent")
      val color = accent.sample(isSystemInDarkTheme() && value.themeMode == ThemeMode.SYSTEM || value.themeMode == ThemeMode.DARK)
      Box(Modifier.size(44.dp).pressable(role = Role.RadioButton) { scope.set { copy(themeAccent = accent) } }.semantics { contentDescription = accent.title }.drawBehind {
        drawCircle(color, size.minDimension / 2 - 6.dp.toPx() * on)
        if (on > 0f) drawCircle(color, size.minDimension / 2 - 1.dp.toPx(), alpha = on, style = Stroke(2.dp.toPx()))
      })
    }
  } }
}

@Composable
internal fun Display(scope: SettingsScope) {
  val value = scope.value
  PickRow(scope, "打开应用时停在", value.homeDefaultTab.coerceIn(HomeTabs.indices), HomeTabs.indices.toList(), { HomeTabs[it] }) { scope.set { copy(homeDefaultTab = it) } }
  // 横竖屏都显示，看的是设备有多大。
  if (LocalConfiguration.current.smallestScreenWidthDp >= 600) SliderRow("首页列数", value.homeGridColumns.toFloat(), { scope.set { copy(homeGridColumns = it.roundToInt()) } }, range = 3f..6f, steps = 2) { "${it.roundToInt()} 列" }
  SwitchRow("页面跟着封面取色", !value.disableColorfulCards, { scope.set { copy(disableColorfulCards = !it) } }, description = "卡片和页面的底色跟着头像、封面走")
  SwitchRow("实时毛玻璃", value.glassEffects, { scope.set { copy(glassEffects = it) } }, description = "关掉后改用不透明的底，更省电")
}

@Composable
internal fun Performance(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("减少动态效果", value.reduceMotion, { scope.set { copy(reduceMotion = it) } }, description = "页面切换只保留淡入淡出")
  SwitchRow("关闭全屏动画", value.disableFullscreenAnimation, { scope.set { copy(disableFullscreenAnimation = it) } }, description = "个别设备全屏切换不流畅时使用")
  SwitchRow("限制图片加载速度", value.limitImageLoadingSpeed, { scope.set { copy(limitImageLoadingSpeed = it) } }, description = "快速滑动时分批加载封面，更稳但出现得稍晚")
}

private val HomeTabs = listOf("推荐", "动态", "热门", "直播")

@Composable
internal fun Backgrounds(scope: SettingsScope) {
  val value = scope.value
  PictureRow("首页背景图", value.homeBackgroundUri) { scope.set { copy(homeBackgroundUri = it) } }
  SettingsReveal(value.homeBackgroundUri.isNotBlank()) { SwitchRow("模糊首页背景", value.homeBackgroundBlur, { scope.set { copy(homeBackgroundBlur = it) } }) }
  SettingsReveal(value.homeBackgroundUri.isNotBlank() && !value.homeBackgroundBlur) { SliderRow("首页背景透明度", value.homeBackgroundTransparency, { scope.set { copy(homeBackgroundTransparency = it) } }, range = 0f..1f) }
  PictureRow("播放页背景图", value.videoBackgroundUri) { scope.set { copy(videoBackgroundUri = it) } }
  SettingsReveal(value.videoBackgroundUri.isBlank()) { SwitchRow("播放页跟随画面颜色", value.followPictureColor, { scope.set { copy(followPictureColor = it) } }) }
  SettingsReveal(value.videoBackgroundUri.isNotBlank()) { SwitchRow("模糊播放页背景", value.videoBackgroundBlur, { scope.set { copy(videoBackgroundBlur = it) } }) }
  SettingsReveal(value.videoBackgroundUri.isNotBlank() && !value.videoBackgroundBlur) { SliderRow("播放页背景透明度", value.videoBackgroundTransparency, { scope.set { copy(videoBackgroundTransparency = it) } }, range = 0f..1f) }
  SliderRow("全屏黑边亮度", value.fullscreenBackgroundBrightness, { scope.set { copy(fullscreenBackgroundBrightness = it) } }) { if (it < .01f) "全黑" else "${(it * 100).roundToInt()}%" }
  PictureRow("启动画面", value.startupMaskUri, "下次打开应用时全屏显示") { scope.set { copy(startupMaskUri = it) } }
}

@Composable
internal fun Playback(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("播放时保持亮屏", value.keepScreenOn, { scope.set { copy(keepScreenOn = it) } })
  SwitchRow("离开应用时暂停", value.pauseWhenLeavingApp, { scope.set { copy(pauseWhenLeavingApp = it) } }, description = "关掉后可以在后台继续听")
  SwitchRow("自动播放下一集", value.autoPlayNext, { scope.set { copy(autoPlayNext = it) } })
  SettingsReveal(value.autoPlayNext) { SliderRow("连播倒计时", value.autoNextCountdownSeconds.toFloat(), { scope.set { copy(autoNextCountdownSeconds = it.roundToInt()) } }, range = 3f..10f, steps = 6) { "${it.roundToInt()} 秒" } }
  SliderRow("控件自动隐藏", value.controlsTimeoutSeconds.toFloat(), { scope.set { copy(controlsTimeoutSeconds = it.roundToInt()) } }, range = 2f..10f, steps = 7) { "${it.roundToInt()} 秒" }
  SwitchRow("显示时间、网络和电量", value.showPlaybackDeviceStatus, { scope.set { copy(showPlaybackDeviceStatus = it) } }, description = "全屏播放时显示在右上角")
  SwitchRow("视频用软件解码", value.preferSoftwareVideo, { scope.set { copy(preferSoftwareVideo = it) } }, description = "画面变绿或花屏时打开，更费电；从下一个视频开始生效")
  PickRow(scope, "CDN 地区", value.cdnRegionPreference, CdnRegionPreference.entries, { it.title }, { it.description }) { scope.set { copy(cdnRegionPreference = it) } }
}

@Composable
internal fun Quality(scope: SettingsScope) {
  val value = scope.value
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val sim = remember { detectSimAvailability(scope.context) }
  val capabilities = remember { DeviceMediaCapabilities.detect(scope.context) }
  @Composable fun Resolution(title: String, mode: PreferredResolutionMode, pick: (PreferredResolutionMode) -> Unit) =
    PickRow(scope, title, mode, PreferredResolutionMode.entries, { it.title }, { it.description }, allowed = { canSelectPreferredResolution(it, user.vipActive) }, refusal = "这一档只有大会员可以选", onPick = pick)
  Resolution("Wi-Fi 下的画质", value.preferredResolutionMode) { scope.set { copy(preferredResolutionMode = it) } }
  if (sim != SimAvailability.ABSENT) Resolution("移动网络下的画质", value.cellularPreferredResolutionMode) { scope.set { copy(cellularPreferredResolutionMode = it) } }
  SwitchRow("高级音质", value.advancedAudioEnabled, { scope.set { copy(advancedAudioEnabled = it) } }, description = "视频带杜比全景声或 Hi-Res 音轨时自动使用")
  SettingsReveal(value.advancedAudioEnabled) { PickRow(scope, "两种都有时", value.advancedAudioPriority, AdvancedAudioPriority.entries, { it.title }, { it.description }) { scope.set { copy(advancedAudioPriority = it) } } }
  val unsupported = "这台设备没有报告支持，只建议试试看"
  if (!capabilities.supportsDolbyVision) SwitchRow("解锁杜比视界", value.unlockDolbyVision, { scope.set { copy(unlockDolbyVision = it) } }, description = unsupported)
  if (!capabilities.supportsDolbyAtmos) SwitchRow("解锁杜比全景声", value.unlockDolbyAtmos, { scope.set { copy(unlockDolbyAtmos = it) } }, description = unsupported)
  if (!capabilities.supportsHiRes) SwitchRow("解锁 Hi-Res", value.unlockHiRes, { scope.set { copy(unlockHiRes = it) } }, description = unsupported)
}

@Composable
internal fun Gestures(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("左侧上下滑调亮度", value.brightnessGesture, { scope.set { copy(brightnessGesture = it) } })
  SwitchRow("右侧上下滑调音量", value.volumeGesture, { scope.set { copy(volumeGesture = it) } })
  SwitchRow("左右滑调进度", value.horizontalSeekGesture, { scope.set { copy(horizontalSeekGesture = it) } })
  SwitchRow("双指张合切换全屏", value.twoFingerFullscreenGesture, { scope.set { copy(twoFingerFullscreenGesture = it) } })
  SwitchRow("双指双击快进快退", value.twoFingerSeekGesture, { scope.set { copy(twoFingerSeekGesture = it) } }, description = "左半边退 5 秒，右半边进 5 秒")
}

@Composable
internal fun DanmakuLevel(scope: SettingsScope) {
  SettingsGroup("视频") { Danmaku(scope) }
  SettingsGroup("直播") { LiveDanmaku(scope) }
}

@Composable
private fun Danmaku(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("默认显示弹幕", value.defaultShowDanmaku, { scope.set { copy(defaultShowDanmaku = it) } })
  SwitchRow("智能屏蔽", value.danmakuSmartBlocking, { scope.set { copy(danmakuSmartBlocking = it) } }, description = "先藏起重复和低质量的弹幕")
  SettingsReveal(value.danmakuSmartBlocking) { SliderRow("屏蔽等级", value.danmakuBlockLevel.toFloat(), { scope.set { copy(danmakuBlockLevel = it.roundToInt()) } }, range = 1f..5f, steps = 3) { "${it.roundToInt()} 级" } }
  SliderRow("同屏密度", value.danmakuDensity.toFloat(), { scope.set { copy(danmakuDensity = it.roundToInt()) } }, range = 1f..5f, steps = 3) { "${it.roundToInt()} 级" }
  DanmakuLook(value.danmakuDisplayArea, value.danmakuOpacity, value.danmakuFontScale, value.danmakuSpeed) { area, opacity, font, speed ->
    scope.set { copy(danmakuDisplayArea = area, danmakuOpacity = opacity, danmakuFontScale = font, danmakuSpeed = speed) }
  }
}

@Composable
private fun LiveDanmaku(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("默认显示直播弹幕", value.liveShowDanmaku, { scope.set { copy(liveShowDanmaku = it) } })
  DanmakuLook(value.liveDanmakuDisplayArea, value.liveDanmakuOpacity, value.liveDanmakuFontScale, value.liveDanmakuSpeed) { area, opacity, font, speed ->
    scope.set { copy(liveDanmakuDisplayArea = area, liveDanmakuOpacity = opacity, liveDanmakuFontScale = font, liveDanmakuSpeed = speed) }
  }
}

@Composable
private fun DanmakuLook(area: Float, opacity: Float, font: Float, speed: Float, onChange: (Float, Float, Float, Float) -> Unit) {
  SliderRow("显示区域", area, { onChange(it, opacity, font, speed) }, range = .1f..1f)
  SliderRow("不透明度", opacity, { onChange(area, it, font, speed) }, range = .1f..1f)
  SliderRow("字号", font, { onChange(area, opacity, it, speed) }, range = .5f..2f)
  SliderRow("速度", speed, { onChange(area, opacity, font, it) }, range = .5f..2f) { "${(it * 10).roundToInt() / 10f}×" }
}

@Composable
internal fun Subtitles(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("默认打开字幕", value.defaultShowSubtitles, { scope.set { copy(defaultShowSubtitles = it) } })
  SubtitleStyleRows(value.subtitleStyle) { change -> scope.set { copy(subtitleStyle = subtitleStyle.change()) } }
}

@Composable
internal fun Reading(scope: SettingsScope) {
  val value = scope.value
  SwitchRow("显示评论的 IP 属地", value.showCommentLocation, { scope.set { copy(showCommentLocation = it) } })
  SwitchRow("显示评论里的表情", value.showCommentEmotes, { scope.set { copy(showCommentEmotes = it) } }, description = "关掉后显示表情的文字代码")
  SettingsReveal(value.hiddenUploaders.isNotEmpty()) { ActionRow("不想看的 UP 主", "推荐里已经藏起 ${value.hiddenUploaders.size} 位", "清空", true) { scope.set { copy(hiddenUploaders = emptySet()) } } }
  SwitchRow("搜索保留上次的词", value.retainLastSearchQuery, { scope.set { copy(retainLastSearchQuery = it) } }, description = "再次打开搜索时直接显示上次的结果")
}

@Composable
internal fun Storage(scope: SettingsScope) {
  val context = scope.context.applicationContext
  val coroutine = rememberCoroutineScope()
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  var bytes by remember { mutableStateOf<Long?>(null) }
  var clearing by remember { mutableStateOf(false) }
  var authorized by remember(user.mid) { mutableStateOf(BiliHttpClient.hasValidAppAccessToken()) }
  LaunchedEffect(Unit) { bytes = withContext(Dispatchers.IO) { AppCache.sizeBytes(context) } }
  ActionRow("播放和图片缓存", when { clearing -> "正在清理"; bytes == null -> "正在计算"; else -> "占用 ${formatBytes(bytes!!)}，清理不影响登录和离线内容" }, "清理", !clearing) {
    coroutine.launch {
      clearing = true
      withContext(Dispatchers.IO) { AppCache.clear(context); bytes = AppCache.sizeBytes(context) }
      clearing = false
      scope.overlay.toast("缓存已清理")
    }
  }
  SettingsReveal(user.isLogin && !authorized) {
    ActionRow("个人主页 IP 属地", "需要用哔哩哔哩再扫一次码", "去授权") {
      scope.overlay.panel { AppAuthPanel { authorized = true; scope.overlay.dismiss(); scope.overlay.toast("授权成功") } }
    }
  }
  ActionRow("恢复默认设置", "登录、缓存和离线内容都会保留", "恢复") {
    scope.overlay.confirm("恢复默认设置？", "主题、播放、手势和弹幕选项都会回到默认值。", "恢复", destructive = true) { scope.set { AppSettings() } }
  }
}

@Composable
internal fun About(scope: SettingsScope) {
  val stack = requireStack()
  val context = LocalContext.current
  val appName = context.applicationInfo.loadLabel(context.packageManager).toString()
  SettingRow(appName, description = "版本 ${scope.version}")
  UpdateRow(scope)
  ActionRow("界面组件", "所有公共组件和状态，可以当场切换深浅色", "查看") { stack.openPlain(Route.Components) }
  SettingRow("说明", description = "第三方客户端，内容来自哔哩哔哩，与官方无关")
}

/** 小标题和它的选项是同一行，中间不能被分隔线切开。 */
@Composable
private fun Group(title: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
  Text(title, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleSmall)
  content()
}

/** 选图用系统文件选择器，长期授权只针对选中的那一张。 */
@Composable
private fun PictureRow(title: String, uri: String, note: String? = null, onChange: (String) -> Unit) {
  val context = LocalContext.current
  val change by rememberUpdatedState(onChange)
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
    if (picked != null) {
      runCatching { context.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      change(picked.toString())
    }
  }
  val colors = MaterialTheme.colorScheme
  SettingRow(title, description = if (uri.isBlank()) note ?: "没有设置" else note, onClick = { picker.launch(arrayOf("image/*")) }) {
    if (uri.isNotBlank()) {
      Text("清除", Modifier.pressable { onChange("") }.padding(8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
      AsyncImage(uri, null, Modifier.size(56.dp, 40.dp).clip(RoundedCornerShape(Corner.Thumb)), contentScale = ContentScale.Crop)
    } else Text("选择", color = colors.primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
  }
}

private suspend fun <T> quiet(block: () -> T): T? = try {
  withContext(Dispatchers.IO) { block() }
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
}
