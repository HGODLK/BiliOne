package com.biliss.feature.space

import com.biliss.core.navigation.LocalPageFrame
import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.biliss.core.bili.OfficialVerification
import com.biliss.core.bili.SpaceProfile
import com.biliss.core.design.Avatar
import com.biliss.core.design.AvatarSize
import com.biliss.core.design.CardColors
import com.biliss.core.design.CollapseState
import com.biliss.core.design.ControlSize
import com.biliss.core.design.CoverImage
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IdentityLine
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.UnfoldText
import com.biliss.core.design.VipMark
import com.biliss.core.design.anchored
import com.biliss.core.design.cardPress
import com.biliss.core.design.cardSurface
import com.biliss.core.design.formatCount
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.motion.motionSmooth
import com.biliss.core.motion.pageReveal
import com.biliss.core.navigation.PageBarHeight
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.SharedArtworkState
import com.biliss.core.navigation.pageSource
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.sharedArtworkTarget
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** 页面各部分的位置。头图、资料、头像和列表都从这里取，滚动时才对得齐。 */
@Immutable
internal data class SpaceFrame(
  val wide: Boolean,
  /** 状态栏高度。 */
  val top: Dp,
  /** 资料和列表的左边；宽屏时让开左侧菜单。 */
  val start: Dp,
  val end: Dp,
  val banner: Dp,
  val avatar: Dp,
  /** 收起后玻璃条的左边。 */
  val bar: Dp,
) {
  val barTop: Dp get() = top + (PageBarHeight - ControlSize.Normal) / 2
}

internal fun spaceFrame(wide: Boolean, top: Dp) =
  if (wide) SpaceFrame(true, top, MenuInset + MenuWidth + 28.dp, 28.dp, top + 216.dp, AvatarSize.Profile, MenuInset + MenuWidth + 12.dp)
  else SpaceFrame(false, top, 18.dp, 18.dp, top + 150.dp, 84.dp, 16.dp + ControlSize.Normal + 10.dp)

/** 空间头图：铺到屏幕上沿和两边，上滑时跟着走并淡掉。图到之前只垫一种底色，到了随 [arrived] 淡进来；没有头图就用头像的颜色。 */
@Composable
internal fun SpaceBanner(url: String, face: CardColors, frame: SpaceFrame, collapse: CollapseState, arrived: () -> Float, onImage: () -> Unit) {
  // 参考 MusicOne EntityPageGlass.kt 31–72 行。菜单展开期间让玻璃透出来，头图随资料接手。
  Box(Modifier.fillMaxWidth().height(frame.banner).graphicsLayer { translationY = -collapse.offset; alpha = 1f - collapse.fraction * collapse.fraction }) {
    Box(Modifier.fillMaxSize().pageReveal(arrived).background(MaterialTheme.colorScheme.surfaceContainer).then(if (url.isBlank()) Modifier.cardSurface(face, RectangleShape) else Modifier)) {
      if (url.isNotBlank()) CoverImage(url, Modifier.fillMaxSize(), 1600, 400, crop = false, background = false, onImage = { onImage() })
    }
  }
}

/** 头图下面的资料，跟着上滑离开；头像和名字不在这里，由 [SpaceIdentity] 带进玻璃条。 */
@Composable
internal fun SpaceProfileInfo(route: Route.Space, state: SpaceState, model: SpaceViewModel, frame: SpaceFrame, collapse: CollapseState, arrived: () -> Float, modifier: Modifier) {
  val profile = state.profile
  val colors = MaterialTheme.colorScheme
  Column(modifier.graphicsLayer { translationY = -collapse.offset; alpha = (1f - collapse.fraction * 1.5f).coerceIn(0f, 1f) * arrived() }
    .scrollable(rememberScrollableState { 0f }, Orientation.Vertical)
    .fillMaxWidth().padding(top = frame.banner, start = frame.start, end = frame.end, bottom = Gap.L), Arrangement.spacedBy(10.dp)) {
    Box(Modifier.fillMaxWidth().height(frame.avatar / 2 + 6.dp)) {
      if (frame.wide && profile != null && !model.mine) SpaceActions(profile, model, Modifier.align(Alignment.CenterEnd).padding(top = 10.dp))
    }
    if (profile == null) {
      // 数字、签名和按钮的位置先留出来，资料到了下面不会往下跳。
      Box(Modifier.height(if (frame.wide || model.mine) 74.dp else 128.dp)) {
        state.error?.let { Text("$it，点按重试", Modifier.pressable(onClick = model::load), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
      }
      return@Column
    }
    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
      Count(profile.followingCount, "关注")
      Count(profile.followerCount, "粉丝")
      if (profile.likeCount > 0) Count(profile.likeCount, "获赞")
    }
    Signature(route, profile, frame.wide)
    if (!frame.wide && !model.mine) SpaceActions(profile, model, Modifier.fillMaxWidth(), fill = true)
  }
}

@Composable
private fun Count(value: Long, label: String) = Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
  Text(formatCount(value), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  Text(label, Modifier.alignByBaseline(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

/** 认证说明、签名、UID 和 IP 属地；签名平时一行，点一下原地展开，长按复制 UID。 */
@Composable
private fun Signature(route: Route.Space, profile: SpaceProfile, wide: Boolean) {
  val colors = MaterialTheme.colorScheme
  val clipboard = LocalClipboard.current
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  var open by rememberSaveable(route.mid) { mutableStateOf(false) }
  Column(Modifier.cardPress({ open = !open }, {
    scope.launch {
      clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("UID", profile.mid.toString())))
      overlay.toast("已复制 UID")
    }
  }), Arrangement.spacedBy(5.dp)) {
    if (profile.officialVerification.verified) UnfoldText(profile.officialVerification.description, open, 1, MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
    if (profile.signature.isNotBlank()) UnfoldText(profile.signature, open, 1, MaterialTheme.typography.bodyMedium, color = colors.onSurface.copy(alpha = .82f))
    Row(horizontalArrangement = Arrangement.spacedBy(Gap.S), verticalAlignment = Alignment.CenterVertically) {
      // 窄屏的名字那一行要留给名字，大会员标挪到这里。
      if (!wide) VipMark(profile.vipActive, profile.vipLabel, profile.vipIconUrl)
      Text(listOf("UID ${profile.mid}", profile.ipLocation).filter(String::isNotBlank).joinToString("  ·  "), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Composable
private fun SpaceActions(profile: SpaceProfile, model: SpaceViewModel, modifier: Modifier, fill: Boolean = false) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val colors = MaterialTheme.colorScheme
  val chat = rememberSourceKey("space-chat", profile.mid.toString())
  @Composable
  fun Label(text: String, color: Color, place: Modifier) = Box(place.height(44.dp).widthIn(min = 104.dp).padding(horizontal = Gap.L), contentAlignment = Alignment.Center) {
    Text(text, color = color, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
  }
  Row(modifier, Arrangement.spacedBy(10.dp)) {
    val cell = if (fill) Modifier.weight(1f) else Modifier
    Label(if (profile.followed) "已关注" else "关注", if (profile.followed) colors.onSurface else colors.surface, cell.anchored { at ->
      when {
        !stack.requireLogin() -> Unit
        !profile.followed -> scope.attempt(overlay) { model.toggleFollow() }
        else -> scope.attempt(overlay) {
          val groups = model.groups()
          overlay.menu(null, at, groups.map { group -> MenuOption("移到 ${group.name}") { scope.attempt(overlay) { model.moveTo(group); overlay.toast("已移到 ${group.name}") } } } +
            MenuOption("取消关注", destructive = true) { scope.attempt(overlay) { model.toggleFollow() } })
        }
      }
    }.then(if (profile.followed) Modifier.glass(CircleShape, GlassTone.BAR) else Modifier.background(colors.onSurface, CircleShape)))
    Label("私信", colors.onSurface, cell.pressable { if (stack.requireLogin()) stack.open(Route.Chat(profile.mid, profile.name, profile.face), chat) }.glass(CircleShape, GlassTone.BAR))
  }
}

/**
 * 头像、名字和收起后的玻璃条，一直压在页面内容上面。
 * 上滑时头像和名字自己缩着走进玻璃条，不是一份淡出、另一份淡入。
 * 只改位移和缩放，不重新排版。
 */
@Composable
internal fun SpaceIdentity(route: Route.Space, state: SpaceState, face: String, colors: CardColors, frame: SpaceFrame, collapse: CollapseState, flight: SharedArtworkState, landed: Boolean, arrived: () -> Float) {
  val profile = state.profile
  val density = LocalDensity.current
  var name by remember { mutableStateOf(IntSize.Zero) }
  val small = 34.dp
  val shrink = small / frame.avatar
  val textShrink = .74f
  val transition = LocalPageFrame.current?.motion
  val pad = (ControlSize.Normal - small) / 2
  val raised by remember(collapse) { derivedStateOf { collapse.fraction > .6f } }
  // 点“私信”时头像飞到聊天页顶上，它就是那一页的来处。
  val chat = rememberSourceKey("space-chat", (profile?.mid ?: route.mid).toString())
  Box(Modifier.fillMaxWidth().height(frame.banner + frame.avatar)) {
    if (raised) Box(Modifier.offset(frame.bar, frame.barTop).graphicsLayer { alpha = ((collapse.fraction - .62f) / .38f).coerceIn(0f, 1f) }
      .size(with(density) { (name.width * textShrink).toDp() } + small + pad + 9.dp + 16.dp, ControlSize.Normal).glass(CircleShape, GlassTone.BAR))
    Box(Modifier.graphicsLayer {
      val t = motionSmooth(collapse.fraction)
      transformOrigin = TransformOrigin(0f, 0f)
      translationX = lerp(frame.start.toPx(), (frame.bar + pad).toPx(), t)
      translationY = lerp((frame.banner - frame.avatar / 2).toPx(), (frame.barTop + pad).toPx(), t)
      scaleX = lerp(1f, shrink, t)
      scaleY = scaleX
    }) {
      val radius = with(density) { (frame.avatar / 2).toPx() }
      Box(Modifier.sharedArtworkTarget(flight, radius).pageSource(chat, radius)) {
        Avatar(face, frame.avatar, Modifier, colors::feed)
        if (landed) CoverImage(face, Modifier.size(frame.avatar).clip(CircleShape), 420, 420, background = false)
      }
    }
    IdentityLine(profile?.name ?: route.name, Modifier.graphicsLayer {
      val t = motionSmooth(collapse.fraction)
      transformOrigin = TransformOrigin(0f, 0f)
      translationX = lerp((frame.start + frame.avatar + 14.dp).toPx(), (frame.bar + pad + small + 9.dp).toPx(), t)
      translationY = lerp((frame.banner + 9.dp).toPx(), frame.barTop.toPx() + (ControlSize.Normal.toPx() - name.height * textShrink) / 2f, t)
      scaleX = lerp(1f, textShrink, t)
      scaleY = scaleX
    }.widthIn(max = if (frame.wide) 460.dp else 250.dp).onSizeChanged { name = it },
      nameModifier = Modifier.pagePart(CardPart.NAME, (if (frame.wide) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall).fontSize),
      nameProgress = if (route.vip == true || transition == null) null else { { transition.value } },
      marks = Modifier.pageReveal(arrived),
      vip = profile?.vipActive ?: route.vip ?: false, vipLabel = profile?.vipLabel.orEmpty(), vipIcon = profile?.vipIconUrl.orEmpty(), showVipMark = frame.wide,
      level = profile?.level, sex = profile?.sex.orEmpty(), verification = profile?.officialVerification ?: OfficialVerification(),
      style = if (frame.wide) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall)
  }
}
