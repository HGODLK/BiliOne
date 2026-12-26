package com.biliss.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 全应用唯一的放大镜：大小、颜色、离左边多远都一样，按钮长成输入框时它只是跟着平移。 */
@Composable
fun SearchLens(modifier: Modifier = Modifier, description: String? = "搜索") =
  Icon(Icons.Rounded.Search, description, modifier.padding(start = LensInset).size(LensSize), tint = MaterialTheme.colorScheme.onSurface)

private val LensSize = 23.dp
private val LensInset = (ControlSize.Normal - LensSize) / 2
internal val LensGap = 10.dp

/** 放大镜由外面自己放的输入框，字从放大镜右边开始。 */
fun Modifier.lensSpace() = padding(start = LensInset + LensSize + LensGap - 16.dp)

/** 还没展开的搜索框里那行字，和展开以后输入框的提示是同一个位置、同一个样子。 */
@Composable
fun SearchHint(text: String, modifier: Modifier = Modifier) = Box(modifier.padding(start = LensInset + LensSize + LensGap)) { Placeholder(text) }

@Composable
internal fun Placeholder(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
