package com.biliss.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.BiliFeedApi
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.OfficialVerification
import com.biliss.core.design.ActionPill
import com.biliss.core.design.BiliPink
import com.biliss.core.design.BilissTheme
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.CardRowGap
import com.biliss.core.design.CoverCard
import com.biliss.core.design.FeatureCard
import com.biliss.core.design.Gap
import com.biliss.core.design.GenderMark
import com.biliss.core.design.GlassIconButton
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.IdentityLine
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.LevelMark
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.MessagePane
import com.biliss.core.design.OverlayHost
import com.biliss.core.design.PageEdge
import com.biliss.core.design.Pill
import com.biliss.core.design.RankRow
import com.biliss.core.design.RoundAction
import com.biliss.core.design.SoftButton
import com.biliss.core.design.SwitchRow
import com.biliss.core.design.Tag
import com.biliss.core.design.VideoCard
import com.biliss.core.design.VideoRow
import com.biliss.core.design.VipMark
import com.biliss.core.design.anchored
import com.biliss.core.design.animatedIndex
import com.biliss.core.design.pressable
import com.biliss.core.design.soft
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.settings.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 把所有公共组件和状态摆在一页里，深浅色当场切换；改组件时先在这里看，再看用到它的页面。 */
@Composable
fun ComponentsPage() {
  val settings = LocalAppSettings.current
  var theme by rememberSaveable { mutableStateOf(settings.themeMode) }
  BilissTheme(settings.copy(themeMode = theme)) {
    val list = rememberLazyGridState()
    val cards by produceState(SampleCards) {
      value = try {
        withContext(Dispatchers.IO) { BiliFeedApi.getPopularFeed(1).cards }.takeIf { it.size >= 6 } ?: SampleCards
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // 断网时用占位内容，组件照样能看。
        SampleCards
      }
    }
    OverlayHost { Box(Modifier.background(MaterialTheme.colorScheme.background)) {
      PageScaffold("组件", atTop = { !list.canScrollBackward }, tabs = {
        val modes = ThemeMode.entries
        GlassTabs(modes.map { it.label() }, animatedIndex(modes.indexOf(theme)), { theme = modes[it] })
      }) { padding -> Components(cards, list, padding) }
    } }
  }
}

private fun ThemeMode.label() = when (this) { ThemeMode.SYSTEM -> "跟随系统"; ThemeMode.LIGHT -> "浅色"; ThemeMode.DARK -> "深色" }

@Composable
private fun Components(cards: List<FeedCard>, grid: LazyGridState, padding: PaddingValues) {
  val overlay = LocalOverlay.current
  val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
  LazyVerticalGrid(CardCells, Modifier.fillMaxSize(), grid, PageEdge.let { PaddingValues(it, padding.calculateTopPadding(), it, padding.calculateBottomPadding()) },
    horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardRowGap)) {
    item(span = whole) { Title("视频卡", "封面取两个主色做横向渐变，每张一样高") }
    items(cards.take(6)) { VideoCard(it, {}, progress = if (it === cards[1]) .4f else null) }
    item(span = whole) { Title("首页大卡", "文字压在封面上，封面不裁切") }
    item(span = whole) { Box { FeatureCard(cards[0], {}, Modifier.widthIn(max = 640.dp), label = "正在热播") } }
    item(span = whole) { Title("列表行和榜单") }
    item(span = whole) { Column { VideoRow(cards[2], {}); RankRow(cards[3], 1, {}); RankRow(cards[4], 12, {}) } }
    item(span = whole) { Title("收藏夹和合集") }
    items(cards.take(2)) { CoverCard(it.coverUrl, "默认收藏夹", "128 个内容", {}) }
    item(span = whole) { Title("标签条", "选中块跟着手指走，文字颜色在块边上切换") }
    item(span = whole) {
      var tab by remember { mutableIntStateOf(0) }
      val tabs = listOf("推荐", "热门", "动态", "直播")
      Box { GlassTabs(tabs, animatedIndex(tab), { tab = it }) }
    }
    item(span = whole) { Title("身份标") }
    item(span = whole) { Identities() }
    item(span = whole) { Title("按钮") }
    item(span = whole) { Buttons() }
    item(span = whole) { Title("输入") }
    item(span = whole) { Fields() }
    item(span = whole) { Title("弹出", "从按钮的位置长出来，下一级还在同一块玻璃里") }
    item(span = whole) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SoftChip("菜单") { at -> overlay.menu("排序", at, listOf(MenuOption("最新发布", selected = true) {}, MenuOption("最多播放") {}, MenuOption("删除", destructive = true) { overlay.confirm("删除这一项？", "删除后无法恢复。", "删除", destructive = true) {} })) }
        SoftChip("确认") { overlay.confirm("取消关注？", "以后不会再看到 TA 的动态。", "取消关注") {} }
        SoftChip("提示") { overlay.toast("已添加到稍后再看") }
      }
    }
    item(span = whole) { Title("加载、空和出错") }
    item(span = whole) {
      Row(Modifier.height(150.dp)) {
        LoadingPane(Modifier.weight(1f))
        MessagePane("这里还没有内容", Modifier.weight(1f))
        MessagePane("网络连接失败，请检查网络", Modifier.weight(1f)) {}
      }
    }
    item(span = whole) { Title("字号") }
    item(span = whole) { Fonts() }
  }
}

@Composable
private fun Title(text: String, note: String = "") = Column(Modifier.padding(top = Gap.L)) {
  Text(text, style = MaterialTheme.typography.titleLarge)
  if (note.isNotBlank()) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SoftChip(text: String, onClick: (Rect) -> Unit) =
  Text(text, Modifier.anchored(onClick).soft(CircleShape).padding(horizontal = 20.dp, vertical = 13.dp), style = MaterialTheme.typography.titleSmall)

@Composable
private fun Identities() = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
  IdentityLine("个人认证的 UP 主", vip = true, showVipMark = true, level = 6, sex = "女", verification = OfficialVerification(type = 0, description = "知名科普 UP 主"))
  IdentityLine("机构账号", level = 5, verification = OfficialVerification(type = 1, description = "官方账号"))
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(7) { LevelMark(it) } }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    GenderMark("男")
    GenderMark("女")
    VipMark(true, "年度大会员")
    Tag("UP", BiliPink)
    Tag("长图", Color.Black, solid = true)
  }
}

@Composable
private fun Buttons() {
  var followed by remember { mutableStateOf(false) }
  var sort by remember { mutableIntStateOf(0) }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
      InkButton("播放", {}, icon = Icons.Rounded.PlayArrow)
      SoftButton("缓存", {})
      RoundAction(Icons.Rounded.Refresh, "刷新", {})
      GlassIconButton(Icons.Rounded.Search, "搜索", {})
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
      ActionPill(if (followed) "已关注" else "关注", !followed, Modifier.pressable { followed = !followed })
      listOf("按热度", "按时间").forEachIndexed { index, label -> Pill(label, sort == index) { sort = index } }
    }
  }
}

@Composable
private fun Fields() {
  var text by remember { mutableStateOf("") }
  var on by remember { mutableStateOf(true) }
  Column(Modifier.widthIn(max = 560.dp), Arrangement.spacedBy(12.dp)) {
    InputField(text, { text = it }, "搜视频、番剧、UP 主", Modifier.fillMaxWidth(), lens = true)
    SwitchRow("自动连播下一集", on, { on = it })
  }
}

@Composable
private fun Fonts() = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
  val type = MaterialTheme.typography
  listOf("页面大标题 28" to type.displaySmall, "名字、片名 24" to type.headlineMedium, "视频标题 20" to type.headlineSmall, "分组标题 19" to type.titleLarge,
    "卡片标题 14" to type.titleSmall, "正文 14" to type.bodyMedium, "说明 12" to type.bodySmall, "角标 11" to type.labelSmall).forEach { (label, style) -> Text(label, style = style) }
}

private val SampleCards = List(6) { index ->
  FeedCard(index + 1L, "BV$index", 0L, listOf("一个标题刚好够排两行的视频，用来看看长标题怎么截断和换行", "短标题")[index % 2], "", "示例 UP 主", "", 1L, 128_000L * (index + 1), 860L, 754L, 1_760_000_000L)
}
