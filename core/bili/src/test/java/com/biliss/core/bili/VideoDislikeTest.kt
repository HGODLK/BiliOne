package com.biliss.core.bili

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoDislikeTest {
  @Test fun 接口里零是点踩一是撤回() {
    assertEquals("0", BiliVideoApi.dislikeParams(1, true, "t", false)["dislike"])
    assertEquals("1", BiliVideoApi.dislikeParams(1, false, "t", false)["dislike"])
    assertEquals("android_hd", BiliVideoApi.dislikeParams(1, true, "t", true)["mobi_app"])
  }

  @Test fun 互动状态里带着点踩() {
    assertTrue(parseVideoEngagement(JSONObject("""{"like":false,"dislike":true,"coin":0,"favorite":false}""")).disliked)
    assertFalse(parseVideoEngagement(JSONObject("""{"like":true,"coin":0,"favorite":false}""")).disliked)
  }
}
