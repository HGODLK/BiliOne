package com.biliss.core.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.biliss.core.bili.DANMAKU_COLORFUL_NONE
import com.biliss.core.bili.DANMAKU_COLORFUL_VIP_GRADIENT
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 全应用唯一的设置来源；页面、播放器和服务读取同一份状态。 */
class SettingsStore private constructor(context: Context) {
  companion object {
    /** 默认值换过两次：2 是粉色加渐变卡片，3 是返回后底栏不再自动接着放。 */
    private const val LOOK_VERSION = 3
    @Volatile private var instance: SettingsStore? = null

    fun get(context: Context): SettingsStore =
      instance ?: synchronized(this) {
        instance ?: SettingsStore(context.applicationContext).also { instance = it }
      }
  }

  private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
  private val _state by lazy { MutableStateFlow(read()) }
  val state: StateFlow<AppSettings> by lazy { _state.asStateFlow() }

  @Synchronized
  fun update(transform: (AppSettings) -> AppSettings) {
    val value = transform(_state.value)
    _state.value = value
    prefs
      .edit()
      .putBoolean("keep_screen_on", value.keepScreenOn)
      .putBoolean("prefer_software_video", value.preferSoftwareVideo)
      .putInt("look_version", LOOK_VERSION)
      .putBoolean("pause_when_leaving_app", value.pauseWhenLeavingApp)
      .putBoolean("brightness_gesture", value.brightnessGesture)
      .putBoolean("volume_gesture", value.volumeGesture)
      .putBoolean("horizontal_seek_gesture", value.horizontalSeekGesture)
      .putBoolean("two_finger_fullscreen_gesture", value.twoFingerFullscreenGesture)
      .putBoolean("two_finger_seek_gesture", value.twoFingerSeekGesture)
      .putBoolean("fullscreen_info_gesture", value.fullscreenInfoGesture)
      .putBoolean("reduce_motion", value.reduceMotion)
      .putBoolean("disable_fullscreen_animation", value.disableFullscreenAnimation)
      .putBoolean("glass_effects", value.glassEffects)
      .putBoolean("neutral_pages", value.disableColorfulCards)
      .putBoolean("limit_image_loading_speed", value.limitImageLoadingSpeed)
      .putBoolean("retain_last_search_query", value.retainLastSearchQuery)
      .putInt("home_grid_columns", value.homeGridColumns.coerceIn(3, 6))
      .putStringSet("hidden_uploaders", value.hiddenUploaders.mapTo(HashSet()) { it.toString() })
      .putInt("home_default_tab", value.homeDefaultTab.coerceIn(0, 3))
      .putBoolean("show_playback_device_status", value.showPlaybackDeviceStatus)
      .putString("home_background_uri", value.homeBackgroundUri)
      .putString("video_background_uri", value.videoBackgroundUri)
      .putString("startup_mask_uri", value.startupMaskUri)
      .putBoolean("home_background_blur", value.homeBackgroundBlur)
      .putBoolean("video_background_blur", value.videoBackgroundBlur)
      .putBoolean("player_picture_tint", value.followPictureColor)
      .putFloat("home_background_transparency", value.homeBackgroundTransparency.coerceIn(0f, 1f))
      .putFloat("video_background_transparency", value.videoBackgroundTransparency.coerceIn(0f, 1f))
      .putFloat(
        "fullscreen_background_brightness",
        value.fullscreenBackgroundBrightness.coerceIn(0f, 1f),
      )
      .putBoolean("comment_location", value.showCommentLocation)
      .putBoolean("comment_emotes", value.showCommentEmotes)
      .putInt("controls_timeout", value.controlsTimeoutSeconds)
      .putString("theme_mode", value.themeMode.name)
      .putString("theme_accent", value.themeAccent.name)
      // 让旧键保持最新，避免应用降级后意外启用浅色模式。
      .putBoolean("force_dark_mode", value.themeMode == ThemeMode.DARK)
      .putString("preferred_resolution_mode", value.preferredResolutionMode.name)
      .putString(
        "cellular_preferred_resolution_mode",
        value.cellularPreferredResolutionMode.name,
      )
      .putString("cdn_region_preference", value.cdnRegionPreference.name)
      .putBoolean("auto_play_next", value.autoPlayNext)
      .putInt("auto_next_countdown_seconds", value.autoNextCountdownSeconds)
      .putBoolean("default_show_subtitles", value.defaultShowSubtitles)
      .putFloat(
        "subtitle_background_opacity",
        value.subtitleStyle.backgroundOpacity.coerceIn(0f, 1f),
      )
      .putFloat("subtitle_text_opacity", value.subtitleStyle.textOpacity.coerceIn(.1f, 1f))
      .putFloat("subtitle_font_scale", value.subtitleStyle.fontScale.coerceIn(.4f, 1.8f))
      .putInt("subtitle_text_color", value.subtitleStyle.textColor and 0xFFFFFF)
      .putString("subtitle_horizontal_position", value.subtitleStyle.horizontalPosition.name)
      .putBoolean("default_show_danmaku", value.defaultShowDanmaku)
      .putInt("danmaku_color", value.danmakuColor and 0xFFFFFF)
      .putInt(
        "danmaku_colorful",
        if (value.danmakuColorful == DANMAKU_COLORFUL_VIP_GRADIENT) DANMAKU_COLORFUL_VIP_GRADIENT
        else DANMAKU_COLORFUL_NONE,
      )
      .putBoolean("danmaku_smart_blocking", value.danmakuSmartBlocking)
      .putFloat("danmaku_display_area", value.danmakuDisplayArea.coerceIn(.1f, 1f))
      .putInt("danmaku_density", value.danmakuDensity.coerceIn(1, 5))
      .putInt("danmaku_block_level", value.danmakuBlockLevel.coerceIn(1, 5))
      .putFloat("danmaku_opacity", value.danmakuOpacity)
      .putFloat("danmaku_font_scale", value.danmakuFontScale)
      .putFloat("danmaku_speed", value.danmakuSpeed)
      .putBoolean("live_show_danmaku", value.liveShowDanmaku)
      .putFloat("live_danmaku_display_area", value.liveDanmakuDisplayArea.coerceIn(.1f, 1f))
      .putFloat("live_danmaku_opacity", value.liveDanmakuOpacity)
      .putFloat("live_danmaku_font_scale", value.liveDanmakuFontScale)
      .putFloat("live_danmaku_speed", value.liveDanmakuSpeed)
      .putBoolean("unlock_dolby_vision", value.unlockDolbyVision)
      .putBoolean("unlock_dolby_atmos", value.unlockDolbyAtmos)
      .putBoolean("unlock_hi_res", value.unlockHiRes)
      .putBoolean("advanced_audio_enabled", value.advancedAudioEnabled)
      .putString("advanced_audio_priority", value.advancedAudioPriority.name)
      .apply()
  }

  /** 存任何设置都会把所有默认值一起写下去；换新默认时，把旧版本存下的旧默认值当作没选过。 */
  private val oldLook: Boolean
    get() = prefs.getInt("look_version", 1) < 2

  private fun read() =
    AppSettings(
      keepScreenOn = prefs.getBoolean("keep_screen_on", true),
      preferSoftwareVideo = prefs.getBoolean("prefer_software_video", false),
      pauseWhenLeavingApp = prefs.getBoolean("pause_when_leaving_app", true),
      brightnessGesture = prefs.getBoolean("brightness_gesture", true),
      volumeGesture = prefs.getBoolean("volume_gesture", true),
      horizontalSeekGesture = prefs.getBoolean("horizontal_seek_gesture", true),
      twoFingerFullscreenGesture = prefs.getBoolean("two_finger_fullscreen_gesture", true),
      twoFingerSeekGesture =
        if (prefs.contains("two_finger_seek_gesture")) {
          prefs.getBoolean("two_finger_seek_gesture", true)
        } else {
          prefs.getBoolean("two_finger_fullscreen_gesture", true)
        },
      fullscreenInfoGesture = prefs.getBoolean("fullscreen_info_gesture", true),
      reduceMotion = prefs.getBoolean("reduce_motion", false),
      disableFullscreenAnimation = prefs.getBoolean("disable_fullscreen_animation", false),
      glassEffects = prefs.getBoolean("glass_effects", true),
      disableColorfulCards = !oldLook && prefs.getBoolean("neutral_pages", false),
      limitImageLoadingSpeed = prefs.getBoolean("limit_image_loading_speed", false),
      retainLastSearchQuery = prefs.getBoolean("retain_last_search_query", false),
      homeGridColumns = prefs.getInt("home_grid_columns", 4).coerceIn(3, 6),
      hiddenUploaders = prefs.getStringSet("hidden_uploaders", null).orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() },
      homeDefaultTab = prefs.getInt("home_default_tab", 0).coerceIn(0, 3),
      showPlaybackDeviceStatus = prefs.getBoolean("show_playback_device_status", true),
      homeBackgroundUri = prefs.getString("home_background_uri", "").orEmpty(),
      videoBackgroundUri = prefs.getString("video_background_uri", "").orEmpty(),
      startupMaskUri = prefs.getString("startup_mask_uri", "").orEmpty(),
      homeBackgroundBlur = prefs.getBoolean("home_background_blur", false),
      videoBackgroundBlur = prefs.getBoolean("video_background_blur", false),
      followPictureColor = prefs.getBoolean("player_picture_tint", true),
      homeBackgroundTransparency =
        prefs.getFloat("home_background_transparency", .6f).coerceIn(0f, 1f),
      videoBackgroundTransparency =
        prefs.getFloat("video_background_transparency", .6f).coerceIn(0f, 1f),
      fullscreenBackgroundBrightness =
        prefs.getFloat("fullscreen_background_brightness", .3f).coerceIn(0f, 1f),
      showCommentLocation = prefs.getBoolean("comment_location", true),
      showCommentEmotes = prefs.getBoolean("comment_emotes", true),
      controlsTimeoutSeconds = prefs.getInt("controls_timeout", 3),
      themeMode =
        runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", null).orEmpty())
          }
          .getOrElse {
            if (prefs.getBoolean("force_dark_mode", false)) ThemeMode.DARK else ThemeMode.SYSTEM
          },
      themeAccent =
        runCatching {
            ThemeAccent.valueOf(prefs.getString("theme_accent", null).orEmpty())
          }
          .getOrDefault(ThemeAccent.BILI_PINK).let { if (oldLook && it == ThemeAccent.CYAN) ThemeAccent.BILI_PINK else it },
      preferredResolutionMode =
        runCatching {
            PreferredResolutionMode.valueOf(
              prefs.getString("preferred_resolution_mode", null).orEmpty()
            )
          }
          .getOrDefault(PreferredResolutionMode.HIGH),
      cellularPreferredResolutionMode =
        runCatching {
            PreferredResolutionMode.valueOf(
              prefs.getString("cellular_preferred_resolution_mode", null).orEmpty()
            )
          }
          .getOrDefault(PreferredResolutionMode.MEDIUM),
      cdnRegionPreference =
        runCatching {
            CdnRegionPreference.valueOf(
              prefs.getString("cdn_region_preference", null).orEmpty()
            )
          }
          .getOrDefault(CdnRegionPreference.MAINLAND_CHINA),
      autoPlayNext = prefs.getBoolean("auto_play_next", true),
      autoNextCountdownSeconds = prefs.getInt("auto_next_countdown_seconds", 5).coerceIn(3, 10),
      defaultShowSubtitles = prefs.getBoolean("default_show_subtitles", false),
      subtitleStyle =
        SubtitleStyle(
          backgroundOpacity = prefs.getFloat("subtitle_background_opacity", .5f).coerceIn(0f, 1f),
          textOpacity = prefs.getFloat("subtitle_text_opacity", 1f).coerceIn(.1f, 1f),
          fontScale = prefs.getFloat("subtitle_font_scale", 1f).coerceIn(.4f, 1.8f),
          textColor = prefs.getInt("subtitle_text_color", 0xFFFFFF) and 0xFFFFFF,
          horizontalPosition =
            runCatching {
                SubtitleHorizontalPosition.valueOf(
                  prefs.getString("subtitle_horizontal_position", null).orEmpty()
                )
              }
              .getOrDefault(SubtitleHorizontalPosition.CENTER),
        ),
      defaultShowDanmaku = prefs.getBoolean("default_show_danmaku", true),
      danmakuFontScale = prefs.getFloat("danmaku_font_scale", 1f).coerceIn(.7f, 1.5f),
      danmakuSpeed = prefs.getFloat("danmaku_speed", 1f).coerceIn(.5f, 2f),
      danmakuColor = prefs.getInt("danmaku_color", 0xFFFFFF) and 0xFFFFFF,
      danmakuColorful =
        prefs.getInt("danmaku_colorful", DANMAKU_COLORFUL_NONE).takeIf {
          it == DANMAKU_COLORFUL_VIP_GRADIENT
        } ?: DANMAKU_COLORFUL_NONE,
      danmakuSmartBlocking = prefs.getBoolean("danmaku_smart_blocking", true),
      danmakuDisplayArea = prefs.getFloat("danmaku_display_area", .3f).coerceIn(.1f, 1f),
      danmakuDensity = prefs.getInt("danmaku_density", 3).coerceIn(1, 5),
      danmakuBlockLevel = prefs.getInt("danmaku_block_level", 1).coerceIn(1, 5),
      danmakuOpacity = prefs.getFloat("danmaku_opacity", .72f).coerceIn(.2f, 1f),
      liveShowDanmaku =
        if (prefs.contains("live_show_danmaku")) {
          prefs.getBoolean("live_show_danmaku", true)
        } else {
          prefs.getBoolean("default_show_danmaku", true)
        },
      liveDanmakuDisplayArea =
        prefs
          .getFloat(
            "live_danmaku_display_area",
            prefs.getFloat("danmaku_display_area", .3f),
          )
          .coerceIn(.1f, 1f),
      liveDanmakuOpacity =
        prefs
          .getFloat("live_danmaku_opacity", prefs.getFloat("danmaku_opacity", .72f))
          .coerceIn(.2f, 1f),
      liveDanmakuFontScale =
        prefs
          .getFloat("live_danmaku_font_scale", prefs.getFloat("danmaku_font_scale", 1f))
          .coerceIn(.7f, 1.5f),
      liveDanmakuSpeed =
        prefs
          .getFloat("live_danmaku_speed", prefs.getFloat("danmaku_speed", 1f))
          .coerceIn(.6f, 1.8f),
      unlockDolbyVision = prefs.getBoolean("unlock_dolby_vision", false),
      unlockDolbyAtmos = prefs.getBoolean("unlock_dolby_atmos", false),
      unlockHiRes = prefs.getBoolean("unlock_hi_res", false),
      advancedAudioEnabled = prefs.getBoolean("advanced_audio_enabled", false),
      advancedAudioPriority =
        runCatching {
            AdvancedAudioPriority.valueOf(
              prefs.getString("advanced_audio_priority", null).orEmpty()
            )
          }
          .getOrDefault(AdvancedAudioPriority.DOLBY),
    )
}

fun AppSettings.preferredResolutionModeFor(context: Context): PreferredResolutionMode {
  val manager =
    context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE)
      as? ConnectivityManager
  val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
  return if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) {
    cellularPreferredResolutionMode
  } else {
    preferredResolutionMode
  }
}
