package com.biliss.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.biliss.core.design.SectionCard
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween

/** 一级分组：大标题，下面依次是若干张卡片。 */
@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
  Text(title, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold))
  content()
}

/** 二级分组：卡片上方一行小标题。 */
@Composable
internal fun SettingsGroup(title: String, content: @Composable () -> Unit) = Column {
  Text(title, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
  SettingsCard(content)
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) = SectionCard(content = content)

/** 用到才出现的设置项，展开收起搬自 MusicOne。 */
@Composable
internal fun SettingsReveal(visible: Boolean, content: @Composable () -> Unit) =
  AnimatedVisibility(visible, enter = expandVertically(motionTween(Pace.RESTORE)) + fadeIn(motionTween(Pace.REVEAL_FADE)) + slideInVertically(motionTween(Pace.RESTORE)) { -it / 5 },
    exit = shrinkVertically(motionTween(Pace.FIELD_OPEN)) + fadeOut(motionTween(Pace.MENU_FADE_OUT)) + slideOutVertically(motionTween(Pace.FIELD_OPEN)) { -it / 5 }) { Column { content() } }

/** 换一级：淡入淡出，同时横着错开十六分之一屏。 */
internal fun settingsStep(forward: Boolean): ContentTransform {
  val direction = if (forward) 1 else -1
  return ContentTransform(fadeIn(motionTween(Pace.STEP_IN)) + slideInHorizontally(motionTween(Pace.STEP_SLIDE)) { direction * it / 16 },
    fadeOut(motionTween(Pace.STEP_OUT)) + slideOutHorizontally(motionTween(Pace.STEP_SLIDE_OUT)) { -direction * it / 16 }, sizeTransform = null)
}
