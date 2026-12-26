package com.biliss.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.InkButton
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.OverlayState
import com.biliss.core.design.SoftButton
import com.biliss.core.design.soft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class UpdateState(val latest: Release? = null, val checking: Boolean = false, val checked: Boolean = false, val failed: Boolean = false, val offer: Release? = null)

/** 检查更新的唯一一份状态：打开应用时自动查，“关于”里手动查。仓库还没填就什么都不做。 */
internal class Updates private constructor(context: Context) {
  private val store = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
  private val installed = AppVersion.parse(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _state = MutableStateFlow(UpdateState())
  val state = _state.asStateFlow()
  private var job: Job? = null
  private var openedAt: Long? = null

  /** 刚打开应用；只有接下来几秒、而且还没碰过屏幕，才会弹。 */
  fun opened() {
    if (!UpdatesEnabled) return
    openedAt = SystemClock.elapsedRealtime()
    check(automatic = true)
  }

  /** 用户开始操作或切到后台，这次就不弹了。 */
  fun busy() {
    openedAt = null
  }

  fun check(automatic: Boolean = false) {
    if (!UpdatesEnabled || job?.isActive == true) return
    job = scope.launch {
      _state.update { it.copy(checking = true, failed = false) }
      try {
        val newer = withContext(Dispatchers.IO) { latestRelease() }?.takeIf { installed != null && it.version > installed }
        _state.update { it.copy(latest = newer, checked = true) }
        if (automatic && newer != null && mayOffer(openedAt, SystemClock.elapsedRealtime(), System.currentTimeMillis(), store.getLong("last_shown_at", 0L))) {
          // 所有版本共用一个时间，更高的版本也不能绕过三天的间隔。
          store.edit().putLong("last_shown_at", System.currentTimeMillis()).apply()
          openedAt = null
          _state.update { it.copy(offer = newer) }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _state.update { it.copy(failed = true) }
      }
      _state.update { it.copy(checking = false) }
    }
  }

  fun offered() = _state.update { it.copy(offer = null) }

  companion object {
    @Volatile private var shared: Updates? = null

    fun get(context: Context) = shared ?: synchronized(this) { shared ?: Updates(context.applicationContext).also { shared = it } }
  }
}

/** 打开应用后的 [OpeningMillis] 内、没有操作过、离上次弹出满三天才弹。 */
internal fun mayOffer(openedAt: Long?, now: Long, wall: Long, lastShown: Long): Boolean =
  openedAt != null && now - openedAt in 0 until OpeningMillis && (lastShown == 0L || wall - lastShown >= ReminderMillis)

internal const val OpeningMillis = 5_000L
internal const val ReminderMillis = 72L * 60 * 60 * 1_000

/** 包在触屏界面外面，负责开屏那一次自动检查。 */
@Composable
fun UpdateHost(version: String, content: @Composable () -> Unit) {
  if (!UpdatesEnabled) return content()
  val context = LocalContext.current
  val updates = remember { Updates.get(context) }
  val overlay = LocalOverlay.current
  val state by updates.state.collectAsStateWithLifecycle()
  LifecycleEventEffect(Lifecycle.Event.ON_START) { updates.opened() }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { updates.busy() }
  LaunchedEffect(state.offer) {
    val release = state.offer ?: return@LaunchedEffect
    updates.offered()
    if (!overlay.open) overlay.offer(release, version, context)
  }
  Box(Modifier.fillMaxSize().pointerInput(updates) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); updates.busy() } }) { content() }
}

/** “关于”里的一行。 */
@Composable
internal fun UpdateRow(scope: SettingsScope) {
  if (!UpdatesEnabled) return
  val updates = remember { Updates.get(scope.context) }
  val state by updates.state.collectAsStateWithLifecycle()
  val latest = state.latest
  ActionRow("版本更新", when {
    state.checking -> "正在检查"
    latest != null -> "有新版本 ${latest.version.label}"
    state.failed -> "没查到，检查网络后再试"
    state.checked -> "已经是最新版"
    else -> "当前版本 ${scope.version}"
  }, if (latest != null) "查看" else "检查", !state.checking) { if (latest != null) scope.overlay.offer(latest, scope.version, scope.context) else updates.check() }
}

private fun OverlayState.offer(release: Release, version: String, context: Context) = panel() { UpdatePanel(release, version, this@offer, context) }

@Composable
internal fun ColumnScope.UpdatePanel(release: Release, version: String, overlay: OverlayState, context: Context) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Text("发现新版本 ${release.version.label}", Modifier.padding(horizontal = 12.dp).padding(top = 6.dp), style = MaterialTheme.typography.titleLarge)
  Text("当前版本 $version", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = muted, style = MaterialTheme.typography.bodySmall)
  Text(release.note.ifBlank { "这一版没有写说明" }, Modifier.padding(vertical = 10.dp).fillMaxWidth().weight(1f, fill = false).heightIn(max = 300.dp).soft(RoundedCornerShape(Corner.Card)).verticalScroll(rememberScrollState()).padding(14.dp),
    style = MaterialTheme.typography.bodyMedium)
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.S)) {
    SoftButton("稍后", overlay::dismiss, Modifier.weight(1f))
    SoftButton("GitHub", { overlay.dismiss(); context.browse(ReleasePage, overlay) }, Modifier.weight(1f))
  }
  InkButton("获取下载", { overlay.dismiss(); context.browse(release.gatewayUrl, overlay) }, Modifier.fillMaxWidth().padding(top = Gap.S))
}

/** 下载交给浏览器。 */
private fun Context.browse(url: String, overlay: OverlayState) {
  try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (_: ActivityNotFoundException) {
    overlay.toast("没有能打开下载链接的浏览器")
  }
}
