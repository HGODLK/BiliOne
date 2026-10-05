package dev.openbili.webdemo.video

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import dev.openbili.webdemo.ui.controlFocusOutline

/** 可分层的选集面板；长按上下键通过重复事件快速滚动当前列表。 */
@Composable
internal fun ControllerPlaybackSelectionPanel(
  selectionItems: List<ControllerPlaybackActionItem>,
  selectionGroups: List<ControllerPlaybackSelectionGroup>,
  onItemClick: (ControllerPlaybackActionItem) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  preferredGroupKey: String? = null,
  groupRequestId: Int = 0,
  selectedKeys: Set<String> = emptySet(),
  loading: Boolean = false,
  pageCounts: CollectionPageCounts? = null,
) {
  val navigation = remember { ControllerSelectionNavigation() }
  LaunchedEffect(preferredGroupKey, groupRequestId, selectedKeys) {
    navigation.showGroup(selectionGroups, preferredGroupKey, selectedKeys)
  }
  val currentContent = navigation.content(selectionItems, selectionGroups)
  val currentGroups = currentContent.groups
  val currentItems = currentContent.items
  val rowKeys =
    if (currentGroups.isNotEmpty()) currentGroups.map { "group:${it.key}" }
    else currentItems.map { it.key }
  val listState = rememberLazyListState()
  val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
  val backFocus = remember { FocusRequester() }
  LaunchedEffect(navigation.path, navigation.focusRevision, rowKeys, loading) {
    if (loading || rowKeys.isEmpty()) {
      withFrameNanos {}
      backFocus.requestFocus()
    } else {
      val target =
        navigation.focusedKey?.takeIf { it in rowKeys }
          ?: rowKeys.firstOrNull { it in selectedKeys }
          ?: rowKeys.first()
      listState.scrollToItem(rowKeys.indexOf(target))
      withFrameNanos {}
      rowFocus[target]?.requestFocus()
    }
  }

  fun goBack() {
    if (!navigation.back()) onBack()
  }

  BackHandler(onBack = ::goBack)

  Surface(
    modifier =
      modifier
        .fillMaxHeight()
        .widthIn(min = 360.dp, max = 500.dp)
        .focusProperties { onExit = { cancelFocusChange() } }
        .focusGroup()
        .onPreviewKeyEvent { event ->
          val native = event.nativeKeyEvent
          if (event.type != KeyEventType.KeyDown || native.repeatCount <= 0) {
            return@onPreviewKeyEvent false
          }
          val delta =
            when (native.keyCode) {
              android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
              android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
              else -> return@onPreviewKeyEvent false
            }
          if (!loading) {
            val index =
              controllerSelectionMoveIndex(
                rowKeys.indexOf(navigation.focusedKey),
                delta,
                native.repeatCount,
                rowKeys.size,
              )
            rowKeys.getOrNull(index)?.let(navigation::focus)
          }
          true
        },
    color = Color.Black.copy(alpha = .88f),
    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
    tonalElevation = 8.dp,
  ) {
    Column(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 24.dp, vertical = 22.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("选集", style = MaterialTheme.typography.titleLarge, color = Color.White)
        TextButton(
          onClick = ::goBack,
          modifier =
            Modifier.focusRequester(backFocus)
              .controlFocusOutline(RoundedCornerShape(12.dp), MaterialTheme.colorScheme.primary),
        ) {
          Text(if (navigation.path.isEmpty()) "返回" else "上一级", color = Color.White)
        }
      }
      if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (currentGroups.isNotEmpty()) {
          items(currentGroups, key = { "group:${it.key}" }) { group ->
            val key = "group:${group.key}"
            val requester = remember(key) { rowFocus.getOrPut(key) { FocusRequester() } }
            ControllerPlaybackSelectionButton(
              label = "${group.label}  ·  ${groupItemCount(group)} 项",
              enabled = !loading,
              modifier =
                Modifier.focusRequester(requester)
                  .onFocusChanged { if (it.isFocused) navigation.focusedKey = key },
              onClick = { navigation.enter(group) },
            )
          }
        } else {
          items(currentItems, key = { it.key }) { item ->
            val requester = remember(item.key) { rowFocus.getOrPut(item.key) { FocusRequester() } }
            val bvid = item.collectionBvid()
            LaunchedEffect(pageCounts, bvid) { if (bvid != null) pageCounts?.load(bvid) }
            val count = bvid?.let { pageCounts?.get(it) }
            ControllerPlaybackSelectionButton(
              label =
                item.label +
                  when {
                    count == null -> ""
                    count > 0 -> " · 共 $count P"
                    else -> " · 分 P 数暂不可用"
                  } +
                  if (item.key in selectedKeys) " · 播放中" else "",
              enabled = !loading && item.enabled,
              modifier =
                Modifier.focusRequester(requester)
                  .onFocusChanged { if (it.isFocused) navigation.focusedKey = item.key },
              onClick = { onItemClick(item) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ControllerPlaybackSelectionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  TextButton(
    onClick = onClick,
    enabled = enabled,
    modifier =
      modifier
        .fillMaxWidth()
        .controlFocusOutline(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primary,
          width = 3.dp,
          enabled = true,
        )
        .background(Color.White.copy(alpha = .08f), RoundedCornerShape(12.dp)),
  ) {
    Text(
      label,
      modifier = Modifier.fillMaxWidth(),
      color = if (enabled) Color.White else Color.White.copy(alpha = .45f),
    )
  }
}

private fun groupItemCount(group: ControllerPlaybackSelectionGroup): Int =
  if (group.children.isNotEmpty()) group.children.sumOf(::groupItemCount) else group.items.size

internal data class ControllerPlaybackSelectionContent(
  val groups: List<ControllerPlaybackSelectionGroup>,
  val items: List<ControllerPlaybackActionItem>,
)

/** 根层级读取传入分组，进入分组后再切换到该组的子分组或集数。 */
internal fun resolveControllerPlaybackSelectionContent(
  currentGroup: ControllerPlaybackSelectionGroup?,
  rootItems: List<ControllerPlaybackActionItem>,
  rootGroups: List<ControllerPlaybackSelectionGroup>,
): ControllerPlaybackSelectionContent =
  if (currentGroup == null) {
    ControllerPlaybackSelectionContent(groups = rootGroups, items = rootItems)
  } else {
    ControllerPlaybackSelectionContent(groups = currentGroup.children, items = currentGroup.items)
  }
