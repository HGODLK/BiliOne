package com.biliss.feature.offline

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BangumiEpisode
import com.biliss.core.bili.BangumiSeason
import com.biliss.core.bili.PlayUrlData
import com.biliss.core.bili.PremiumAudioMode
import com.biliss.core.bili.VideoInfo
import com.biliss.core.bili.VideoPage
import com.biliss.core.design.Choices
import com.biliss.core.design.InkButton
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.Pill
import com.biliss.core.design.SwitchRow
import com.biliss.core.design.formatBytes
import com.biliss.core.design.formatDuration
import com.biliss.core.design.pressable
import com.biliss.core.design.userMessage
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.offline.OfflineChoice
import com.biliss.core.offline.OfflineManager
import com.biliss.core.offline.OfflineRequest
import com.biliss.core.player.selectPreferredStreamIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filter

@Composable
fun rememberVideoDownload(): (VideoInfo, VideoPage?) -> Unit {
  val overlay = LocalOverlay.current
  return remember(overlay) { { info, page -> overlay.panel { CachePanel(videoTargets(info), page?.cid ?: info.cid) } } }
}

@Composable
fun rememberBangumiDownload(): (BangumiSeason, BangumiEpisode?) -> Unit {
  val overlay = LocalOverlay.current
  return remember(overlay) { { season, episode -> overlay.panel { CachePanel(seasonTargets(season), episode?.cid ?: 0L) } } }
}

/** 选要缓存的集数、画质和音质。默认选中正在看的这一集。 */
@Composable
private fun CachePanel(targets: List<OfflineRequest>, currentCid: Long) {
  val context = LocalContext.current
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  val manager = remember { OfflineManager.get(context) }
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val cached = remember(targets) { targets.filter { manager.has(it.id) }.mapTo(HashSet()) { it.id } }
  val free = targets.filter { it.id !in cached }
  val first = free.firstOrNull { it.cid == currentCid } ?: free.firstOrNull()
  var picked by remember { mutableStateOf(setOfNotNull(first?.id)) }
  var data by remember { mutableStateOf<PlayUrlData?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  var attempt by remember { mutableIntStateOf(0) }
  var quality by remember { mutableIntStateOf(0) }
  var audio by remember { mutableStateOf<PremiumAudioMode?>(null) }
  var danmaku by remember { mutableStateOf(true) }
  var subtitles by remember { mutableStateOf(true) }
  val mode = LocalAppSettings.current.preferredResolutionMode
  LaunchedEffect(attempt) {
    failure = null
    if (first == null) return@LaunchedEffect
    try {
      val loaded = manager.playData(first)
      quality = loaded.streams.getOrNull(selectPreferredStreamIndex(loaded.streams, mode) { true })?.id ?: 0
      data = loaded
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      failure = e.userMessage("画质读取失败")
    }
  }
  val chosen = free.filter { it.id in picked }
  Text("缓存", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleLarge)
  if (first == null) {
    Text("已经全部在缓存里了", Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = colors.onSurfaceVariant)
    return
  }
  if (targets.size > 1) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      Text("已选 ${chosen.size} / ${targets.size}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      Text(if (chosen.size == free.size) "全不选" else "全选", Modifier.pressable { picked = if (chosen.size == free.size) emptySet() else free.mapTo(HashSet()) { it.id } }.padding(vertical = 8.dp),
        color = colors.onSurface, style = MaterialTheme.typography.labelLarge)
    }
    val list = rememberLazyListState((targets.indexOf(first) - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), list) {
      items(targets, key = { it.id }) { target ->
        val exists = target.id in cached
        TargetRow(target, exists, target.id in picked) { picked = if (target.id in picked) picked - target.id else picked + target.id }
      }
    }
  }
  val loaded = data
  AnimatedContent(loaded to failure, transitionSpec = { fadeIn(motionTween(Pace.TOUCH)) togetherWith fadeOut(motionTween(Pace.TOUCH)) using SizeTransform(false) }, label = "quality") { (ready, message) ->
    Column(Modifier.fillMaxWidth()) {
      when {
        ready != null -> {
          Choices("画质") { ready.streams.distinctBy { it.id }.forEach { stream -> Pill(stream.quality, stream.id == quality) { quality = stream.id } } }
          val modes = PremiumAudioMode.entries.filter(ready::supportsPremiumAudio)
          if (modes.isNotEmpty()) Choices("音质") {
            Pill("普通", audio == null) { audio = null }
            modes.forEach { value -> Pill(value.label, audio == value) { audio = value } }
          }
        }
        message != null -> MessagePane(message, Modifier.fillMaxWidth().height(110.dp)) { attempt++ }
        else -> LoadingPane(Modifier.fillMaxWidth().height(96.dp))
      }
    }
  }
  SwitchRow("弹幕", danmaku, { danmaku = it })
  SwitchRow("字幕", subtitles, { subtitles = it })
  val blocked = !user.vipActive && (chosen.any { it.requiresVip } || audio != null)
  val stream = loaded?.streams?.firstOrNull { it.id == quality }
  val bytes = estimateBytes(stream?.bandwidth ?: 0L, loaded?.dashAudio?.bandwidth ?: 0L, chosen.sumOf { it.durationMs })
  Text(when {
    blocked -> "番剧影视和高级音质需要大会员才能缓存"
    bytes > 0 -> "大约需要 ${formatBytes(bytes)}"
    else -> "内容只保存在应用里"
  }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = if (blocked) colors.error else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
  InkButton(if (targets.size > 1) "缓存 ${chosen.size} 个" else "开始缓存", {
    val label = stream?.quality.orEmpty()
    runCatching { manager.add(chosen, OfflineChoice(quality, label, audio, danmaku, subtitles)) }
      .onSuccess { overlay.dismiss(); overlay.toast("已加入缓存") }.onFailure { overlay.toast(it.message ?: "暂时不能缓存") }
  }, Modifier.fillMaxWidth(), Icons.Rounded.Download, enabled = chosen.isNotEmpty() && stream != null && !blocked)
}

@Composable
private fun Choices(title: String, content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
  Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun TargetRow(target: OfflineRequest, exists: Boolean, picked: Boolean, onToggle: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().pressable(!exists, pressedScale = .98f, onClick = onToggle).padding(horizontal = 12.dp, vertical = 9.dp).graphicsLayer { alpha = if (exists) .45f else 1f },
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    CheckMark(picked || exists, Modifier.size(22.dp))
    Text(target.part.ifBlank { "P${target.number}" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    Text(if (exists) "已缓存" else formatDuration(target.durationMs / 1000), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
  }
}

/** 圆形勾选：选中时填色并弹出对勾。 */
@Composable
internal fun CheckMark(checked: Boolean, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val on by animateFloatAsState(if (checked) 1f else 0f, motionTween(Pace.TOUCH), label = "check")
  Box(modifier.drawBehind {
    drawCircle(colors.onSurface.copy(alpha = on), size.minDimension / 2 * (.6f + .4f * on))
    drawCircle(colors.onSurfaceVariant.copy(alpha = .6f * (1f - on)), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()))
  }, contentAlignment = Alignment.Center) {
    Icon(Icons.Rounded.Check, null, Modifier.fillMaxSize(.7f).graphicsLayer { alpha = on; scaleX = .5f + .5f * on; scaleY = scaleX }, tint = colors.onPrimary)
  }
}
