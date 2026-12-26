package com.biliss.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Female
import androidx.compose.material.icons.rounded.Male
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.biliss.core.bili.OfficialVerification
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween

/** B 站粉：大会员昵称、点赞这类平台固有的颜色，不跟主题走。 */
val BiliPink = Color(0xFFFB7299)
val CoinGold = Color(0xFFF2B33D)
private val PersonalGold = Color(0xFFFFB23F)
private val OrganisationBlue = Color(0xFF4E9FFF)

/** 认证闪电：个人黄、机构蓝。 */
@Composable
fun VerifiedMark(verification: OfficialVerification, modifier: Modifier = Modifier, size: Dp = IconSize.Inline + 2.dp) {
  if (!verification.verified) return
  val personal = verification.type == 0
  Icon(Icons.Rounded.Bolt, verification.description.ifBlank { if (personal) "个人认证" else "机构认证" }, modifier.size(size),
    tint = if (personal) PersonalGold else OrganisationBlue)
}

/** B 站自己的彩色等级图标；图还没到时先用同色的字占住同样的位置。 */
@Composable
fun LevelMark(level: Int, modifier: Modifier = Modifier, height: Dp = 16.dp) {
  val shown = level.coerceIn(0, 6)
  val context = LocalContext.current
  var loaded by remember(shown) { mutableStateOf(false) }
  // 原图是正方形，字样只占中间三分之一高，靠左；6 级带闪电，更宽。按字样的大小占位，多出的透明边不算。
  val square = height * 2.3f
  Box(modifier.size(square * if (shown == 6) .97f else .72f, height), contentAlignment = Alignment.CenterStart) {
    if (!loaded) Text("LV$shown", color = LevelColors[shown], style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    AsyncImage(remember(shown) {
      ImageRequest.Builder(context).data("$LevelImages/level_${if (shown == 6) "h" else "$shown"}.svg").allowHardware(false).size(160, 160).build()
    }, "等级 $level", Modifier.wrapContentSize(Alignment.CenterStart, unbounded = true).size(square), contentScale = ContentScale.Fit, onSuccess = { loaded = true })
  }
}

private const val LevelImages = "https://i0.hdslb.com/bfs/seed/jinkela/short/webui/user-profile/img"
private val LevelColors = listOf(0xFFA9AEB4, 0xFFA9AEB4, 0xFF6BBF7E, 0xFF55B4DD, 0xFFF09A56, 0xFFEE672A, 0xFFF04C49).map { Color(it) }

/** 大会员图标；取不到图才用粉色字。 */
@Composable
fun VipMark(active: Boolean, label: String, iconUrl: String = "", modifier: Modifier = Modifier, height: Dp = 18.dp) {
  if (!active) return
  var failed by remember(iconUrl) { mutableStateOf(iconUrl.isBlank()) }
  if (failed) Tag(label.ifBlank { "大会员" }, BiliPink, modifier)
  else AsyncImage(iconUrl, label.ifBlank { "大会员" }, modifier.height(height), contentScale = ContentScale.Fit, onError = { failed = true })
}

/** 性别；保密时不占位置。 */
@Composable
fun GenderMark(sex: String, modifier: Modifier = Modifier, size: Dp = IconSize.Small) {
  val male = when (sex) { "男" -> true; "女" -> false; else -> return }
  Icon(if (male) Icons.Rounded.Male else Icons.Rounded.Female, if (male) "男" else "女", modifier.size(size), tint = if (male) OrganisationBlue else BiliPink)
}

/** 名字和跟在后面的身份标。评论、用户列表、个人空间都用这一个，顺序固定：认证、名字、性别、等级、大会员、其他。 */
@Composable
fun IdentityLine(
  name: String,
  modifier: Modifier = Modifier,
  nameModifier: Modifier = Modifier,
  vip: Boolean = false,
  vipLabel: String = "",
  vipIcon: String = "",
  showVipMark: Boolean = false,
  level: Int? = null,
  sex: String = "",
  verification: OfficialVerification = OfficialVerification(),
  style: TextStyle = MaterialTheme.typography.titleSmall,
  color: Color = MaterialTheme.colorScheme.onSurface,
  /** 给了就把认证标也排到名字后面，和其他标记一起晚到：先来的名字不会被顶开。 */
  marks: Modifier? = null,
  nameProgress: (() -> Float)? = null,
  extra: @Composable RowScope.() -> Unit = {},
) {
  // 是不是大会员晚一步才知道，颜色慢慢变过去。
  val ink = animateColorAsState(if (vip) BiliPink else color, motionTween(Pace.ENTRANCE), label = "name")
  Row(modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
    if (marks == null) VerifiedMark(verification)
    val nameColor = nameProgress?.let { androidx.compose.ui.graphics.lerp(color, ink.value, it().coerceIn(0f, 1f)) } ?: ink.value
    Text(name, nameModifier.weight(1f, fill = false), color = nameColor, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Row(marks ?: Modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
      if (marks != null) VerifiedMark(verification)
      GenderMark(sex)
      level?.let { LevelMark(it) }
      if (showVipMark) VipMark(vip, vipLabel, vipIcon)
    }
    extra()
  }
}

@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier, solid: Boolean = false) {
  Text(text, modifier.background(if (solid) color.copy(alpha = .6f) else color.copy(alpha = .14f), RoundedCornerShape(Corner.Tag))
    .padding(horizontal = 5.dp, vertical = 1.dp), color = if (solid) Color.White else color, maxLines = 1,
    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}
