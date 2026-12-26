package com.biliss.app

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.design.BilissTheme
import com.biliss.core.design.ControllerMode
import com.biliss.core.motion.FixedMotionDurationScale
import com.biliss.core.motion.MotionPreferences
import com.biliss.core.motion.pageOrientation
import com.biliss.core.motion.showPageBars
import com.biliss.core.player.PlayerEngine
import com.biliss.core.settings.SettingsStore
import com.biliss.core.settings.ThemeMode
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    requestedOrientation = pageOrientation(resources.configuration.smallestScreenWidthDp)
    ControllerMode.restore(this)
    if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
      ControllerMode.allowKeyboard = true
      DebugCommands.accept(intent)
    }
    // 动效时长经过专门调校，不跟随系统开发者选项里的动画倍率。
    val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(FixedMotionDurationScale, lifecycle)
    setContent(recomposer) {
      val settings by SettingsStore.get(this).state.collectAsStateWithLifecycle()
      LaunchedEffect(settings.reduceMotion) { MotionPreferences.reduceMotion = settings.reduceMotion }
      LaunchedEffect(settings.themeMode) { syncNightMode(settings.themeMode) }
      val width = LocalConfiguration.current.smallestScreenWidthDp
      // 控制器模式固定横着、不要系统栏；回到触屏再按手机和平板各自的规矩来。
      LaunchedEffect(width, ControllerMode.active) {
        requestedOrientation = if (ControllerMode.active) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else pageOrientation(width)
        if (ControllerMode.active) WindowCompat.getInsetsController(window, window.decorView).run {
          systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
          hide(WindowInsetsCompat.Type.systemBars())
        } else window.showPageBars(width)
      }
      // 首屏稳定后先建好播放器，第一次打开视频时不占用转场帧。
      LaunchedEffect(Unit) {
        delay(1_200)
        PlayerEngine.get(this@MainActivity).player
      }
      BilissTheme(settings) { AppRoot() }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) DebugCommands.accept(intent)
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val typing = ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    return ControllerMode.dispatch(event, typing, { super.dispatchKeyEvent(it) }) { onBackPressedDispatcher.onBackPressed() }
  }

  override fun onStart() {
    super.onStart()
    PlayerEngine.get(this).enterForeground()
  }

  override fun onPause() {
    super.onPause()
    if (!isChangingConfigurations) PlayerEngine.get(this).prepareBackground()
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) PlayerEngine.get(this).enterBackground()
  }

  /** 应用里固定了深浅色时告诉系统，下次冷启动的底色才对得上。 */
  private fun syncNightMode(mode: ThemeMode) {
    if (Build.VERSION.SDK_INT < 31) return
    getSystemService(UiModeManager::class.java).setApplicationNightMode(when (mode) {
      ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
      ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
      ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
    })
  }
}
