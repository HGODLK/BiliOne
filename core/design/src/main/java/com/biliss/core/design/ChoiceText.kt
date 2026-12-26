package com.biliss.core.design

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** 二级筛选只用文字轻重区分，避免两排胶囊叠在一起。 */
@Composable
fun ChoiceText(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Text(text, modifier.pressable(role = Role.Tab, onClick = onClick).padding(vertical = 4.dp),
    color = if (selected) colors.onSurface else colors.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.titleSmall,
    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
}
