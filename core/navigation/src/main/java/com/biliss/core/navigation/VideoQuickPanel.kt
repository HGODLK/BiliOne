package com.biliss.core.navigation

import androidx.compose.runtime.remember
import com.biliss.core.design.menuArtwork
import com.biliss.core.motion.MotionPhase
import com.biliss.core.design.CardPart
import com.biliss.core.navigation.cardAnchors
import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.MenuOption
import com.biliss.core.design.OverlayState
import com.biliss.core.design.pressable
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** 长按视频卡片弹出的快捷操作。[onDismissCard] 和 [onHideUploader] 只在推荐页提供。 */
fun OverlayState.videoPanel(card: FeedCard, stack: PageStack<Route>, onDismissCard: (() -> Unit)? = null, extra: List<MenuOption> = emptyList(),
  onHideUploader: (() -> Unit)? = null) =
  panel(here(), stack.top?.scene ?: stack.rootScene) { VideoQuickPanel(this@videoPanel, card, stack, onDismissCard, extra, onHideUploader) }

@Composable
private fun VideoQuickPanel(overlay: OverlayState, card: FeedCard, stack: PageStack<Route>, onDismissCard: (() -> Unit)?, extra: List<MenuOption>,
  onHideUploader: (() -> Unit)?) {
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboard.current
  val later = stack.watchLaterAction(card.aid, overlay)
  QuickRow(Icons.Outlined.WatchLater, later.first, later.second)
  if (card.uploaderMid > 0) {
    val key = remember { "panel/" + java.util.UUID.randomUUID() }
    val corner = with(LocalDensity.current) { com.biliss.core.design.PanelCorner.toPx() }
    val anchors = cardAnchors(key, AvatarSize.Card / 2)
    QuickRow({ Avatar(card.uploaderFace, AvatarSize.Card, Modifier.menuArtwork().then(anchors.cover)) }, card.uploaderName,
      Modifier.menuArtwork().then(anchors.part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize))) {
      scope.launch {
        val previous = stack.top
        val source = overlay.retainMenu() ?: return@launch
        stack.open(Route.Space(card.uploaderMid, card.uploaderName, card.uploaderFace), key)
        val next = stack.top
        if (next == null || next === previous) source.finish(true)
        else {
          source.preparing = { next.motion.phase == MotionPhase.PREPARING }
          next.menuCorner = corner
          next.menu = source
        }
      }
    }
  }
  if (card.bvid.isNotBlank()) QuickRow(Icons.Outlined.ContentCopy, "复制链接") {
    scope.launch {
      clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("视频链接", Route.Video(card).url)))
      overlay.toast("已复制链接")
      overlay.dismiss()
    }
  }
  extra.forEach { option ->
    QuickRow(option.icon ?: Icons.Outlined.MoreHoriz, option.label) {
      overlay.dismiss()
      option.onSelect()
    }
  }
  onDismissCard?.let {
    QuickRow(Icons.Outlined.ThumbDown, "不感兴趣") {
      overlay.dismiss()
      it()
    }
  }
  if (onHideUploader != null && card.uploaderMid > 0) QuickRow(Icons.Outlined.PersonOff, "不想看此 UP 主") {
    overlay.dismiss()
    onHideUploader()
  }
}

@Composable
internal fun QuickRow(icon: ImageVector, label: String, onClick: () -> Unit) =
  QuickRow({ Icon(icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }, label, onClick = onClick)

@Composable
private fun QuickRow(mark: @Composable () -> Unit, label: String, name: Modifier? = null, onClick: () -> Unit) {
  Row(Modifier.fillMaxWidth().pressable(pressedScale = .98f, onClick = onClick).padding(horizontal = 10.dp, vertical = 13.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.size(AvatarSize.Card), contentAlignment = Alignment.Center) { mark() }
    if (name == null) Text(label, style = MaterialTheme.typography.titleSmall)
    else Row {
      Text(label, Modifier.weight(1f, false).then(name), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(" 的空间", style = MaterialTheme.typography.titleSmall)
    }
  }
}
