package com.biliss.core.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween

/** 图标变化时新旧交叠淡换，不弹跳，播放/暂停、点赞、导航选中都用它。 */
@Composable
fun SwapIcon(icon: ImageVector, description: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
  AnimatedContent(icon, modifier, contentAlignment = Alignment.Center, transitionSpec = {
    (fadeIn(motionTween(Pace.TOUCH)) + scaleIn(motionTween(Pace.TOUCH), .82f)) togetherWith
      (fadeOut(motionTween(Pace.TOUCH)) + scaleOut(motionTween(Pace.TOUCH), .82f))
  }, label = "swapIcon") { shown -> Icon(shown, description, Modifier.graphicsLayer { }, tint = tint) }
}
