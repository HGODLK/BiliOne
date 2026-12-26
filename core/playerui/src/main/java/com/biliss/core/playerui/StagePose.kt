package com.biliss.core.playerui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import com.biliss.core.motion.motionLerp
import kotlin.math.cos
import kotlin.math.sin

/** 舞台此刻的样子：[rect] 是转之前的框，绕自己的中心转 [angle] 度。 */
internal class StagePose(val rect: Rect, val angle: Float) {
  /** 转过以后的四个角连成的一块。 */
  fun path(): Path {
    val turn = Math.toRadians(angle.toDouble())
    fun at(corner: Offset) = (corner - rect.center).let { rect.center + Offset((it.x * cos(turn) - it.y * sin(turn)).toFloat(), (it.x * sin(turn) + it.y * cos(turn)).toFloat()) }
    return Path().apply {
      at(rect.topLeft).let { moveTo(it.x, it.y) }
      listOf(rect.topRight, rect.bottomRight, rect.bottomLeft).forEach { corner -> at(corner).let { lineTo(it.x, it.y) } }
      close()
    }
  }
}

/**
 * 从页面里的位置放大到全屏。[tilt] 不为 0 时屏幕竖着，画面边放大边转过去铺满；1 是顺时针转四分之一圈。
 * [push] 是手指推着画面走的距离，沿画面自己的上下方向；往下拉时略微缩小，像被拎起来。
 */
internal fun stagePose(inline: Rect, host: Size, value: Float, tilt: Float, push: Float): StagePose {
  val full = if (tilt == 0f) host else Size(host.height, host.width)
  val shrink = 1f - .16f * (push / (host.minDimension * .8f)).coerceIn(0f, 1f)
  val size = lerp(inline.size, full, value) * shrink
  val angle = 90f * tilt * value
  val radians = Math.toRadians(angle.toDouble())
  val center = Offset(motionLerp(inline.center.x, host.width / 2, value), motionLerp(inline.center.y, host.height / 2, value)) +
    Offset((-sin(radians) * push).toFloat(), (cos(radians) * push).toFloat())
  return StagePose(Rect(center - Offset(size.width / 2, size.height / 2), size), angle)
}

/** 手指推动画面：开头一比一，越推越沉。 */
internal fun pushed(finger: Float, room: Float): Float = finger / (1f + kotlin.math.abs(finger) / room.coerceAtLeast(1f))

/** 系统从 [from] 转到 [to]（Surface.ROTATION_x），画面相对机身要转的方向：1 顺时针，-1 逆时针。 */
internal fun turnBetween(from: Int, to: Int): Int = if (Math.floorMod(to - from, 4) == 3) -1 else 1

/** 横屏对应的系统角度：手机天生是竖的，不少平板天生是横的。 */
internal fun landscapeRotation(rotation: Int, portrait: Boolean, reverse: Boolean): Int {
  val naturallyWide = portrait == (rotation % 2 == 1)
  return (if (naturallyWide) 0 else 1) + if (reverse) 2 else 0
}

/** 传感器角度对应哪个屏幕方向才是正的；斜着拿不算。 */
internal fun uprightRotation(degrees: Int): Int? {
  if (degrees < 0) return null
  val quarter = Math.round(degrees / 90f)
  return if (kotlin.math.abs(degrees - quarter * 90) <= 20) Math.floorMod(-quarter, 4) else null
}

/** 手机拿在手里的样子。 */
internal enum class Posture { UPRIGHT, LEFT, RIGHT }

/** 从角度传感器认出手机横过来还是立起来；斜着的不算，刚打开时的样子也不算“转过来”。 */
internal class PostureWatch {
  private var last: Posture? = null

  fun moved(degrees: Int): Posture? {
    val now = when {
      degrees < 0 -> return null
      degrees <= 25 || degrees >= 335 -> Posture.UPRIGHT
      degrees in 245..295 -> Posture.LEFT
      degrees in 65..115 -> Posture.RIGHT
      else -> return null
    }
    val before = last
    last = now
    return now.takeIf { before != null && before != now }
  }
}
