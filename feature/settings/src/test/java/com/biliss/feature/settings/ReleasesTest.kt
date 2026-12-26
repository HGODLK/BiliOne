package com.biliss.feature.settings

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReleasesTest {
  private val repository = "someone/some-app"

  private fun release(tag: String, file: String = "${tag.removePrefix("v")}.apk", folder: String = tag, from: String = repository, draft: Boolean = false, state: String = "uploaded") = JSONObject()
    .put("tag_name", tag).put("draft", draft).put("body", " 修了些问题 ")
    .put("assets", JSONArray().put(JSONObject().put("name", file).put("size", 10).put("state", state).put("browser_download_url", "https://github.com/$from/releases/download/$folder/$file")))

  @Test fun 版本号按数字比不按文字比() {
    val versions = listOf("0.10.0", "0.2.9", "v1.0.0-麦香鱼", "0.2.10").map { AppVersion.parse(it)!! }
    assertEquals(listOf("0.2.9", "0.2.10", "0.10.0", "1.0.0"), versions.sorted().map { it.core })
    assertEquals("1.0.0-麦香鱼", versions[2].label)
    listOf("1.0", "latest", "1.0.0.0", "").forEach { assertNull(it, AppVersion.parse(it)) }
  }

  @Test fun 只认官方仓库里对得上的正式安装包() {
    assertEquals("0.7.0", parseRelease(release("v0.7.0", "BiliOne-v0.7.0.apk"), repository)?.version?.label)
    assertNull(parseRelease(release("v0.7.0", "BiliOne-v0.6.0.apk"), repository))
    val good = parseRelease(release("v0.2.0", "0.2.0-麦香鱼.apk"), repository)!!
    assertEquals("0.2.0-麦香鱼", good.version.label)
    assertEquals("修了些问题", good.note)
    assertTrue(good.gatewayUrl.endsWith("/${good.url}"))
    assertNull("草稿", parseRelease(release("v0.2.0", draft = true), repository))
    assertNull("别人的仓库", parseRelease(release("v0.2.0", from = "other/app"), repository))
    assertNull("别的版本的文件", parseRelease(release("v0.2.0", "0.3.0.apk"), repository))
    assertNull("放错目录", parseRelease(release("v0.2.0", folder = "v0.1.0"), repository))
    assertNull("调试包", parseRelease(release("v0.2.0", "0.2.0-debug.apk"), repository))
    assertNull("没传完", parseRelease(release("v0.2.0", state = "new"), repository))
  }

  @Test fun 翻完所有页再挑最新的() {
    val pages = listOf(List(100) { release("v0.1.$it") }, listOf(release("v0.3.0"), release("v0.2.0")))
    val asked = ArrayList<Int>()
    val best = latestRelease({ page -> asked += page; JSONArray(pages[page - 1]).toString() }, repository)
    assertEquals("0.3.0", best?.version?.core)
    assertEquals(listOf(1, 2), asked)
    assertNull(latestRelease({ "[]" }, repository))
  }

  @Test fun 只在刚打开又没操作时弹且三天一次() {
    val wall = 1_000_000_000_000L
    assertTrue(mayOffer(100, 200, wall, 0))
    assertFalse("操作过", mayOffer(null, 200, wall, 0))
    assertFalse("过了五秒", mayOffer(100, 100 + OpeningMillis, wall, 0))
    assertFalse("三天内弹过", mayOffer(100, 200, wall, wall - ReminderMillis + 1))
    assertTrue("满三天", mayOffer(100, 200, wall, wall - ReminderMillis))
  }

  @Test fun 仓库没填时不启用() {
    assertEquals(ReleasePage != "https://github.com//releases", UpdatesEnabled)
  }
}
