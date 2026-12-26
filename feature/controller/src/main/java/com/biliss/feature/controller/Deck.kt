package com.biliss.feature.controller

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.biliss.core.design.PadKey

/** 画面下方那块面板里换着用的一排选项。[items] 每次重新读，选过以后勾会跟着走。 */
@Stable
internal class PadBoard(val id: String, val title: String, val kind: ShelfKind = ShelfKind.WORDS, val items: () -> List<PadItem>)

/** 播放时面板的状态：平时什么都没有，下键出进度条和几个按钮，再进去是具体的选项。 */
@Stable
internal class PadDeck {
  var shown by mutableStateOf(false)
    private set
  /** 为 null 时是进度条和按钮那一层。 */
  var board by mutableStateOf<PadBoard?>(null)
    private set
  /** 光标在进度条上，左右就是快退快进。 */
  var onBar by mutableStateOf(false)
    private set
  private var nested = false
  val cursor = ShelfCursor()
  /** 每按一次加一，自动收起的倒计时据此重来。 */
  var touches by mutableIntStateOf(0)

  fun main(bar: Boolean) {
    board = null
    nested = false
    onBar = bar
    shown = true
  }

  fun open(next: PadBoard) {
    nested = shown && board == null
    board = next
    onBar = false
    shown = true
    cursor.select(next.id, next.items().indexOfFirst(PadItem::chosen).coerceAtLeast(0))
  }

  fun hide() {
    shown = false
  }

  /** 退一层；已经只剩画面时返回 false。 */
  fun back(): Boolean {
    if (!shown) return false
    if (nested) main(false) else hide()
    return true
  }

  fun bar(on: Boolean) {
    onBar = on
  }
}

/** 播放时某个键该干什么；和界面分开写，规矩一眼看得完。 */
internal enum class StageAct { NONE, CLOSE, BACK, SEEK_BACK, SEEK_AHEAD, HOLD, TOGGLE, SHOW, SHOW_MENU, HIDE, TO_BAR, TO_BUTTONS, MOVE, PICK, RETRY }

internal fun stageAct(key: PadKey, shown: Boolean, board: Boolean, onBar: Boolean, live: Boolean, failed: Boolean): StageAct = when {
  key == PadKey.BACK -> if (shown) StageAct.BACK else StageAct.CLOSE
  failed && key == PadKey.OK && !shown -> StageAct.RETRY
  key == PadKey.MENU -> if (shown && board) StageAct.HIDE else if (live) StageAct.SHOW else StageAct.SHOW_MENU
  !shown -> when (key) {
    PadKey.LEFT -> if (live) StageAct.NONE else StageAct.SEEK_BACK
    PadKey.RIGHT -> if (live) StageAct.NONE else StageAct.SEEK_AHEAD
    PadKey.OK -> if (live) StageAct.SHOW else StageAct.HOLD
    else -> StageAct.SHOW
  }
  board -> if (key == PadKey.OK) StageAct.PICK else if (key == PadKey.LEFT || key == PadKey.RIGHT) StageAct.MOVE else StageAct.NONE
  onBar -> when (key) {
    PadKey.LEFT -> StageAct.SEEK_BACK
    PadKey.RIGHT -> StageAct.SEEK_AHEAD
    PadKey.OK -> StageAct.TOGGLE
    PadKey.DOWN -> StageAct.TO_BUTTONS
    else -> StageAct.HIDE
  }
  else -> when (key) {
    PadKey.OK -> StageAct.PICK
    PadKey.UP -> if (live) StageAct.HIDE else StageAct.TO_BAR
    PadKey.DOWN -> StageAct.NONE
    else -> StageAct.MOVE
  }
}
