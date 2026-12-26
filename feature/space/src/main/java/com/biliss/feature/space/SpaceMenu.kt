package com.biliss.feature.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.SlidingTabs
import com.biliss.core.design.glass
import com.biliss.core.navigation.PageBarHeight

internal enum class SpaceTab(val label: String, val icon: ImageVector) {
  VIDEOS("投稿", Icons.Rounded.VideoLibrary), DYNAMICS("动态", Icons.Rounded.DynamicFeed), COLLECTIONS("合集", Icons.Rounded.Subscriptions), BANGUMI("追番追剧", Icons.Rounded.Tv)
}

internal val MenuWidth = 216.dp
/** 返回键固定在左边 16dp，菜单往外让 10dp，正好把它包在里面。 */
internal val MenuInset = 6.dp

/** 宽屏左侧的一整块玻璃：上面留给返回键，下面是几类内容，选中块上下滑动。 */
@Composable
internal fun SpaceMenu(position: () -> Float, onSelect: (Int) -> Unit, frame: SpaceFrame, bottom: Dp, modifier: Modifier) {
  Column(modifier.padding(start = MenuInset, top = frame.top + 2.dp, bottom = bottom).width(MenuWidth).fillMaxHeight()
    .glass(RoundedCornerShape(Corner.Panel), GlassTone.BAR).padding(horizontal = 10.dp), Arrangement.spacedBy(Gap.S)) {
    Spacer(Modifier.height(PageBarHeight - 4.dp))
    SlidingTabs(SpaceTab.entries.size, position, onSelect, vertical = true, corner = Corner.Card, inset = 0.dp, tone = null, describe = { SpaceTab.entries[it].label }) { index, active ->
      val tint = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)
      Row(Modifier.width(MenuWidth - 20.dp).height(ControlSize.Normal).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(SpaceTab.entries[index].icon, null, Modifier.size(IconSize.Normal), tint)
        Text(SpaceTab.entries[index].label, color = tint, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
      }
    }
  }
}

/** 窄屏：头图下面一条玻璃标签，滑到顶停住。 */
@Composable
internal fun SpaceTabBar(position: () -> Float, onSelect: (Int) -> Unit) = GlassTabs(SpaceTab.entries.map { it.label }, position, onSelect)
