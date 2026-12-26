package com.biliss.core.motion

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember

/** 提示用的慢呼吸，在 0 和 1 之间来回；减少动态效果时停在最亮处。 */
@Composable
fun rememberBreath(millis: Int): State<Float> =
  if (MotionPreferences.reduceMotion) remember { mutableFloatStateOf(1f) }
  else rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, infiniteRepeatable(tween(millis), RepeatMode.Reverse), label = "breath")
