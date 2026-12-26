package com.biliss.feature.library

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.AccountMessage
import com.biliss.core.design.FollowKeyboard
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.LocalOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** 能直接回复的只有评论类消息；系统通知和点赞没有目标。 */
internal val AccountMessage.repliable: Boolean
  get() = oid > 0 && parentId > 0

/** 不离开消息页就回一句；发送失败时文字还在，可以再试。 */
@Composable
internal fun QuickReply(message: AccountMessage, scope: CoroutineScope, drafts: MutableMap<Long, String>, onSend: suspend (android.content.Context, String) -> Unit) {
  val overlay = LocalOverlay.current
  val context = LocalContext.current.applicationContext
  val focus = remember { FocusRequester() }
  var text by remember { mutableStateOf(drafts[message.id].orEmpty()) }
  var busy by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(120)
    focus.requestFocus()
  }
  // 键盘收下去就是不写了；没发出去的字下次打开还在。
  FollowKeyboard({ busy }) { overlay.dismiss() }
  val send = {
    if (text.isNotBlank() && !busy) {
      busy = true
      scope.attempt(overlay) {
        onSend(context, text.trim())
        drafts -= message.id
        overlay.dismiss()
        overlay.toast("已回复 ${message.userName}")
      }.invokeOnCompletion { busy = false }
    }
  }
  Text("回复 @${message.userName}", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
  if (message.content.isNotBlank()) Text(message.content, Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
  InputField(text, { text = it.take(1_000); drafts[message.id] = text }, "说点什么", Modifier.fillMaxWidth().padding(vertical = 12.dp).focusRequester(focus), singleLine = false)
  InkButton(if (busy) "正在发送" else "发送", { send() }, Modifier.fillMaxWidth(), enabled = text.isNotBlank() && !busy)
}
