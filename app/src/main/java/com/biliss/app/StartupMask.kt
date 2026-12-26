package com.biliss.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.delay

/** 启动画面：没到数据也有轮廓可看，字标只停一小会儿；自选的启动图多留一阵。 */
@Composable
fun StartupMask(ready: Boolean) {
  val settings = LocalAppSettings.current
  var waited by rememberSaveable { mutableStateOf(false) }
  var gone by rememberSaveable { mutableStateOf(false) }
  if (gone) return
  LaunchedEffect(Unit) {
    delay(if (settings.startupMaskUri.isBlank()) 350 else 2_500)
    waited = true
  }
  val open by animateFloatAsState(if (ready || waited) 1f else 0f, motionTween(Pace.PAGE, 80), finishedListener = { gone = true }, label = "startup")
  val colors = MaterialTheme.colorScheme
  Box(Modifier.fillMaxSize().graphicsLayer {
    alpha = 1f - open
    scaleX = 1f + .06f * open
    scaleY = scaleX
  }.background(colors.background).consumeAll(), contentAlignment = Alignment.Center) {
    if (settings.startupMaskUri.isNotBlank()) AsyncImage(settings.startupMaskUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Text("BiliOne", color = colors.primary, style = MaterialTheme.typography.headlineMedium)
  }
}

private fun Modifier.consumeAll() = pointerInput(Unit) {
  awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
}
