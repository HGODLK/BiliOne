package com.biliss.core.bili

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoginParsingTest {
  private fun cookies(vararg names: String) = names.joinToString(",") { """{"name":"$it","value":"v-$it","http_only":1,"secure":1,"expires":4102444800}""" }

  @Test fun 电视扫码和短信登录的凭据都能认() {
    val tv = parseLoginGrant(JSONObject("""{"access_token":"a","refresh_token":"r","expires_in":60,"cookie_info":{"cookies":[${cookies("SESSDATA", "bili_jct", "DedeUserID")}]}}"""))
    val sms = parseLoginGrant(JSONObject("""{"token_info":{"access_token":"a","refresh_token":"r","expires_in":60},"cookie_info":{"cookies":[${cookies("SESSDATA", "bili_jct", "DedeUserID")}]}}"""))
    listOf(tv, sms).forEach {
      assertEquals("a", it.accessToken)
      assertEquals("r", it.refreshToken)
      assertEquals(listOf("SESSDATA", "bili_jct", "DedeUserID"), it.cookies.map { cookie -> cookie.name })
      assertTrue(it.cookies.all { cookie -> cookie.httpOnly && cookie.secure && cookie.domain == "bilibili.com" })
    }
  }

  @Test fun 网页凭据不全就当作没有() {
    assertTrue(parseLoginGrant(JSONObject("""{"access_token":"a","cookie_info":{"cookies":[${cookies("SESSDATA", "bili_jct")}]}}""")).cookies.isEmpty())
    val none = parseLoginGrant(JSONObject("""{"access_token":"a"}"""))
    assertTrue(none.cookies.isEmpty())
    assertEquals("a", none.accessToken)
  }

  @Test fun 人机验证的题目从网址或字段里取() {
    val expected = LoginCaptcha("g", "c", "t")
    assertEquals(expected, parseLoginCaptcha(JSONObject("""{"recaptcha_url":"https://example.com/h5?gee_gt=g&gee_challenge=c&recaptcha_token=t"}""")))
    assertEquals(expected, parseLoginCaptcha(JSONObject("""{"gee_gt":"g","gee_challenge":"c","recaptcha_token":"t"}""")))
    assertNull(parseLoginCaptcha(JSONObject("""{"gee_gt":"g"}""")))
    assertNull(parseLoginCaptcha(null))
  }

  @Test fun 平板端和电视端各用各的标识签名() {
    val params = mapOf("b" to "2", "a" to "1")
    val tv = AppSigner.locallySignedParams(params)
    val tablet = AppSigner.locallySignedParams(params, tablet = true)
    assertFalse(tv["appkey"] == tablet["appkey"])
    assertFalse(tv["sign"] == tablet["sign"])
    assertEquals("同样的内容签出来不变", tablet["sign"], AppSigner.locallySignedParams(params, tablet = true)["sign"])
    assertTrue(tablet["sign"]!!.matches(Regex("[0-9a-f]{32}")))
  }
}
