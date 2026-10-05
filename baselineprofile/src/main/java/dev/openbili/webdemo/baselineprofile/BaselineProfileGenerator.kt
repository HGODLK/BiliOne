package dev.openbili.webdemo.baselineprofile

import android.util.Log
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Baseline Profile: covers the main user flows. All selectors are existing UI text /
 * contentDescription / a11y nodes (no testTag added, no hardcoded coordinates). Network-driven
 * steps are guarded so a slow/failed response degrades to fewer rules rather than aborting the
 * collection — the profile only records what actually executed.
 *
 * 覆盖冷启动、首页、公共分区、搜索浮层、番剧推荐页、我的/历史、设置和音乐播放页面。
 * 视频详情页在现有 nonMinifiedRelease 产物中会触发 ART VerifyError，故不进入；没有稳定无障碍节点的自绘控件不使用坐标表示。
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
  @get:Rule val baselineProfileRule = BaselineProfileRule()

  private companion object {
    const val COVERAGE_TAG = "BiliOneProfileCoverage"
  }

  @Test
  fun captureBaselineProfile() {
    baselineProfileRule.collect("io.github.shuyunr.bilione") {
      // 1. 冷启动 + 首页加载完成。
      pressHome()
      startActivityAndWait()
      waitForText("首页框架", "推荐", 5_000)
      val feedLoaded = waitForResource("首页首屏", "feed_grid", 20_000)

      // 2. 首页滚动。
      if (feedLoaded) {
        record("首页滚动手势", "feed_grid", scrollResource("feed_grid"))
      } else if (waitForScrollable("首页可滚动容器", 20_000)) {
        // Compose testTags are not exposed as resource IDs in this build; use the existing
        // accessibility scroll container as the fallback, never a screen coordinate.
        record("首页滚动手势", "scrollable(true)", scrollAny())
      }

      // 3. 分区切换：动态 -> 热门（含排行榜）-> 直播 -> 推荐。
      // 每一步都使用稳定的语义文本，并允许网络请求超时后继续采集后续本地 UI。
      val dynamicClicked = clickText("动态")
      record("动态分区点击", "text:动态", dynamicClicked)
      if (dynamicClicked) {
        waitForText("动态分区页面", "仅视频", 5_000)
        record("动态分区滚动手势", "feed_grid", scrollResource("feed_grid"))
      }
      val popularClicked = clickText("热门")
      record("热门分区点击", "text:热门", popularClicked)
      if (popularClicked) {
        waitForText("综合热门页面", "综合热门", 8_000)
        record("综合热门滚动手势", "popular_grid", scrollResource("popular_grid"))
        val rankingClicked = clickText("排行榜")
        record("排行榜入口点击", "text:排行榜", rankingClicked)
        if (rankingClicked) {
          waitForText("排行榜页面", "根据稿件内容质量、近期的数据综合展示，动态更新", 5_000)
          record("排行榜滚动手势", "popular_grid", scrollResource("popular_grid"))
          val popularTabClicked = clickText("综合热门")
          record("返回综合热门入口点击", "text:综合热门", popularTabClicked)
        }
      }
      val liveClicked = clickText("直播")
      record("直播分区点击", "text:直播", liveClicked)
      if (liveClicked) {
        waitForText("推荐直播页面", "推荐直播", 8_000)
        record("直播分区滚动手势", "live_home_grid", scrollResource("live_home_grid"))
      }
      val recommendClicked = clickText("推荐")
      record("返回推荐分区点击", "text:推荐", recommendClicked)
      if (recommendClicked) {
        waitForResource("返回推荐首屏", "feed_grid", 10_000)
        record("推荐分区滚动手势", "feed_grid", scrollResource("feed_grid"))
      }

      // 4. 搜索浮层：覆盖搜索入口、热搜/联想面板及关闭路径，不提交网络搜索。
      val searchClicked = clickText("搜索视频")
      record("搜索入口点击", "text:搜索视频", searchClicked)
      if (searchClicked) {
        val hotSearchVisible = waitForText("搜索热搜面板", "热搜", 5_000)
        val searchHistoryVisible =
          if (hotSearchVisible) false else waitForText("搜索历史面板", "搜索历史", 1_000)
        record("搜索浮层到达", "text:热搜 或 搜索历史", hotSearchVisible || searchHistoryVisible)
        device.pressBack()
        waitForDescription("搜索浮层关闭后返回首页", "打开音乐播放器", 3_000)
      }

      // 5. 番剧推荐页：进入公开推荐内容并等待页面标题出现，不打开详情或播放内容。
      val bangumiClicked = clickText("番剧")
      record("番剧根页点击", "text:番剧", bangumiClicked)
      if (bangumiClicked) {
        waitForText("番剧推荐页面", "本期推荐", 12_000)
      }

      // 6. 根页签：我的。只进入现有页面，不执行账号写操作。
      val myClicked = clickText("我的")
      record("我的根页点击", "text:我的", myClicked)
      if (myClicked) {
        waitForText("我的页面", "设置", 8_000)
        val historyClicked = clickText("历史记录")
        record("历史记录入口点击", "text:历史记录", historyClicked)
        if (historyClicked) {
          waitForText("历史记录页面", "历史记录", 5_000)
          record("历史记录滚动手势", "scrollable(true)", scrollAny())
        }
        val settingsClicked = clickText("设置")
        record("设置入口点击", "text:设置", settingsClicked)
        if (settingsClicked) {
          waitForText("设置页面", "播放与网络", 8_000)
          record("设置页面滚动手势", "scrollable(true)", scrollAny())
        }
      }

      // 回到首页后再采集音乐路径，避免根页签/子页的状态影响播放器入口。
      val homeClicked = clickText("首页")
      record("返回首页入口点击", "text:首页", homeClicked)
      waitForDescription("首页音乐入口", "打开音乐播放器", 5_000)

      // 7. 音乐界面：使用现有无障碍描述进入，并用现有“回到首页”退出。账号、收藏夹和
      // 网络内容不是 Profile 的前置条件；页面在未登录/空收藏夹状态也会完成框架绘制。
      if (waitForDescription("音乐播放器入口", "打开音乐播放器", 3_000)) {
        val musicClicked = clickDescription("打开音乐播放器")
        record("音乐播放器点击", "desc:打开音乐播放器", musicClicked)
        if (waitForText("音乐播放页面", "音乐播放", 8_000)) {
          if (waitForDescription("音乐页面返回按钮", "回到首页", 3_000)) {
            val musicHomeClicked = clickDescription("回到首页")
            record("音乐页面返回点击", "desc:回到首页", musicHomeClicked)
            waitForDescription("音乐页面返回首页", "打开音乐播放器", 5_000)
          }
        }
      }
    }
  }

  private fun MacrobenchmarkScope.clickText(text: String, timeoutMs: Long = 3_000): Boolean {
    if (!device.wait(Until.hasObject(By.text(text)), timeoutMs)) return false
    val node = device.findObject(By.text(text)) ?: return false
    return runCatching {
      (node.parent ?: node).click()
      true
    }.getOrDefault(false)
  }

  private fun MacrobenchmarkScope.waitForText(
    entry: String,
    text: String,
    timeoutMs: Long,
  ): Boolean =
    record(entry, "text:$text", device.wait(Until.hasObject(By.text(text)), timeoutMs))

  private fun MacrobenchmarkScope.waitForDescription(
    entry: String,
    description: String,
    timeoutMs: Long,
  ): Boolean =
    record(entry, "desc:$description", device.wait(Until.hasObject(By.desc(description)), timeoutMs))

  private fun MacrobenchmarkScope.waitForResource(
    entry: String,
    resourceName: String,
    timeoutMs: Long,
  ): Boolean =
    record(entry, "res:$resourceName", device.wait(Until.hasObject(By.res(resourceName)), timeoutMs))

  private fun MacrobenchmarkScope.waitForScrollable(entry: String, timeoutMs: Long): Boolean =
    record(entry, "scrollable(true)", device.wait(Until.hasObject(By.scrollable(true)), timeoutMs))

  private fun record(entry: String, selector: String, reached: Boolean): Boolean {
    Log.i(
      COVERAGE_TAG,
      "入口=$entry 结果=${if (reached) "到达" else "未到达"} 节点=$selector",
    )
    return reached
  }

  private fun MacrobenchmarkScope.clickDescription(
    description: String,
    timeoutMs: Long = 3_000,
  ): Boolean {
    if (!device.wait(Until.hasObject(By.desc(description)), timeoutMs)) return false
    val node = device.findObject(By.desc(description)) ?: return false
    return runCatching {
      (node.parent ?: node).click()
      true
    }.getOrDefault(false)
  }

  private fun MacrobenchmarkScope.scrollResource(
    resourceName: String,
    timeoutMs: Long = 3_000,
  ): Boolean {
    if (!device.wait(Until.hasObject(By.res(resourceName)), timeoutMs)) return scrollAny()
    return runCatching {
      device.findObject(By.res(resourceName))?.scroll(Direction.DOWN, 1.0f) ?: false
    }.getOrDefault(false)
  }

  private fun MacrobenchmarkScope.scrollAny(): Boolean =
    runCatching {
      device.findObjects(By.scrollable(true)).firstOrNull()?.scroll(Direction.DOWN, 1.0f)
        ?: false
    }.getOrDefault(false)
}
