package com.biliss.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.FeedCard
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.FeatureCard
import com.biliss.core.design.FeatureCorner
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.PagedState
import com.biliss.core.design.PullRefresh
import com.biliss.core.design.RankRow
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.SoftButton
import com.biliss.core.design.VideoCard
import com.biliss.core.motion.motionTween
import com.biliss.core.motion.rememberEntityDataEntrance
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.videoPanel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/** 平板用设置里的列数，窄窗口自动降列，保证卡片不小于可读宽度。 */
internal fun gridColumns(widthDp: Float, preferred: Int): Int {
  val minimum = if (widthDp < 600f) 160f else 210f
  val fit = (widthDp / minimum).toInt().coerceAtLeast(1)
  return if (widthDp < 600f) fit.coerceAtMost(2) else preferred.coerceIn(3, 6).coerceAtMost(fit)
}

@Composable
internal fun VideoGrid(
  section: String,
  incoming: PagedState<FeedCard>,
  gridState: LazyGridState,
  contentPadding: PaddingValues,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  ranked: Boolean = false,
  dismissed: Set<Long> = emptySet(),
  onDismiss: ((FeedCard) -> Unit)? = null,
  onRestore: (FeedCard) -> Unit = {},
  onHideUploader: ((FeedCard) -> Unit)? = null,
  hiddenUploaders: Set<Long> = emptySet(),
  header: LazyGridScope.() -> Unit = {},
) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  // 参考 MusicOne PlaylistCardTransition.kt 39–55 行。刷新结果可以先到，
  // 但来源卡片还在交接时不能换掉列表，否则懒布局会释放标题和封面图层。
  val regular = rememberSourceKey(section, "")
  val mosaic = rememberSourceKey("$section-lead", "")
  val held = remember(section) { arrayOf(incoming) }
  val inUse = stack.frames.any { page ->
    val key = page.sourceKey
    page.route is Route.Video && key != null && (key.startsWith(regular) || key.startsWith(mosaic))
  }
  val state = if (inUse) held[0] else incoming
  SideEffect { held[0] = state }
  val entrance = rememberEntityDataEntrance(state.items.isNotEmpty())
  val loadMore by rememberUpdatedState(onLoadMore)
  LaunchedEffect(gridState) {
    snapshotFlow {
      val info = gridState.layoutInfo
      (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 8
    }.collect { if (it) loadMore() }
  }
  LaunchedEffect(state.items.size) {
    // 首屏内容不足一屏时上面的流不会再变化，数据到达后主动补一次判断。
    val info = gridState.layoutInfo
    if ((info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.items.size - 8) loadMore()
  }
  PullRefresh(state.refreshing && state.items.isNotEmpty(), onRefresh, Modifier.fillMaxSize(), contentPadding.calculateTopPadding(), onRefreshed = { if (state.error == null) gridState.requestScrollToItem(0) }) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val wide = maxWidth >= 600.dp
      val columns = if (ranked) (if (wide) 2 else 1) else gridColumns(maxWidth.value, LocalAppSettings.current.homeGridColumns)
      // 手机双列的外沿与列间距共用同一档，通栏推荐卡也沿用这条边线。
      val gap = if (ranked || wide) WideGap else Gap.S
      val gridPadding = if (!wide && columns == 2) {
        PaddingValues(gap, contentPadding.calculateTopPadding(), gap, contentPadding.calculateBottomPadding())
      } else contentPadding
      val open = { card: FeedCard, key: String -> stack.open(Route.Video(card), key) }
      val quick = { card: FeedCard -> overlay.videoPanel(card, stack, onDismiss?.let { { it(card) } }, onHideUploader = onHideUploader?.let { { it(card) } }) }
      val shade: @Composable (FeedCard, Modifier, @Composable () -> Unit) -> Unit = { card, modifier, content ->
        Dismissable(card.aid in dismissed || card.uploaderMid in hiddenUploaders, { onRestore(card) }, modifier, content)
      }
      LazyVerticalGrid(
        GridCells.Fixed(columns),
        Modifier.fillMaxSize(),
        gridState,
        gridPadding,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(if (ranked) 0.dp else if (wide) WideGap else Gap.S),
      ) {
        val lead = if (!wide) 0 else minOf(state.items.size, 1 + if (ranked) RankedBeside else (columns - 2) * 2)
        header()
        if (wide && state.items.isNotEmpty()) item(key = "lead", span = { GridItemSpan(maxLineSpan) }, contentType = "lead") { Box(Modifier.graphicsLayer { alpha = entrance() }) { FeatureMosaic("$section-lead", state.items.take(lead), columns, ranked, open, quick, shade) } }
        // 手机上只有第一个是通栏大图，后面都是普通卡。
        val feature = { index: Int -> !wide && index == 0 }
        itemsIndexed(state.items.drop(lead), key = { _, card -> card.aid }, span = { index, _ -> GridItemSpan(if (feature(index)) maxLineSpan else 1) },
          contentType = { index, _ -> if (feature(index)) "feature" else "video" }) { index, card ->
          val key = rememberSourceKey(section, card.aid.toString())
          shade(card, Modifier.graphicsLayer { alpha = entrance() }) {
            if (feature(index)) FeatureCard(card, { open(card, key) }, Modifier.padding(bottom = if (ranked) 14.dp else 0.dp).aspectRatio(PhoneFeature), cardAnchors(key, Corner.Thumb, 0.dp), if (ranked) "第 1 名" else null, { quick(card) }, fill = true)
            else if (ranked) RankRow(card, index + lead + 1, { open(card, key) }, anchors = cardAnchors(key, RowCoverCorner), onLongClick = { quick(card) })
            else VideoCard(card, { open(card, key) }, anchors = cardAnchors(key), onLongClick = { quick(card) })
          }
        }
        // 占位和末尾不能是同一个标识，否则数据一到列表会跟着它跳到最后。
        item(key = if (state.items.isEmpty()) "waiting" else "footer", span = { GridItemSpan(maxLineSpan) }) {
          val area = Modifier.fillMaxWidth().height(if (state.items.isEmpty()) 260.dp else 72.dp)
          when {
            state.error != null -> MessagePane(state.error.orEmpty(), if (state.items.isEmpty()) area else area.height(120.dp), if (state.items.isEmpty()) onRefresh else onLoadMore)
            state.items.isEmpty() && state.end -> MessagePane("这里还没有内容", area, onRefresh)
            state.items.isEmpty() || state.loadingMore -> LoadingPane(area)
          }
        }
      }
    }
  }
}

/** 榜单主推卡右侧放几行名次。 */
private const val RankedBeside = 5

private val WideGap = 18.dp
/** 手机大卡的宽高比：封面占上面六成多，下面是标题和作者。 */
private const val PhoneFeature = 1.28f

/** 平板首屏拼格：左边一张主推大图占两列两行，右边用普通卡（榜单为名次行）补齐，上下边线对齐。 */
@Composable
private fun FeatureMosaic(section: String, cards: List<FeedCard>, columns: Int, ranked: Boolean, open: (FeedCard, String) -> Unit, quick: (FeedCard) -> Unit,
  shade: @Composable (FeedCard, Modifier, @Composable () -> Unit) -> Unit) {
  val first = cards.first()
  val key = rememberSourceKey(section, first.aid.toString())
  Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = if (ranked) 10.dp else 0.dp), Arrangement.spacedBy(WideGap)) {
    shade(first, Modifier.fillMaxHeight().weight(if (ranked || columns == 4) 1f else 2f / (columns - 2))) {
      FeatureCard(first, { open(first, key) }, Modifier.fillMaxHeight(), cardAnchors(key, FeatureCorner, 0.dp), if (ranked) "第 1 名" else null, { quick(first) }, fill = true)
    }
    if (ranked) Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceBetween) {
      cards.drop(1).forEachIndexed { index, card ->
        val own = rememberSourceKey(section, card.aid.toString())
        RankRow(card, index + 2, { open(card, own) }, anchors = cardAnchors(own, RowCoverCorner), onLongClick = { quick(card) })
      }
    } else Column(Modifier.weight(1f), Arrangement.spacedBy(WideGap)) {
      cards.drop(1).chunked(columns - 2).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(WideGap)) {
          line.forEach { card ->
            val own = rememberSourceKey(section, card.aid.toString())
            shade(card, Modifier.weight(1f)) { VideoCard(card, { open(card, own) }, Modifier, cardAnchors(own), { quick(card) }) }
          }
        }
      }
    }
  }
}

/** 标记不感兴趣后原位变暗，仍可撤销；下次刷新才真正移除。 */
@Composable
private fun Dismissable(dismissed: Boolean, onRestore: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
  val dim by animateFloatAsState(if (dismissed) 1f else 0f, motionTween(), label = "dismiss")
  Box(modifier) {
    Box(Modifier.graphicsLayer { alpha = 1f - .82f * dim }) { content() }
    if (dim > 0f) Column(Modifier.matchParentSize().graphicsLayer { alpha = dim }, Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
      Alignment.CenterHorizontally) {
      Text("已减少这类内容", style = MaterialTheme.typography.titleSmall)
      SoftButton("撤销", onRestore, enabled = dismissed)
    }
  }
}
