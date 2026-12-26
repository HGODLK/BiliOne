package com.biliss.core.motion

import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.animation.core.VectorizedFloatAnimationSpec
import androidx.compose.animation.core.VectorizedSpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween

/** 全应用的快慢只有这几档，页面里不写别的毫秒数。 */
object Pace {
    /** 手指碰到的反馈：按下、图标和文字换掉。 */
    const val TOUCH = 180
    /** 一个组件自己的变化：展开、滑块、面板、单块滑进滑出。 */
    const val ARTIST_TAB = 280
    const val PART = 320
    /** 卡片长成页面，和它返回。 */
    const val PAGE = 420
    const val PAGE_BACK = 320
    /** 播放页、设置、全屏：走满一整屏。 */
    const val STAGE = 480
    const val STAGE_BACK = 360
    /** 颜色、亮度、进度数字，不是位置在动。 */
    const val LIGHT = 900
    const val VIDEO_GLOW = 120
    const val VIDEO_PAPER = 400

    // 下面几档原样取自 MusicOne，各有各的用处，不混用。
    /** 点开卡片之前，卡片上的字先淡掉。 */
    const val HUSH = 120
    /** 封面落回卡片以后，字再显出来。 */
    const val RESTORE = 300
    /** 停稳后挂上的列表、晚到的数据淡入一次。 */
    const val ENTRANCE = 300
    const val REVEAL_FADE = 240
    /** 同级内容左右换一份：排序、分区、UP 主。 */
    const val SWITCH = 360
    /** 菜单：淡入、长大，收起时淡出、缩小。 */
    const val MENU_FADE = 220
    const val MENU_GROW = 280
    const val MENU_FADE_OUT = 180
    const val MENU_SHRINK = 220
    /** 页内搜索框展开、收起。 */
    const val FIELD_OPEN = 260
    const val FIELD_CLOSE = 220
    /** 右上角的搜索框长成菜单、收回去。 */
    const val SEARCH_OPEN = 480
    const val SEARCH_CLOSE = 360
    /** 从底下拉出来的抽屉。 */
    const val DRAWER_OPEN = 360
    const val DRAWER_CLOSE = 280
    /** 底栏沉下去、浮上来。 */
    const val BAR = 460
    /** 设置里换到下一级：淡入、横移，旧的淡出、横移。 */
    const val STEP_IN = 320
    const val STEP_SLIDE = 360
    const val STEP_OUT = 220
    const val STEP_SLIDE_OUT = 280
}

/** MusicOne 里不用通用曲线的两处。 */
private val RestoreEase = CubicBezierEasing(.4f, 0f, .2f, 1f)
private val DrawerEase = CubicBezierEasing(.25f, 0f, .15f, 1f)

/** 封面落稳以后，卡片上的字缓缓显出来。 */
fun <T> restoreMotion(): FiniteAnimationSpec<T> = if (MotionPreferences.reduceMotion) snap() else tween(Pace.RESTORE, easing = RestoreEase)

/** 抽屉拉出和收回。 */
fun <T> drawerMotion(open: Boolean): FiniteAnimationSpec<T> = if (MotionPreferences.reduceMotion) snap() else tween(if (open) Pace.DRAWER_OPEN else Pace.DRAWER_CLOSE, easing = DrawerEase)

/** 手势松手后的弹簧刚度，都是临界阻尼。 */
object Pull {
    const val PART = 420f
    const val STAGE = 320f
    const val DRAWER = 360f
}

/** 参考 MusicOne MusicMotionSpec.kt 11-14 行，没有改动。 */
fun <T> motionTween(millis: Int = Pace.PART, delayMillis: Int = 0): FiniteAnimationSpec<T> =
    if (millis <= 0 || MotionPreferences.reduceMotion) snap()
    else tween(millis, delayMillis.coerceAtLeast(0), CubicBezierEasing(.2f, 0f, 0f, 1f))

/**
 * 手势松手后的归位。参考 MusicOne MusicMotionSpec.kt 16-18 行；改动：停下来的精度更细，免得最后跳一下。
 * [visibilityThreshold] 是停下来时最多差多少；不给就按“走满一整屏也不到十分之一像素”算，
 * 位置用像素表示的要自己给，否则尾巴太长。
 */
fun <T> motionSpring(stiffness: Float = Pull.PART, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (MotionPreferences.reduceMotion) snap() else SettleSpec(stiffness, visibilityThreshold)

/** 收尾最多差这么多：整屏 2400 像素时约 0.1 像素，看不出最后跳了一下。 */
const val MotionPrecision = .00005f

/** 位置直接用像素表示时的收尾精度。 */
const val PixelPrecision = .1f

private data class SettleSpec<T>(val stiffness: Float, val threshold: T?) : FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<T, V>): VectorizedFiniteAnimationSpec<V> =
        if (threshold == null) VectorizedFloatAnimationSpec(FloatSpringSpec(1f, stiffness, MotionPrecision))
        else VectorizedSpringSpec(1f, stiffness, converter.convertToVector(threshold))
}
