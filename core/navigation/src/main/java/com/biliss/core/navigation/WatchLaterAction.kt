package com.biliss.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliVideoApi
import com.biliss.core.bili.WatchLater
import com.biliss.core.design.OverlayState
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 在菜单显示时才查，关闭菜单不取消已提交的操作。控制器传入自己的按键处理和生命周期。 */
@Composable
fun watchLaterAction(id: String, scope: CoroutineScope, overlay: OverlayState, login: () -> Unit): Pair<String, () -> Unit> {
  val user by AccountCenter.user.collectAsState()
  val mid = user.mid
  if (id.isBlank() || id.toLongOrNull()?.let { it <= 0L } == true) return "视频编号无效" to {}
  if (!user.isLogin) return "加入稍后再看" to login
  val snapshot by WatchLater.state.collectAsState()
  var aid by remember(mid, id) { mutableStateOf(id.toLongOrNull()) }
  var failed by remember(mid, id) { mutableStateOf(false) }
  var retry by remember(mid, id) { mutableStateOf(0) }
  LaunchedEffect(mid, id, retry) {
    failed = false
    try {
      if (aid == null) aid = withContext(Dispatchers.IO) { BiliVideoApi.getVideoInfo(id)?.aid ?: error("没有这个视频") }
      withContext(Dispatchers.IO) { WatchLater.list(mid) }
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (_: Exception) {
      failed = true
    }
  }
  val video = aid
  val known = snapshot?.takeIf { it.mid == mid }
  if (failed) return "稍后再看 · 点按重试" to { retry++ }
  if (video == null || known == null) return "正在查询稍后再看" to {}
  val add = video !in known.ids
  return (if (add) "加入稍后再看" else "移出稍后再看") to {
    overlay.dismiss()
    scope.launch {
      try {
        withContext(Dispatchers.IO) { WatchLater.set(mid, video, add) }
        overlay.toast(if (add) "已加入稍后再看" else "已移出稍后再看")
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (error: Exception) {
        overlay.toast(error.userMessage("操作失败"))
      }
    }
  }
}

@Composable
fun PageStack<Route>.watchLaterAction(aid: Long, overlay: OverlayState) =
  watchLaterAction(aid.toString(), scope, overlay) {
    overlay.dismiss()
    requireLogin()
  }
