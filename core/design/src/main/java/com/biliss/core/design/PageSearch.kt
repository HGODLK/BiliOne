package com.biliss.core.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionLerp
import com.biliss.core.motion.motionTween
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** 页内搜索开没开、搜的什么。换了条件的结果由页面自己取。 */
@Stable
class PageSearchState(query: String) {
  var open by mutableStateOf(query.isNotBlank())
    internal set
  var text by mutableStateOf(query)
    internal set

  fun close() {
    text = ""
    open = false
  }

  companion object {
    val Saver = listSaver<PageSearchState, Any>({ listOf(it.text, it.open) }, { PageSearchState(it[0] as String).apply { open = it[1] as Boolean } })
  }
}

/** [onChange] 在停止输入片刻以后才叫；点叉清空时马上叫。 */
@Composable
fun rememberPageSearch(query: String = "", wait: Long = 450, onChange: (String) -> Unit): PageSearchState {
  val state = rememberSaveable(saver = PageSearchState.Saver) { PageSearchState(query) }
  val change by rememberUpdatedState(onChange)
  LaunchedEffect(state) {
    var last = state.text.trim()
    snapshotFlow { state.text.trim() }.collectLatest { word ->
      if (word == last) return@collectLatest
      if (word.isNotEmpty()) delay(wait)
      last = word
      change(word)
    }
  }
  return state
}

/**
 * 右下角的页内搜索，搬自 MusicOne 歌单页：圆按钮原地往左长成输入框，放大镜一直停在最左边，
 * 长好了才弹键盘，跟着键盘升上去；点叉清空并收回。[above] 是叠在它上面的别的按钮。
 */
@Composable
fun BoxScope.PageSearch(state: PageSearchState, label: String, visible: Boolean = true, keyboard: KeyboardType = KeyboardType.Unspecified, onSubmit: () -> Unit = {}, above: (@Composable ColumnScope.() -> Unit)? = null) {
  val grown = remember { Animatable(if (state.open) 1f else 0f) }
  val focus = remember { FocusRequester() }
  val ime = LocalSoftwareKeyboardController.current
  val bars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val typed = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
  val bottom by animateDpAsState(maxOf(bars, typed) + SearchEdge, motionTween(Pace.FIELD_CLOSE), label = "searchBottom")
  // 从别的页面回来时它已经开着，不再抢一次焦点。
  val asked = remember { booleanArrayOf(false) }
  LaunchedEffect(state.open) {
    if (state.open) {
      if (!asked[0]) return@LaunchedEffect grown.snapTo(1f)
      grown.animateTo(1f, motionTween(Pace.FIELD_OPEN))
      runCatching { focus.requestFocus() }
      withFrameNanos { }
      ime?.show()
    } else {
      ime?.hide()
      grown.animateTo(0f, motionTween(Pace.FIELD_CLOSE))
    }
  }
  if (state.open) BackHandler { state.close() }
  val colors = MaterialTheme.colorScheme
  FloatingGlass(Modifier.align(Alignment.BottomEnd).offset { IntOffset(0, -bottom.roundToPx()) }.padding(end = SearchEdge), bottom = true) {
    Column(Modifier, Arrangement.spacedBy(Gap.M), Alignment.End) {
      above?.invoke(this)
      Sinking(visible) {
        Box(Modifier.layout { measurable, constraints ->
          val width = motionLerp(SearchSmall.toPx(), SearchWide.toPx(), grown.value).roundToInt()
          val child = measurable.measure(Constraints.fixed(width, SearchSmall.roundToPx()))
          layout(width, child.height) { child.place(0, 0) }
        }.glass(CircleShape, GlassTone.BAR)) {
          Box(Modifier.size(SearchSmall).then(if (state.open) Modifier else Modifier.pressable { asked[0] = true; state.open = true }), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Search, if (state.open) null else label, Modifier.size(21.dp), tint = colors.onSurfaceVariant)
          }
          val present by remember { derivedStateOf { state.open || grown.value > 0f } }
          if (present) Row(Modifier.fillMaxSize().padding(start = SearchSmall).graphicsLayer {
            alpha = ((grown.value - .18f) / .82f).coerceIn(0f, 1f)
            translationX = (1f - grown.value) * 8.dp.toPx()
          }, verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(state.text, { state.text = it }, Modifier.weight(1f).padding(end = 10.dp).focusRequester(focus), enabled = state.open, singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary),
              keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { ime?.hide(); onSubmit() })) { field ->
              Box(contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                field()
              }
            }
            Box(Modifier.size(44.dp).pressable(enabled = state.open) { state.close() }, contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.Close, "关闭搜索", Modifier.size(19.dp), tint = colors.onSurface)
            }
          }
        }
      }
    }
  }
}

private val SearchSmall = 52.dp
private val SearchWide = 236.dp
private val SearchEdge = 20.dp
