package com.biliss.core.settings

import com.biliss.core.bili.DANMAKU_COLORFUL_NONE

enum class ThemeMode(val title: String, val description: String) {
  SYSTEM("跟随系统", "随平板的浅色或深色外观自动切换"),
  LIGHT("浅色", "始终使用明亮、清爽的浅色主题"),
  DARK("深色", "始终使用低亮度的深色主题"),
}

enum class ThemeAccent(val title: String, val description: String) {
  CYAN("青色", "BiliOne 默认的清爽青色"),
  BILI_PINK("Bili 粉", "更接近哔哩哔哩的活力粉色"),
  BLUE("蓝色", "沉静、清晰的经典蓝色"),
  PURPLE("紫色", "柔和而醒目的紫色"),
  GREEN("绿色", "自然、低刺激的绿色"),
}

enum class PreferredResolutionMode(val title: String, val description: String) {
  EXTREME("极高", "设备撑得住就选最高画质，细节拉满 (✧ω✧)"),
  ULTRA_HIGH("超高", "优先 1080P+ / 1080P60，清晰又顺滑 (๑•̀ㅂ•́)و"),
  HIGH("高", "优先 1080P，日常观看刚刚好 (｡•̀ᴗ-)✧"),
  MEDIUM("一般", "优先 720P，更省流量也更轻快 (～￣▽￣)～"),
  LOW("低", "优先 480P，网络紧张时稳稳看 ( •̀ ω •́ )"),
}

enum class CdnRegionPreference(
  val title: String,
  val description: String,
  val preferredHost: String,
) {
  MAINLAND_CHINA(
    "中国大陆",
    "主线优先使用国内节点，换线时优先当前运营商",
    "d1--cn-gotcha208.bilivideo.com",
  ),
  HONG_KONG_MACAO_TAIWAN(
    "港澳台",
    "主线优先使用港澳台及东亚节点",
    "d1--ov-gotcha07.bilivideo.com",
  ),
  JAPAN_KOREA(
    "日韩",
    "主线优先使用日韩及东亚节点",
    "d1--ov-gotcha07.bilivideo.com",
  ),
  NORTH_AMERICA(
    "北美",
    "主线优先使用北美节点",
    "d1--ov-gotcha07.bilivideo.com",
  ),
  SOUTH_AMERICA(
    "南美",
    "主线优先使用南美节点",
    "d1--ov-gotcha209.bilivideo.com",
  ),
  EUROPE(
    "欧洲",
    "主线优先使用欧洲节点",
    "d1--ov-gotcha209.bilivideo.com",
  ),
  AFRICA(
    "非洲",
    "主线优先使用非洲节点",
    "d1--ov-gotcha05.bilivideo.com",
  ),
}

enum class AdvancedAudioPriority(val title: String, val description: String) {
  DOLBY("优先 Dolby", "优先杜比全景声；不可用时自动改用 HiRes"),
  HI_RES("优先 HiRes", "优先 HiRes 无损；不可用时自动改用 Dolby"),
}

enum class SubtitleHorizontalPosition(val label: String) {
  LEFT("居左"),
  CENTER("居中"),
  RIGHT("居右"),
}

data class SubtitleStyle(
  val backgroundOpacity: Float = .5f,
  val textOpacity: Float = 1f,
  val fontScale: Float = 1f,
  val textColor: Int = 0xFFFFFF,
  val horizontalPosition: SubtitleHorizontalPosition = SubtitleHorizontalPosition.CENTER,
)

fun canSelectPreferredResolution(
  mode: PreferredResolutionMode,
  vipActive: Boolean,
): Boolean =
  vipActive ||
    (mode != PreferredResolutionMode.EXTREME && mode != PreferredResolutionMode.ULTRA_HIGH)

data class AppSettings(
  val keepScreenOn: Boolean = true,
  val preferSoftwareVideo: Boolean = false,
  /** 普通视频也交给系统合成器显示（老版的做法），用来对照绿屏。 */
  val pauseWhenLeavingApp: Boolean = true,
  val brightnessGesture: Boolean = true,
  val volumeGesture: Boolean = true,
  val horizontalSeekGesture: Boolean = true,
  val twoFingerFullscreenGesture: Boolean = true,
  val twoFingerSeekGesture: Boolean = true,
  val fullscreenInfoGesture: Boolean = true,
  val reduceMotion: Boolean = false,
  val disableFullscreenAnimation: Boolean = false,
  val glassEffects: Boolean = true,
  val disableColorfulCards: Boolean = false,
  val limitImageLoadingSpeed: Boolean = false,
  val retainLastSearchQuery: Boolean = false,
  val homeGridColumns: Int = 4,
  /** 推荐里不想再看到的 UP 主。 */
  val hiddenUploaders: Set<Long> = emptySet(),
  /** Secondary page shown inside the home root on startup: 0 推荐, 1 动态, 2 热门, 3 直播. */
  val homeDefaultTab: Int = 0,
  val showPlaybackDeviceStatus: Boolean = true,
  val homeBackgroundUri: String = "",
  val videoBackgroundUri: String = "",
  /** 为空则在本地的启动预热蒙版上保留内置的 BiliOne 前景图。 */
  val startupMaskUri: String = "",
  val homeBackgroundBlur: Boolean = false,
  val videoBackgroundBlur: Boolean = false,
  val followPictureColor: Boolean = true,
  val homeBackgroundTransparency: Float = .6f,
  val videoBackgroundTransparency: Float = .6f,
  /** 全屏点播视频周围封面派生黑边的亮度。 */
  val fullscreenBackgroundBrightness: Float = .3f,
  val showCommentLocation: Boolean = true,
  val showCommentEmotes: Boolean = true,
  val controlsTimeoutSeconds: Int = 3,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val themeAccent: ThemeAccent = ThemeAccent.BILI_PINK,
  val preferredResolutionMode: PreferredResolutionMode = PreferredResolutionMode.HIGH,
  val cellularPreferredResolutionMode: PreferredResolutionMode = PreferredResolutionMode.MEDIUM,
  val cdnRegionPreference: CdnRegionPreference = CdnRegionPreference.MAINLAND_CHINA,
  val autoPlayNext: Boolean = true,
  val autoNextCountdownSeconds: Int = 5,
  val defaultShowSubtitles: Boolean = false,
  val subtitleStyle: SubtitleStyle = SubtitleStyle(),
  val defaultShowDanmaku: Boolean = true,
  val danmakuColor: Int = 0xFFFFFF,
  val danmakuColorful: Int = DANMAKU_COLORFUL_NONE,
  val danmakuSmartBlocking: Boolean = true,
  val danmakuDisplayArea: Float = .3f,
  val danmakuDensity: Int = 3,
  val danmakuBlockLevel: Int = 1,
  val danmakuOpacity: Float = .72f,
  val danmakuFontScale: Float = 1f,
  val danmakuSpeed: Float = 1f,
  /** 直播间弹幕设置有意独立于点播视频设置。 */
  val liveShowDanmaku: Boolean = true,
  val liveDanmakuDisplayArea: Float = .3f,
  val liveDanmakuOpacity: Float = .72f,
  val liveDanmakuFontScale: Float = 1f,
  val liveDanmakuSpeed: Float = 1f,
  val unlockDolbyVision: Boolean = false,
  val unlockDolbyAtmos: Boolean = false,
  val unlockHiRes: Boolean = false,
  val advancedAudioEnabled: Boolean = false,
  val advancedAudioPriority: AdvancedAudioPriority = AdvancedAudioPriority.DOLBY,
)
