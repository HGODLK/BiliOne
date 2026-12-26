package com.biliss.core.motion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale

/** 动效开关由设置模块写入，动效模块只读，避免反向依赖设置。 */
object MotionPreferences {
    var reduceMotion by mutableStateOf(false)
    var frameRate by mutableStateOf(AnimationFrameRate.DISPLAY)
}

/** 应用内动效固定按 1 倍速度播放，不受系统动画倍率影响。 */
object FixedMotionDurationScale : MotionDurationScale {
    /** 仅供调试包慢放检查转场，正式包始终为 1。 */
    var debugScale: Float = 1f
    override val scaleFactor: Float get() = debugScale
}
