package com.biliss.core.navigation

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.BiliBangumiApi
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverImage
import com.biliss.core.design.OverlayState
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 长按番剧影视卡片弹出的面板，和视频卡的那块长得一样。 */
fun OverlayState.bangumiPanel(route: Route.Bangumi, note: String, stack: PageStack<Route>) = panel(here()) { BangumiQuickPanel(this@bangumiPanel, route, note, stack) }

@Composable
private fun BangumiQuickPanel(overlay: OverlayState, route: Route.Bangumi, note: String, stack: PageStack<Route>) {
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboard.current
  var followed by remember { mutableStateOf(false) }
  LaunchedEffect(route) { followed = withContext(Dispatchers.IO) { BiliBangumiApi.getBangumiUserStatus(route.seasonId) }?.followed == true }
  Row(Modifier.padding(6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.size(72.dp, 96.dp).clip(RoundedCornerShape(Corner.Thumb))) { CoverImage(route.coverUrl, Modifier.matchParentSize()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(plainTitle(route.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
      if (note.isNotBlank()) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
  if (route.seasonId > 0) QuickRow(if (followed) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, if (followed) "取消追番" else "追番") {
    overlay.dismiss()
    if (stack.requireLogin()) scope.launch {
      val follow = !followed
      try {
        withContext(Dispatchers.IO) { BiliBangumiApi.setBangumiFollow(route.seasonId, follow) }
        overlay.toast(if (follow) "已追番" else "已取消追番")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        overlay.toast(e.userMessage("操作失败"))
      }
    }
  }
  QuickRow(Icons.Outlined.ContentCopy, "复制链接") {
    scope.launch {
      val id = if (route.seasonId > 0) "ss${route.seasonId}" else "ep${route.episodeId}"
      clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("番剧链接", "https://www.bilibili.com/bangumi/play/$id")))
      overlay.toast("已复制链接")
      overlay.dismiss()
    }
  }
}
