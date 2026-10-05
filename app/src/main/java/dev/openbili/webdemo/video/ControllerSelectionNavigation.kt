package dev.openbili.webdemo.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 只保存稳定键，切集后从新菜单解析数据，避免继续显示上一稿件的分 P。 */
internal class ControllerSelectionNavigation {
  var path by mutableStateOf<List<String>>(emptyList())
    private set

  var focusedKey by mutableStateOf<String?>(null)
  var focusRevision by mutableStateOf(0)
    private set

  private var collectionReturn: Pair<List<String>, String?>? = null

  fun content(
    items: List<ControllerPlaybackActionItem>,
    groups: List<ControllerPlaybackSelectionGroup>,
  ): ControllerPlaybackSelectionContent {
    var siblings = groups
    var current: ControllerPlaybackSelectionGroup? = null
    for (key in path) {
      current =
        siblings.firstOrNull { it.key == key }
          ?: return ControllerPlaybackSelectionContent(groups, items)
      siblings = current.children
    }
    return resolveControllerPlaybackSelectionContent(current, items, groups)
  }

  fun enter(group: ControllerPlaybackSelectionGroup) {
    path = path + group.key
    focus(null)
  }

  fun showGroup(
    groups: List<ControllerPlaybackSelectionGroup>,
    key: String?,
    selectedKeys: Set<String>,
  ) {
    val group = groups.firstOrNull { it.key == key } ?: return
    if (group.key.startsWith("pages:") && path.firstOrNull()?.startsWith("collection:") == true) {
      collectionReturn = path to focusedKey
    }
    val targetPath = selectedControllerGroupPath(group, selectedKeys)
    path = targetPath.map { it.key }
    focus(targetPath.last().items.firstOrNull { it.key in selectedKeys }?.key)
  }

  fun focus(key: String?) {
    focusedKey = key
    focusRevision++
  }

  fun back(): Boolean {
    val destination = collectionReturn
    if (path.firstOrNull()?.startsWith("pages:") == true && destination != null) {
      path = destination.first
      collectionReturn = null
      focus(destination.second)
      return true
    }
    val parentKey = path.lastOrNull() ?: return false
    path = path.dropLast(1)
    focus("group:$parentKey")
    return true
  }
}

private fun selectedControllerGroupPath(
  group: ControllerPlaybackSelectionGroup,
  selectedKeys: Set<String>,
): List<ControllerPlaybackSelectionGroup> {
  val child = group.children.firstOrNull { containsControllerSelection(it, selectedKeys) }
  return listOf(group) +
    if (child == null) emptyList() else selectedControllerGroupPath(child, selectedKeys)
}

private fun containsControllerSelection(
  group: ControllerPlaybackSelectionGroup,
  keys: Set<String>,
): Boolean =
  group.items.any { it.key in keys } || group.children.any { containsControllerSelection(it, keys) }

internal fun controllerSelectionMoveIndex(
  current: Int,
  delta: Int,
  repeatCount: Int,
  size: Int,
): Int =
  if (size == 0) -1
  else (current.coerceAtLeast(0) + delta * if (repeatCount >= 8) 5 else 2).coerceIn(0, size - 1)

internal fun ControllerPlaybackActionItem.collectionBvid(): String? =
  key.takeIf { it.startsWith("collection:") }?.removePrefix("collection:")?.substringBeforeLast(':')
