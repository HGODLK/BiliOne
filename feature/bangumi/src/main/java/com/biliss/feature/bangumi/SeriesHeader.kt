package com.biliss.feature.bangumi

import com.biliss.core.design.CardPart
import com.biliss.core.navigation.pagePart
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.CoverImage
import com.biliss.core.design.GlassTone
import com.biliss.core.design.IconSize
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.PosterHeight
import com.biliss.core.design.PosterWidth
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.Unfold
import com.biliss.core.design.formatCount
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.plainTitle
import com.biliss.core.navigation.requireLogin
import com.biliss.core.navigation.requireStack
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * 横屏播放器下面那一块：左边海报，右边片名、评分、两行简介和操作。
 * 点海报或简介，海报原地放大，简介往下展开成完整信息，再点或按返回原路缩回。
 * 右边的字始终按展开后的宽度排好，途中只挪位置和裁剪，不重新断行。
 */
@Composable
internal fun SeriesSpread(scope: BangumiBodyScope) {
  val season = scope.state.season
  var open by rememberSaveable(season?.seasonId) { mutableStateOf(false) }
  val shown = remember(season?.seasonId) { Animatable(if (open) 1f else 0f) }
  LaunchedEffect(open) { shown.animateTo(if (open) 1f else 0f, motionTween()) }
  if (open) BackHandler { open = false }
  val toggle = Modifier.pressable(pressedScale = 1f) { if (season != null) open = !open }
  Layout(contents = listOf(
    { Poster(scope.posterUrl(), toggle) },
    { SeriesTitle(scope, large = true) },
    { SummaryText(season, 2, toggle) },
    { Column(toggle, Arrangement.spacedBy(14.dp)) { SummaryText(season, Int.MAX_VALUE); season?.let { Facts(it) } } },
    { SeriesActions(scope, Modifier) },
  ), modifier = Modifier.fillMaxWidth().clipToBounds()) { (posters, titles, shorts, fulls, buttons), constraints ->
    val gap = 26.dp.roundToPx()
    val small = 136.dp.roundToPx()
    val large = 232.dp.roundToPx()
    val room = constraints.maxWidth - large - gap
    val text = Constraints(maxWidth = room.coerceAtLeast(0))
    // 海报按大尺寸画好，小的时候只是缩小。
    val poster = posters.first().measure(Constraints.fixed(large, large * 4 / 3))
    val title = titles.first().measure(text)
    val short = shorts.first().measure(text)
    val full = fulls.first().measure(text)
    val button = buttons.first().measure(text)
    val t = shown.value
    val space = 14.dp.roundToPx()
    val summary = lerp(short.height, full.height, t)
    val scale = lerp(small.toFloat() / large, 1f, t)
    val height = maxOf((poster.height * scale).toInt(), title.height + space + summary + space + button.height)
    layout(constraints.maxWidth, height) {
      poster.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
      val x = lerp(small, large, t) + gap
      title.place(x, 0)
      val y = title.height + space
      // 收起时是带省略号的两行；一动就换成全文，前两行重合，看不出换过。
      if (t <= 0f) short.place(x, y)
      else full.placeWithLayer(x, y) { clip = true; shape = TopClip(summary.toFloat()) }
      button.place(x, y + summary + space)
    }
  }
}

/** 竖屏的片名那一块，简介单独在下面。 */
@Composable
internal fun SeriesHead(scope: BangumiBodyScope) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
  Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Poster(scope.posterUrl(), Modifier.width(96.dp).aspectRatio(3f / 4f))
    SeriesTitle(scope, large = false, Modifier.weight(1f))
  }
  SeriesActions(scope, Modifier.fillMaxWidth(), fill = true)
}

/** 从集数卡进来时带的是横版封面，海报要等资料到了再换。 */
private fun BangumiBodyScope.posterUrl() = state.season?.coverUrl?.ifBlank { null } ?: route.coverUrl

@Composable
private fun Poster(url: String, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(Corner.Card))) { CoverImage(url, Modifier.matchParentSize(), PosterWidth, PosterHeight, crop = false) }

@Composable
private fun SeriesTitle(scope: BangumiBodyScope, large: Boolean, modifier: Modifier = Modifier) {
  val season = scope.state.season
  val colors = MaterialTheme.colorScheme
  val style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
  Column(modifier, Arrangement.spacedBy(if (large) 8.dp else 6.dp)) {
    Text(season?.title ?: plainTitle(scope.route.title), Modifier.pagePart(CardPart.TITLE, style.fontSize), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        season?.rating?.let { Text("%.1f".format(it), color = colors.primary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black) }
        Text(season?.takeIf { it.ratingCount > 0 }?.let { "${formatCount(it.ratingCount)}人评分" } ?: if (season == null) "" else "暂无评分", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      }
      Text(season?.let { (listOf(it.typeName) + it.areas + it.styles.take(3)).filter(String::isNotBlank).joinToString("  ·  ") }.orEmpty(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(season?.let { it.updateText.ifBlank { it.publishText } }.orEmpty(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun SummaryText(season: BangumiSeason?, lines: Int, modifier: Modifier = Modifier) =
  Text(season?.evaluate.orEmpty().ifBlank { if (season == null) "" else "暂无简介" }, modifier, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium,
    minLines = if (lines == 2) 2 else 1, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** 简介以外的完整信息，没有的项不占位置。 */
@Composable
private fun Facts(season: BangumiSeason) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
  val colors = MaterialTheme.colorScheme
  @Composable fun Fact(name: String, value: String) {
    if (value.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Text(name, Modifier.width(36.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
    }
  }
  Fact("数据", listOf("${formatCount(season.viewCount)}播放", "${formatCount(season.danmakuCount)}弹幕", "${formatCount(season.followCount)}人在追").joinToString("  ·  "))
  Fact("风格", season.styles.joinToString("  "))
  Fact("开播", season.publishText)
  Fact("更新", season.updateText)
  Fact("演员", season.actors)
  Fact("制作", season.staff)
}

/** 竖屏的简介，点开原地展开成完整信息。 */
@Composable
internal fun About(season: BangumiSeason, modifier: Modifier) {
  var open by rememberSaveable(season.seasonId) { mutableStateOf(false) }
  if (open) BackHandler { open = false }
  Column(modifier.pressable(pressedScale = 1f) { open = !open }, Arrangement.spacedBy(12.dp)) {
    Text("简介", style = MaterialTheme.typography.titleLarge)
    Unfold(open, short = { SummaryText(season, 3) }) {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryText(season, Int.MAX_VALUE)
        Facts(season)
      }
    }
  }
}

/** 画面右上角“更多”里的几项。 */
@Composable
internal fun bangumiExtras(season: BangumiSeason?, episode: BangumiEpisode?): List<MenuOption> {
  val download = LocalBangumiDownload.current
  if (season == null || download == null) return emptyList()
  return listOf(MenuOption("缓存", icon = Icons.Rounded.Download) { download(season, episode) })
}

/** 追番、短评并成一条玻璃。 */
@Composable
private fun SeriesActions(scope: BangumiBodyScope, modifier: Modifier, fill: Boolean = false) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val season = scope.state.season
  val colors = MaterialTheme.colorScheme
  // 番剧类叫追番，影视叫追剧。
  val verb = if (season == null || season.seasonType == 1 || season.seasonType == 4) "追番" else "追剧"
  Row(modifier.height(ControlSize.Normal).glass(CircleShape, GlassTone.BAR), verticalAlignment = Alignment.CenterVertically) {
    @Composable fun Action(icon: ImageVector, text: String, label: String, tint: Color, onClick: () -> Unit) =
      Row((if (fill) Modifier.weight(1f) else Modifier).height(ControlSize.Normal).pressable(onClick = onClick).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        SwapIcon(icon, label, Modifier.size(IconSize.Normal), tint)
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
      }
    val followed = season?.followed == true
    Action(if (followed) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (followed) "已$verb" else verb, verb, if (followed) colors.primary else colors.onSurface) {
      if (season != null && stack.requireLogin()) scope.model.toggleFollow(overlay::toast)
    }
    val rated = season?.userRatingScore != null
    Action(if (rated) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (rated) "评过了" else "短评", "写短评", if (rated) colors.primary else colors.onSurface) {
      if (season != null && season.mediaId > 0 && stack.requireLogin()) overlay.panel(overlay.here()) { ReviewPanel(season, scope.model) }
    }
  }
}

/** 一到五颗星加一句话，对应服务端的 2 到 10 分。 */
@Composable
private fun ReviewPanel(season: BangumiSeason, model: BangumiViewModel) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  var stars by remember { mutableIntStateOf((season.userRatingScore ?: 0) / 2) }
  var text by remember { mutableStateOf("") }
  Text("给《${season.title}》打分", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  if (season.ratingCount > 0) Text("${season.rating ?: 0.0} 分 · ${formatCount(season.ratingCount)}人评过", Modifier.padding(horizontal = 12.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
  Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.Center) {
    (1..5).forEach { star ->
      SwapIcon(if (star <= stars) Icons.Rounded.Star else Icons.Rounded.StarBorder, "$star 星", Modifier.pressable { stars = star }.padding(6.dp).size(34.dp),
        if (star <= stars) colors.primary else colors.onSurfaceVariant)
    }
  }
  InputField(text, { text = it.take(100) }, "说说看法，可以不填，最多 100 字", Modifier.fillMaxWidth(), singleLine = false)
  InkButton("发布", {
    overlay.dismiss()
    model.review(stars, text, overlay::toast)
  }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = stars > 0)
}

/** 只露出上面这么高，展开时一点点往下放。 */
private class TopClip(private val height: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect(0f, 0f, size.width, height))
}
