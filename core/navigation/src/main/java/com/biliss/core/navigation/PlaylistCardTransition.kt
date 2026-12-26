package com.biliss.core.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.restoreMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 点开卡片之前，卡片上除封面以外的字和遮罩先淡掉，再压入页面；封面飞回来落稳，字才慢慢显出。
 * 新页面第一次排版最重的那几帧，屏幕上没有东西在动。
 *
 * 参考 MusicOne PlaylistCardTransition.kt 15-73 行。
 * 改动：MusicOne 同时只开一张歌单，我们能一层层叠上去，所以按来源分别记；播放封面同步那部分用不上。
 */
@Stable
class PlaylistCardTransition internal constructor(private val scope: CoroutineScope, private val opened: (String) -> Boolean) {
  /** 不在里面的就是照常显示。 */
  private val opacity = mutableStateMapOf<String, Animatable<Float, AnimationVector1D>>()
  /** 登记过字的卡片，点开前先等它们淡掉。 */
  internal val worded = HashMap<String, Int>()
  /** 字正在淡掉，页面还没压进来；这时的连点不算。 */
  internal var busy = false
    private set
  /** 本来就占满整屏的来源：封面一起飞就把周围全盖住，所以周围的东西跟着它的字先淡掉、后显出。 */
  val filling = HashSet<String>()

  /** [sourceKey] 那张卡片上的字此刻的透明度。 */
  fun alphaFor(sourceKey: String): Float = opacity[sourceKey]?.value ?: 1f

  /** 占满整屏的来源周围那些东西此刻的透明度。 */
  fun around(): Float = opacity.entries.minOfOrNull { (key, words) -> if (key in filling) words.value else 1f } ?: 1f

  internal fun open(sourceKey: String, navigate: () -> Unit) {
    busy = true
    scope.launch {
      try {
        prepare(sourceKey)
      } finally {
        busy = false
      }
      navigate()
    }
  }

  internal suspend fun prepare(sourceKey: String) {
    val words = opacity.getOrPut(sourceKey) { Animatable(1f) }
    words.animateTo(0f, motionTween(Pace.HUSH))
  }

  internal fun restore(sourceKey: String) {
    val words = opacity[sourceKey] ?: return
    if (opened(sourceKey)) return
    scope.launch {
      // 飞回就位后缓缓恢复，不沿用位移那条前段较快的曲线。
      words.animateTo(1f, restoreMotion())
      if (opacity[sourceKey] === words) opacity.remove(sourceKey)
    }
  }
}
