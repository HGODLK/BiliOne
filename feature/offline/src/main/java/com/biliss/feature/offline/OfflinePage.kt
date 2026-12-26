package com.biliss.feature.offline

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.VideoPage
import com.biliss.core.design.CardCells
import com.biliss.core.design.CardGap
import com.biliss.core.design.CardRowGap
import com.biliss.core.design.CoverImage
import com.biliss.core.design.GlassIconButton
import com.biliss.core.design.GlassTone
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MediaCard
import com.biliss.core.design.MenuOption
import com.biliss.core.design.MessagePane
import com.biliss.core.design.OverlayState
import com.biliss.core.design.PageEdge
import com.biliss.core.design.Pill
import com.biliss.core.design.RowCoverCorner
import com.biliss.core.design.ShelfRow
import com.biliss.core.design.Sinking
import com.biliss.core.design.SwapIcon
import com.biliss.core.design.anchored
import com.biliss.core.design.cardPress
import com.biliss.core.design.formatBytes
import com.biliss.core.design.formatDuration
import com.biliss.core.design.glass
import com.biliss.core.design.pressable
import com.biliss.core.design.sortable
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.ReturnToTop
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.cardAnchors
import com.biliss.core.navigation.pageBottom
import com.biliss.core.navigation.rememberSourceKey
import com.biliss.core.navigation.requireStack
import com.biliss.core.navigation.videoStub
import com.biliss.core.offline.OfflineItem
import com.biliss.core.offline.OfflineKind
import com.biliss.core.offline.OfflineManager
import com.biliss.core.offline.OfflineState
import com.biliss.core.offline.StoragePlace
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 缓存页：顶部是占用和去向，中间是正在下载的，下面按合集和单个视频排开。 */
@Composable
fun OfflinePage() {
  val context = LocalContext.current
  val overlay = LocalOverlay.current
  val manager = remember { OfflineManager.get(context) }
  val all by manager.items.collectAsStateWithLifecycle()
  val moving by manager.migration.collectAsStateWithLifecycle()
  val grid = rememberLazyGridState()
  var picked by remember { mutableStateOf<Set<String>?>(null) }
  val (kept, running) = all.partition { it.state == OfflineState.COMPLETED || it.state == OfflineState.UNAVAILABLE }
  val groups = remember(kept) { groupItems(kept) }
  val shelves = groups.filter { it.size > 1 }
  val singles = groups.filter { it.size == 1 }.map { it.first() }
  fun toggle(ids: Collection<String>) {
    val current = picked.orEmpty()
    picked = if (current.containsAll(ids)) current - ids.toSet() else current + ids
  }
  if (picked != null) BackHandler { picked = null }
  ReturnToTop(grid)
  PageScaffold("缓存", early = true, atTop = { picked == null && !grid.canScrollBackward }, actions = {
    if (all.isNotEmpty() && moving == null) {
      if (picked != null) GlassIconButton(Icons.Rounded.SelectAll, "全选", { toggle(all.map { it.entry.id }) })
      GlassIconButton(if (picked == null) Icons.Rounded.Checklist else Icons.Rounded.Close, if (picked == null) "多选" else "退出多选", { picked = if (picked == null) emptySet() else null })
    }
  }, overlay = { DeleteBar(all, picked, manager, Modifier.align(Alignment.BottomCenter)) { picked = null } }) { padding ->
    LazyVerticalGrid(CardCells, Modifier.fillMaxSize(), grid, PageEdge.let { PaddingValues(it, padding.calculateTopPadding(), it, padding.calculateBottomPadding() + if (picked != null) 72.dp else 0.dp) },
      horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardRowGap)) {
      item("storage", { GridItemSpan(maxLineSpan) }) { StorageHeader(manager, kept.size, moving) }
      if (all.isEmpty()) item("empty", { GridItemSpan(maxLineSpan) }) { MessagePane("还没有缓存。打开视频，在操作栏里点“缓存”", Modifier.fillMaxWidth().height(260.dp)) }
      if (running.isNotEmpty()) {
        item("running", { GridItemSpan(maxLineSpan) }) { RunningTitle(running, manager, sortable()) }
        items(running, { it.entry.id }, { GridItemSpan(if (maxLineSpan >= 4 && maxLineSpan % 2 == 0) maxLineSpan / 2 else maxLineSpan) }) { item ->
          RunningRow(item, manager, picked?.contains(item.entry.id), { toggle(listOf(item.entry.id)) }, sortable())
        }
      }
      items(shelves, { "shelf:${it.first().entry.id}" }, { GridItemSpan(maxLineSpan) }) { group ->
        Column(sortable(), Arrangement.spacedBy(14.dp)) {
          val ids = group.map { it.entry.id }
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(group.first().entry.request.title, Modifier.weight(1f, false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
            Text("${group.size} 个 · ${formatBytes(group.sumOf { it.bytes })}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Spacer(Modifier.weight(.01f))
            if (picked == null) Icon(Icons.Rounded.DeleteOutline, "删除整组", Modifier.pressable { overlay.askDelete(group, manager) }.padding(8.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else CheckMark(picked.orEmpty().containsAll(ids), Modifier.pressable { toggle(ids) }.padding(8.dp).size(22.dp))
          }
          ShelfRow {
            items(group, { it.entry.id }) { item -> OfflineCard(item, true, manager, picked?.contains(item.entry.id), { toggle(listOf(item.entry.id)) }, Modifier.width(208.dp)) }
          }
        }
      }
      if (singles.isNotEmpty()) {
        if (shelves.isNotEmpty() || running.isNotEmpty()) item("singles", { GridItemSpan(maxLineSpan) }) { Text("单个视频", sortable().padding(top = 12.dp), style = MaterialTheme.typography.titleLarge) }
        items(singles, { it.entry.id }) { item -> OfflineCard(item, false, manager, picked?.contains(item.entry.id), { toggle(listOf(item.entry.id)) }, sortable()) }
      }
    }
  }
}

private fun OverlayState.askDelete(items: List<OfflineItem>, manager: OfflineManager, onDone: () -> Unit = {}) {
  if (!manager.available) return toast("缓存所在的 SD 卡不可用")
  val name = if (items.size == 1) items.first().entry.request.let { "《${it.title}》${if (it.part == it.title) "" else it.part}" } else "${items.size} 个缓存"
  confirm("删除缓存？", "会删除$name，腾出 ${formatBytes(items.sumOf { it.bytes })}。", "删除", destructive = true) {
    manager.remove(items.mapTo(HashSet()) { it.entry.id })
    onDone()
  }
}

@Composable
private fun StorageHeader(manager: OfflineManager, count: Int, moving: Float?) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  val wifiOnly by manager.wifiOnly.collectAsStateWithLifecycle()
  var used by remember { mutableLongStateOf(0L) }
  var places by remember { mutableStateOf<List<StoragePlace>>(emptyList()) }
  LaunchedEffect(count, moving == null) {
    if (moving != null) return@LaunchedEffect
    // 删除在后台进行，等占用不再变化才算数。
    var steady = 0
    repeat(20) {
      val now = manager.usedBytes()
      steady = if (now == used) steady + 1 else 0
      used = now
      places = manager.places()
      if (steady >= 3) return@LaunchedEffect
      delay(400)
    }
  }
  val place = places.firstOrNull { it.selected }
  val target = moving ?: if (place == null || used + place.freeBytes <= 0) 0f else used / (used + place.freeBytes).toFloat()
  val shown by animateFloatAsState(target, motionTween(if (moving != null) Pace.TOUCH else Pace.LIGHT), label = "storage")
  fun move(to: StoragePlace) = overlay.confirm("移到${to.label}？", "已有的缓存会先完整复制并核对，成功后才删除原来的。", "开始") {
    scope.launch {
      try {
        manager.migrate(to)
        overlay.toast("已移到${to.label}")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        overlay.toast(e.message ?: "移动失败，原缓存没有变")
      }
    }
  }
  Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
      Text(formatBytes(used), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
      Text(when {
        moving != null -> "正在移动 ${(moving * 100).toInt()}%"
        !manager.available -> "SD 卡不可用，插回后恢复"
        place != null -> "${place.label}还剩 ${formatBytes(place.freeBytes)}"
        else -> ""
      }, Modifier.weight(1f).padding(bottom = 6.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    ProgressLine({ shown }, Modifier.fillMaxWidth().height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Pill(if (wifiOnly) "仅 Wi-Fi 下载" else "移动网络也下载", wifiOnly) { manager.setWifiOnly(!wifiOnly) }
      if (places.size > 1 && moving == null) Text(place?.label ?: "SD 卡", Modifier.anchored { at ->
        overlay.menu("缓存放在", at, places.map { MenuOption(it.label, "还剩 ${formatBytes(it.freeBytes)}", selected = it.selected) { if (!it.selected) move(it) } })
      }.padding(horizontal = 14.dp, vertical = 8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    }
  }
}

@Composable
private fun ProgressLine(progress: () -> Float, modifier: Modifier, active: Boolean = true) {
  val colors = MaterialTheme.colorScheme
  val fill = if (active) colors.onSurface else colors.onSurfaceVariant.copy(alpha = .5f)
  Canvas(modifier) {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(colors.onSurface.copy(alpha = .1f), cornerRadius = round)
    val width = size.width * progress().coerceIn(0f, 1f)
    if (width > 0f) drawRoundRect(fill, size = Size(maxOf(width, size.height), size.height), cornerRadius = round)
  }
}

@Composable
private fun RunningTitle(running: List<OfflineItem>, manager: OfflineManager, modifier: Modifier) {
  val anyActive = running.any { it.state != OfflineState.PAUSED && it.state != OfflineState.FAILED }
  Row(modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text("正在缓存", style = MaterialTheme.typography.titleLarge)
    Text(if (anyActive) "全部暂停" else "全部继续", Modifier.pressable { if (anyActive) manager.pauseAll() else manager.resumeAll() }.padding(vertical = 8.dp),
      color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun RunningRow(item: OfflineItem, manager: OfflineManager, picked: Boolean?, onPick: () -> Unit, modifier: Modifier) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  val request = item.entry.request
  val stopped = item.state == OfflineState.PAUSED || item.state == OfflineState.FAILED
  fun act() = if (picked != null) onPick() else if (stopped) manager.resume(item.entry.id) else manager.pause(item.entry.id)
  val percent by animateFloatAsState((item.percent ?: 0f) / 100f, motionTween(Pace.LIGHT), label = "progress")
  Row(modifier.fillMaxWidth().cardPress(::act, { overlay.askDelete(listOf(item), manager) }, .97f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(RowCoverCorner))) { CoverImage(item.entry.cover(manager.root), Modifier.matchParentSize()) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
      Text(request.part.ifBlank { request.title }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      ProgressLine({ percent }, Modifier.fillMaxWidth().height(4.dp), !stopped)
      Text(item.status(), color = if (item.state == OfflineState.FAILED) colors.error else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
    }
    if (picked != null) CheckMark(picked, Modifier.padding(8.dp).size(22.dp))
    else SwapIcon(if (item.state == OfflineState.FAILED) Icons.Rounded.Refresh else if (stopped) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
      if (item.state == OfflineState.FAILED) "重试" else if (stopped) "继续" else "暂停", Modifier.padding(8.dp).size(24.dp))
  }
}

private fun OfflineItem.status(): String {
  if (note.isNotBlank()) return note
  val amount = if (total > 0) "${formatBytes(bytes)} / ${formatBytes(total)}" else if (bytes > 0) formatBytes(bytes) else ""
  val lead = when (state) {
    OfflineState.PREPARING -> "准备中"
    OfflineState.QUEUED -> "排队中"
    OfflineState.PAUSED -> "已暂停"
    else -> percent?.let { "${it.toInt()}%" }.orEmpty()
  }
  return listOf(lead, amount, entry.qualityLabel).filter(String::isNotBlank).joinToString("  ·  ")
}

@Composable
private fun OfflineCard(item: OfflineItem, grouped: Boolean, manager: OfflineManager, picked: Boolean?, onPick: () -> Unit, modifier: Modifier) {
  val stack = requireStack()
  val overlay = LocalOverlay.current
  val entry = item.entry
  val request = entry.request
  val key = rememberSourceKey("offline", entry.id)
  val cover = entry.cover(manager.root)
  val name = if (grouped && request.part.isNotBlank()) request.part else request.title
  val usable = item.state == OfflineState.COMPLETED
  fun open() {
    when {
      picked != null -> onPick()
      !usable -> overlay.toast(item.note)
      request.kind == OfflineKind.BANGUMI -> stack.open(Route.Bangumi(request.seasonId, request.episodeId, request.title, cover), key)
      else -> stack.open(Route.Video(videoStub(request.bvid, if (request.collectionId > 0) request.part else request.title, cover, request.cid)
        .copy(aid = request.aid, uploaderName = request.uploader, durationSeconds = request.durationMs / 1000),
        VideoPage(if (request.collectionId > 0) 1 else request.number, request.cid, request.part, request.durationMs / 1000)), key)
    }
  }
  Box(modifier.graphicsLayer { alpha = if (usable) 1f else .5f }) {
    MediaCard(cover, name, listOf(entry.qualityLabel, entry.audio?.label.orEmpty(), formatBytes(item.bytes)).filter(String::isNotBlank).joinToString("  ·  "),
      formatDuration(request.durationMs / 1000), ::open, Modifier, cardAnchors(key), { overlay.askDelete(listOf(item), manager) })
    if (picked != null) CheckMark(picked, Modifier.align(Alignment.TopEnd).padding(10.dp).size(24.dp))
  }
}

/** 多选时从底部升起的一条玻璃栏。 */
@Composable
private fun DeleteBar(items: List<OfflineItem>, picked: Set<String>?, manager: OfflineManager, modifier: Modifier, onDone: () -> Unit) {
  val overlay = LocalOverlay.current
  // 滑出去的路上还是原来那句话。
  val last = remember { arrayOf(emptySet<String>()) }
  if (picked != null) last[0] = picked
  val chosen = items.filter { it.entry.id in last[0] }
  Sinking(picked != null, modifier.padding(bottom = pageBottom())) {
    Row(Modifier.glass(CircleShape, GlassTone.BAR).padding(start = 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
      Text(if (chosen.isEmpty()) "点选要删除的" else "已选 ${chosen.size} 个 · ${formatBytes(chosen.sumOf { it.bytes })}", style = MaterialTheme.typography.titleSmall)
      InkButton("删除", { overlay.askDelete(chosen, manager, onDone) }, enabled = chosen.isNotEmpty())
    }
  }
}
