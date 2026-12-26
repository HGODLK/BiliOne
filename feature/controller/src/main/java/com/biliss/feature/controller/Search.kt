package com.biliss.feature.controller

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.FeedCard
import com.biliss.core.bili.SpaceContentCard
import com.biliss.core.bili.live.LiveSearchRoom
import com.biliss.core.design.PadKey
import com.biliss.core.design.Spinner
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.feature.bangumi.label
import com.biliss.feature.search.SearchCategory
import com.biliss.feature.search.SearchViewModel

/** 屏幕键盘：字母和数字，下面一排是删除、清空、搜索。拼音直接搜，联想会给出中文。 */
internal val KeyRows: List<List<String>> = ("abcdefghijklmnopqrstuvwxyz1234567890").map(Char::toString).chunked(6)
private val Actions = listOf("删除", "清空", "搜索")

/** 光标在键盘上的位置；最下面一排只有三个宽键。 */
internal data class KeySpot(val row: Int = 0, val column: Int = 0) {
  val action: Int
    get() = if (row == KeyRows.size) column / 2 else -1

  /** 走出键盘返回 null：左边是侧栏，右边是结果。 */
  fun moved(key: PadKey): KeySpot? {
    val step = if (row == KeyRows.size) 2 else 1
    return when (key) {
      PadKey.UP -> copy(row = (row - 1).coerceAtLeast(0))
      PadKey.DOWN -> if (row + 1 == KeyRows.size) KeySpot(row + 1, column / 2 * 2) else copy(row = (row + 1).coerceAtMost(KeyRows.size))
      PadKey.LEFT -> if (column < step) null else copy(column = column - step)
      PadKey.RIGHT -> if (column + step > 5) null else copy(column = column + step)
      else -> this
    }
  }
}

@Stable
internal class PadSearch {
  var spot by mutableStateOf(KeySpot())
  /** 光标在右边的结果里。 */
  var aside by mutableStateOf(false)
  val cursor = ShelfCursor()
}

/** 返回 true 表示这一下在搜索页里用掉了；左边走到头交给侧栏。 */
internal fun PadSearch.press(key: PadKey, model: SearchViewModel): Boolean {
  if (aside) {
    if (cursor.move(key)) return true
    if (key == PadKey.OK) { cursor.item?.act?.invoke(); return true }
    if (key != PadKey.LEFT && key != PadKey.BACK) return true
    aside = false
    return true
  }
  val text = model.state.value.query
  return when (key) {
    PadKey.OK -> {
      when (spot.action) {
        -1 -> KeyRows[spot.row].getOrNull(spot.column)?.let { model.type(text + it) }
        0 -> model.type(text.dropLast(1))
        1 -> model.type("")
        else -> if (text.isNotBlank()) { model.submit(); cursor.select(""); aside = true }
      }
      true
    }
    PadKey.BACK -> false
    // 打错字不用专门走到“删除”那格。
    PadKey.MENU -> { model.type(text.dropLast(1)); true }
    else -> {
      val to = spot.moved(key)
      if (to != null) spot = to else if (key == PadKey.RIGHT) aside = cursor.shelves.isNotEmpty() else return false
      true
    }
  }
}

/** 搜索结果只列能放的：视频、番剧、影视、直播。 */
@Composable
internal fun searchShelves(model: SearchViewModel, search: PadSearch, open: PadOpen): List<PadShelf> {
  val state by model.state.collectAsStateWithLifecycle()
  fun pick(word: String) {
    model.submit(word)
    search.cursor.select("")
    search.aside = true
  }
  fun words(id: String, title: String, list: List<String>) = list.chunked(3).mapIndexed { index, row ->
    PadShelf("$id$index", if (index == 0) title else "", row.map { PadItem(it, it) { pick(it) } }, ShelfKind.WORDS)
  }
  if (state.submitted.isBlank()) return if (state.query.isNotBlank()) words("suggest", "你要找的是", state.suggestions)
    else words("history", "搜过", state.history.take(9)) + words("hot", "大家在搜", state.hot.map { it.keyword }.distinct())
  return key(state.submitted) {
    buildList {
      listOf(SearchCategory.VIDEO, SearchCategory.BANGUMI, SearchCategory.DRAMA, SearchCategory.LIVE).forEach { category ->
        val loader = remember(category) { model.loader(category, state.submitted) }
        val found by loader.state.collectAsStateWithLifecycle()
        LaunchedEffect(loader) { if (found.items.isEmpty()) loader.refresh() }
        val items = found.items.mapNotNull { item ->
          when (item) {
            is FeedCard -> item.pad(open)
            is SpaceContentCard -> item.pad(open)
            is LiveSearchRoom -> item.pad(open)
            else -> null
          }
        }.distinctBy(PadItem::id)
        val poster = category == SearchCategory.BANGUMI || category == SearchCategory.DRAMA
        if (items.isNotEmpty()) add(PadShelf("found${category.name}", category.label, items, if (poster) ShelfKind.POSTER else ShelfKind.COVER, more = loader::loadMore))
      }
    }
  }
}

@Composable
internal fun PadSearchPage(model: SearchViewModel, search: PadSearch, shelves: List<PadShelf>, focused: Boolean, start: Dp) {
  val state by model.state.collectAsStateWithLifecycle()
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxSize().padding(start = start)) {
    Column(Modifier.width(KEYBOARD.dp).fillMaxHeight().padding(top = 44.dp, bottom = 28.dp), Arrangement.spacedBy(14.dp)) {
      Row(Modifier.fillMaxWidth().height(46.dp).background(colors.onSurface.copy(alpha = .08f), CircleShape).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        Text(state.query.ifEmpty { "输拼音或首字母" }, color = if (state.query.isEmpty()) colors.onSurfaceVariant else colors.onSurface, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.StartEllipsis)
      }
      Keyboard(search.spot, focused && !search.aside)
    }
    Box(Modifier.weight(1f).fillMaxHeight()) {
      if (shelves.isEmpty() && state.submitted.isNotBlank()) Spinner(Modifier.align(Alignment.Center))
      Shelves(shelves, search.cursor, focused && search.aside, start = 34f, top = 34f, modifier = Modifier.clipToBounds())
    }
  }
}

@Composable
private fun Keyboard(spot: KeySpot, focused: Boolean) {
  val colors = MaterialTheme.colorScheme
  val action = spot.row == KeyRows.size
  // 选中块在键之间滑动，走到下面的宽键时自己变宽。
  val x = animateFloatAsState((if (action) spot.action * 2 else spot.column).toFloat(), motionTween(), label = "x")
  val y = animateFloatAsState(spot.row.toFloat(), motionTween(), label = "y")
  val wide = animateFloatAsState(if (action) 2f else 1f, motionTween(), label = "wide")
  val on = animateFloatAsState(if (focused) 1f else .16f, motionTween(Pace.TOUCH), label = "on")
  Column(Modifier.fillMaxWidth().drawBehind {
    val cell = Size(size.width / 6, size.height / (KeyRows.size + 1))
    val gap = 3.dp.toPx()
    val area = Size(cell.width * wide.value - gap * 2, cell.height - gap * 2)
    drawRoundRect(colors.onSurface, Offset(x.value * cell.width + gap, y.value * cell.height + gap), area, CornerRadius(12.dp.toPx()), alpha = on.value)
  }) {
    KeyRows.forEachIndexed { row, keys -> Row(Modifier.fillMaxWidth().height(CELL.dp)) { keys.forEachIndexed { column, key -> Key(key.uppercase(), focused && spot.row == row && spot.column == column, Modifier.weight(1f)) } } }
    Row(Modifier.fillMaxWidth().height(CELL.dp)) { Actions.forEachIndexed { index, label -> Key(label, focused && spot.action == index, Modifier.weight(1f)) } }
  }
}

@Composable
private fun Key(label: String, on: Boolean, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val ink by animateColorAsState(if (on) colors.surface else colors.onSurface, motionTween(Pace.TOUCH), label = "key")
  Box(modifier.fillMaxHeight(), contentAlignment = Alignment.Center) { Text(label, color = ink, style = MaterialTheme.typography.titleSmall) }
}

private const val KEYBOARD = 264
private const val CELL = 46
