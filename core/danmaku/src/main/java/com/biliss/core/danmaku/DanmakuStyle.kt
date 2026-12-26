package com.biliss.core.danmaku

import com.biliss.core.settings.AppSettings

/** 观看端的弹幕显示设置，与发送时的字号、颜色无关。 */
data class DanmakuStyle(
  val displayArea: Float = .3f,
  /** 1–5：只控制同一轨道内的左右间距，不影响轨道数量。 */
  val density: Int = 3,
  val opacity: Float = .72f,
  val fontScale: Float = 1f,
  val speed: Float = 1f,
  val smartBlocking: Boolean = true,
)

fun AppSettings.videoDanmakuStyle() =
  DanmakuStyle(danmakuDisplayArea, danmakuDensity, danmakuOpacity, danmakuFontScale, danmakuSpeed, danmakuSmartBlocking)

/** 直播弹幕设置独立于点播；直播不做防挡和密度筛选。 */
fun AppSettings.liveDanmakuStyle() =
  DanmakuStyle(liveDanmakuDisplayArea, 5, liveDanmakuOpacity, liveDanmakuFontScale, liveDanmakuSpeed, false)
