package dev.openbili.webdemo.baselineprofile

import android.util.Log
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Startup Profile: captures only the cold-start path, which the baseline profile tooling extracts
 * into the release startup-profile input, which AGP merges into the release ART profile used for
 * DEX layout.
 *
 * Scenarios: cold start -> home framework first frame -> home first-screen content.
 * All selectors are existing UI text / a11y nodes; no testTag was added, no coordinates are used.
 */
@RunWith(AndroidJUnit4::class)
class StartupProfileGenerator {
  @get:Rule val baselineProfileRule = BaselineProfileRule()

  private companion object {
    const val COVERAGE_TAG = "BiliOneProfileCoverage"
  }

  @Test
  fun captureStartupProfile() {
    baselineProfileRule.collect(
      packageName = "io.github.shuyunr.bilione",
      includeInStartupProfile = true,
    ) {
      // 冷启动：回到桌面后重新启动应用。
      pressHome()
      startActivityAndWait()

      // 首页框架首帧：静态分区胶囊（推荐/动态/热门/直播）出现即视为框架已绘制。
      val homeFrameworkVisible = device.wait(Until.hasObject(By.text("推荐")), 5_000)
      record("首页框架", homeFrameworkVisible)

      // 首页首屏内容：优先使用现有 feed 网格资源 ID；当前 Compose 无障碍树未暴露
      // testTag 时，退回到首个卡片尺寸的可点击节点，不依赖标题或屏幕坐标。
      val feedGridVisible = device.wait(Until.hasObject(By.res("feed_grid")), 20_000)
      if (feedGridVisible) {
        record("首页首屏内容", true)
      } else {
        val deadline = System.nanoTime() + 20_000_000_000L
        var firstCardVisible = false
        while (System.nanoTime() < deadline) {
          firstCardVisible =
            runCatching {
              device
                .findObjects(By.clazz("android.view.View").clickable(true).focusable(true))
                .any { candidate ->
                  runCatching {
                    val bounds = candidate.visibleBounds
                    bounds.width() > 400 && bounds.height() > 250
                  }.getOrDefault(false)
                }
            }.getOrDefault(false)
          if (firstCardVisible) break
          Thread.sleep(250)
        }
        record("首页首屏内容", firstCardVisible)
      }
    }
  }

  private fun record(entry: String, reached: Boolean) {
    Log.i(
      COVERAGE_TAG,
      "入口=$entry 结果=${if (reached) "到达" else "未到达"}",
    )
  }
}
