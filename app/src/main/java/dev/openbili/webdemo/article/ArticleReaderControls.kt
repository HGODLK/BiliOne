package dev.openbili.webdemo.article

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import dev.openbili.webdemo.ui.controlFocusOutline
import dev.openbili.webdemo.ui.isControlConfirmKey
import kotlinx.coroutines.launch

internal class ArticleReaderControls {
  val readerFocus = FocusRequester()
  var readerFocused by mutableStateOf(false)
  var returnVideoFocus: FocusRequester? = null

  fun restoreFocus() {
    val restored =
      returnVideoFocus?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true
    if (!restored) readerFocus.requestFocus()
  }
}

internal val LocalArticleReaderControls = compositionLocalOf<ArticleReaderControls?> { null }

/** 阅读态上下翻页，确认后进入正文内的卡片；卡片确认键仍由卡片本身处理。 */
@Composable
internal fun Modifier.articleReaderControls(
  controls: ArticleReaderControls,
  listState: LazyListState,
  enabled: Boolean,
): Modifier {
  val manager = LocalFocusManager.current
  val scope = rememberCoroutineScope()
  return focusRequester(controls.readerFocus)
    .onFocusChanged { controls.readerFocused = it.isFocused }
    .controlFocusOutline(
      RoundedCornerShape(16.dp),
      MaterialTheme.colorScheme.primary,
      includeDescendants = false,
    )
    .onPreviewKeyEvent { event ->
      if (!enabled || !controls.readerFocused) return@onPreviewKeyEvent false
      val native = event.nativeKeyEvent
      if (isControlConfirmKey(native.keyCode)) {
        if (event.type == KeyEventType.KeyUp) manager.moveFocus(FocusDirection.Enter)
        return@onPreviewKeyEvent true
      }
      if (event.type != KeyEventType.KeyDown || native.repeatCount > 0)
        return@onPreviewKeyEvent false
      val direction =
        when (native.keyCode) {
          KeyEvent.KEYCODE_DPAD_UP -> -1
          KeyEvent.KEYCODE_DPAD_DOWN -> 1
          else -> return@onPreviewKeyEvent false
        }
      scope.launch {
        val viewport =
          (listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset)
            .coerceAtLeast(1)
        listState.animateScrollBy(viewport * .82f * direction)
      }
      true
    }
    .focusable(enabled)
}
