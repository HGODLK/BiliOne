package com.biliss.core.playerui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.biliss.core.player.RecentVideo
import com.biliss.core.player.RecentVideoStore
import kotlinx.coroutines.delay

/** 放着的时候隔几秒记一次看到哪，换到控制器模式时接着用。[item] 给出除进度以外的资料，[key] 变了就换下一条。 */
@Composable
fun RememberRecent(controller: PlayerController, key: Any?, item: () -> RecentVideo?) {
  val store = RecentVideoStore.get(LocalContext.current)
  val owned = controller.ownedSnapshot() != null
  val latest by rememberUpdatedState(item)
  if (key == null || !owned) return
  val save = remember(key) {
    fun() {
      val clock = controller.clock
      latest()?.let { store.remember(it.copy(positionMs = if (controller.ended) clock.durationMs else clock.positionMs, durationMs = clock.durationMs)) }
    }
  }
  DisposableEffect(save) { onDispose { save() } }
  LaunchedEffect(save) {
    // 进程可能随时被回收，播放中定时存一次。
    while (true) {
      save()
      delay(5_000)
    }
  }
}
