package com.biliss.feature.video

import com.biliss.core.navigation.watchLaterAction
import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import com.biliss.core.navigation.cardAnchors
import android.content.ClipData
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.bili.parseRichText
import com.biliss.core.bili.remainingVideoCoins
import com.biliss.core.design.ActionPill
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.Gap
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.Pill
import com.biliss.core.design.RichText
import com.biliss.core.design.SwitchRow
import com.biliss.core.design.Unfold
import com.biliss.core.design.UnfoldText
import com.biliss.core.design.anchored
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatPublished
import com.biliss.core.design.pressable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.appears
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.pageReveal
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** 由离线模块提供；为 null 时不显示缓存入口。 */
val LocalVideoDownload = staticCompositionLocalOf<((VideoInfo, VideoPage?) -> Unit)?> { null }

/** 画面右上角“更多”里的几项；资料没到时给空的，按钮先不出现。 */
@Composable
internal fun videoExtras(state: VideoUiState): List<MenuOption> {
  val info = state.info ?: return emptyList()
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val download = LocalVideoDownload.current
  return listOfNotNull(MenuOption("稍后再看", icon = Icons.Outlined.WatchLater, liveAction = { stack.watchLaterAction(info.aid, overlay) }) {},
    download?.let { MenuOption("缓存", icon = Icons.Rounded.Download) { it(info, state.page) } })
}

/** 标题最重，其次是作者，最后是操作；宽屏时操作条放在右侧，和作者并排。 */
@Composable
internal fun VideoHeader(state: VideoUiState, model: VideoViewModel, wide: Boolean) {
  val card = state.card
  val info = state.info
  var expanded by rememberSaveable(card.bvid) { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme
  // 播放量、点赞这些要等资料，位置早就留着。
  val arrived = rememberEntityDataEntrance(info != null)
  val title: @Composable (Modifier) -> Unit = { modifier ->
    Column(modifier.pressable(pressedScale = 1f) { expanded = !expanded }) {
      UnfoldText(info?.title ?: card.title, expanded, 2, MaterialTheme.typography.headlineSmall, Modifier.pagePart(CardPart.TITLE, MaterialTheme.typography.headlineSmall.fontSize))
      Text(
        listOfNotNull("${formatCount(info?.playCount ?: card.playCount)}播放", "${formatCount(info?.danmakuCount ?: card.danmakuCount)}弹幕",
          (info?.publishedAt ?: card.pubdate).takeIf { it > 0 }?.let { formatPublished(it) }, state.online?.let { "$it 人在看" }).joinToString("  ·  "),
        Modifier.padding(top = 7.dp).pageReveal(arrived), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      if (info != null) Unfold(expanded) {
        Column(Modifier.padding(top = 7.dp), Arrangement.spacedBy(7.dp)) {
          if (info.desc.isNotBlank()) RichText(remember(info.desc) { parseRichText(info.desc) }, style = MaterialTheme.typography.bodyMedium)
          CopyRow(info)
        }
      }
    }
  }
  Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
    title(Modifier.fillMaxWidth())
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(Gap.XL), verticalAlignment = Alignment.CenterVertically) {
      UploaderRow(state, model, Modifier.weight(1f))
      ActionBar(state, model, Modifier.pageReveal(arrived).width(360.dp))
    } else {
      UploaderRow(state, model, Modifier.fillMaxWidth())
      ActionBar(state, model, Modifier.pageReveal(arrived).fillMaxWidth())
    }
  }
}

@Composable
private fun UploaderRow(state: VideoUiState, model: VideoViewModel, modifier: Modifier) {
  val info = state.info
  val card = state.card
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val density = LocalDensity.current
  // 资料未到时先用卡片已有的信息，避免展开过程中跳动。
  val name = info?.uploaderName ?: card.uploaderName
  val face = info?.uploaderFace?.ifBlank { null } ?: card.uploaderFace
  val mid = info?.uploaderMid ?: card.uploaderMid
  val key = rememberSourceKey("uploader", mid.toString())
  val open = { if (mid > 0) stack.open(Route.Space(mid, name, face), key) }
  Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Avatar(face, AvatarSize.Row, Modifier.pagePart(CardPart.FACE).pressable(onClick = open).pageSource(key, with(density) { (AvatarSize.Row / 2).toPx() }))
    Text(name, Modifier.weight(1f).pagePart(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize).then(cardAnchors(key).part(CardPart.NAME, MaterialTheme.typography.titleSmall.fontSize)).pressable(onClick = open), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (info != null && info.uploaderMid != AccountCenter.mid) FollowButton(state.following == true, Modifier.appears()) {
      if (stack.requireLogin()) model.toggleFollow(overlay::toast)
    }
  }
}

@Composable
private fun FollowButton(following: Boolean, modifier: Modifier, onClick: () -> Unit) {
  ActionPill(if (following) "已关注" else "关注", !following, modifier.pressable(onClick = onClick).animateContentSize(motionTween(Pace.TOUCH)))
}

@Composable
private fun CopyRow(info: VideoInfo) {
  val clipboard = LocalClipboard.current
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  fun copy(label: String, text: String) {
    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
    overlay.toast("已复制$label")
  }
  Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
    Pill(info.bvid, false) { copy("BV 号", info.bvid) }
    Pill("复制链接", false) { copy("链接", "https://www.bilibili.com/video/${info.bvid}") }
  }
}

/** 一排操作：四等分直接放在页面上，平时是柔和的灰，做过的变粉。 */
@Composable
private fun ActionBar(state: VideoUiState, model: VideoViewModel, modifier: Modifier) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val info = state.info
  val done = state.engagement
  fun guarded(action: () -> Unit) {
    if (info != null && stack.requireLogin()) action()
  }
  Row(modifier) {
    val cell = Modifier.weight(1f)
    ActionCell(cell, info?.let { formatCount(it.likeCount) } ?: "点赞", done.liked, { guarded { model.toggleLike(overlay::toast) } }) { ThumbMark(done.liked, done.loaded, it) }
    ActionCell(cell, "不喜欢", done.disliked, { guarded { model.toggleDislike(overlay::toast) } }) { ThumbMark(done.disliked, done.loaded, it, down = true) }
    ActionCell(cell, info?.let { formatCount(it.coinCount) } ?: "投币", done.coins > 0, { at -> guarded { overlay.panel(at) { CoinPanel(info!!, done.coins, model) } } }) { CoinMark(done.coins, it) }
    ActionCell(cell, info?.let { formatCount(it.favoriteCount) } ?: "收藏", done.favorited, { at -> guarded { model.favorites.open(overlay::toast) { overlay.panel(at) { FavoritePanel(model) } } } }) { StarMark(done.favorited, done.loaded, it) }
  }
}

@Composable
private fun ActionCell(modifier: Modifier, text: String, active: Boolean, onClick: (Rect) -> Unit, icon: @Composable (Color) -> Unit) {
  val tint = markInk(active)
  Column(modifier.anchored(onClick).padding(vertical = 4.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
    icon(tint)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
  }
}

@Composable
private fun CoinPanel(info: VideoInfo, given: Int, model: VideoViewModel) {
  val overlay = LocalOverlay.current
  val left = remainingVideoCoins(info.copyright, given)
  var alsoLike by remember { mutableStateOf(true) }
  Text("投币", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  if (left == 0) {
    Text("这个视频已经投满啦", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    return
  }
  SwitchRow("同时点赞", alsoLike, { alsoLike = it })
  Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
    (1..left).forEach { count ->
      InkButton("$count 枚", {
        overlay.dismiss()
        model.coin(count, alsoLike, overlay::toast)
      }, Modifier.weight(1f))
    }
  }
}

@Composable
private fun FavoritePanel(model: VideoViewModel) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  Text("收藏到", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  model.favorites.folders.forEach { folder ->
    val on = folder.favorited
    Row(Modifier.fillMaxWidth().pressable(pressedScale = .98f) { model.favorites.toggle(folder.id, overlay::toast) }
      .padding(horizontal = 12.dp, vertical = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (on) "已选中" else "未选中",
        tint = if (on) colors.onSurface else colors.onSurfaceVariant)
      Column(Modifier.weight(1f)) {
        Text(folder.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${folder.mediaCount} 个内容${if (folder.isPublic) "" else " · 私密"}", color = colors.onSurfaceVariant,
          style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}
