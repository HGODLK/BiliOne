package com.biliss.core.design

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import kotlinx.coroutines.flow.filter

/** 顺序变了就滑到新位置，新来的淡入，离开的淡出。所有会重新排序的列表都用这一个。 */
@Composable
fun LazyItemScope.sortable(): Modifier = if (LocalSwitching.current) Modifier else Modifier.animateItem(motionTween(Pace.TOUCH), motionTween(), motionTween(Pace.TOUCH))

@Composable
fun LazyGridItemScope.sortable(): Modifier = if (LocalSwitching.current) Modifier else Modifier.animateItem(motionTween(Pace.TOUCH), motionTween(), motionTween(Pace.TOUCH))

/**
 * 排序以后视野留在原处。列表默认跟着最左边那一张走：它要是被排到最前面，整排就会跟着跳回开头。
 * 停在开头时留在开头，看得到新的第一张滑进来。
 * 列表内容要先取成局部变量再传给它和列表：直接在列表里读状态的话，新顺序会赶在这里之前排好。
 */
@Composable
fun KeepPlace(list: LazyListState, keys: List<Any>) {
  val last = remember { arrayOf(keys) }
  SideEffect {
    val old = last[0]
    last[0] = keys
    if (old == keys || old.isEmpty()) return@SideEffect
    val at = keptIndex(old, keys, list.firstVisibleItemIndex) ?: return@SideEffect
    list.requestScrollToItem(at, list.firstVisibleItemScrollOffset)
  }
}

/** 网格一行好几张，跟着某一张走会错开，所以一律留在原来的行。只在后面续了内容时不用管。 */
@Composable
internal fun <T> KeepPlace(grid: LazyGridState, items: List<T>, key: (T) -> Any) {
  val last = remember { arrayOf(items) }
  SideEffect {
    val old = last[0]
    last[0] = items
    if (old === items || old.isEmpty() || items.isEmpty() || continues(old, items, key)) return@SideEffect
    grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
  }
}

internal fun <T> continues(old: List<T>, now: List<T>, key: (T) -> Any): Boolean =
  now.size >= old.size && old.indices.all { key(old[it]) == key(now[it]) }

/** 排完序后最左边该是第几张；返回 null 表示默认行为就对。 */
internal fun keptIndex(old: List<Any>, now: List<Any>, first: Int): Int? {
  if (first == 0) return 0
  val key = old.getOrNull(first) ?: return null
  val moved = now.indexOf(key)
  // 最左边那张自己排到前面去了：让它滑走，露出原来的下一张。
  return if (moved in 0 until first) (first + 1).coerceAtMost(now.lastIndex) else null
}

/** 刚看完的几样依次挪到最前面，[ids] 先看完的在前。 */
fun <T> movedToFront(items: List<T>, ids: List<Any>, id: (T) -> Any): List<T> {
  val moved = ids.asReversed().distinct().mapNotNull { wanted -> items.firstOrNull { id(it) == wanted } }
  return if (moved.isEmpty()) items else moved + items.filterNot { it in moved }
}

/** 服务端的新数据到了：内容换新的，刚在本地挪到最前面的 [pinned] 不让位，免得同一张卡刚排好又跳走。 */
fun <T> refreshed(shown: List<T>, fresh: List<T>, pinned: List<Any>, id: (T) -> Any): List<T> {
  val kept = shown.map(id).filter { it in pinned }.mapNotNull { wanted -> fresh.firstOrNull { id(it) == wanted } ?: shown.firstOrNull { id(it) == wanted } }
  return kept + fresh.filterNot { item -> kept.any { id(it) == id(item) } }
}
