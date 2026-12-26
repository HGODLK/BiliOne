package com.biliss.core.bili

import android.util.Base64
import android.util.Log
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import org.json.JSONObject

/** 登录成功拿到的全部凭据：网页接口用的 Cookie，和看 IP 属地要的移动端凭据。 */
class LoginGrant(val cookies: List<Cookie>, val accessToken: String, val refreshToken: String, val expiresInSeconds: Long)

/** 人机验证的题目和答案。 */
data class LoginCaptcha(val gt: String, val challenge: String, val token: String)

data class LoginProof(val challenge: String, val validate: String, val seccode: String) {
  val complete: Boolean
    get() = challenge.isNotBlank() && validate.isNotBlank() && seccode.isNotBlank()
}

sealed interface SmsSendResult {
  data class Sent(val key: String) : SmsSendResult
  data class NeedCaptcha(val captcha: LoginCaptcha) : SmsSendResult
}

/** 登录过程只记阶段和状态码；号码、验证码、凭据和响应正文一律不记。 */
object AuthLog {
  fun event(stage: String, code: Int? = null) {
    runCatching { Log.i("BiliAuth", "stage=$stage" + (code?.let { " code=$it" } ?: "")) }
  }
}

/** 短信验证码登录，走平板端接口。设备标识用这台设备已有的那一个。 */
object BiliSmsApi {
  private val session = UUID.randomUUID().toString().replace("-", "")
  private val device: String
    get() = BiliHttpClient.cookieValue("buvid3").orEmpty()

  private fun headers() = mapOf("buvid" to device, "env" to "prod", "app-key" to "android_hd",
    "User-Agent" to "Mozilla/5.0 BiliDroid/2.0.1 os/android model/android_hd mobi_app/android_hd build/2001100 channel/master")

  private fun common(country: String, phone: String) = mapOf("build" to "2001100", "buvid" to device, "c_locale" to "zh_CN", "channel" to "master", "cid" to country,
    "disable_rcmd" to "0", "local_id" to device, "login_session_id" to session, "mobi_app" to "android_hd", "platform" to "android", "s_locale" to "zh_CN",
    "statistics" to """{"appId":5,"platform":3,"version":"2.0.1","abtest":""}""", "tel" to phone)

  /** 发验证码；要先过人机验证时把题目交回去，答完带着 [proof] 再发一次。 */
  fun send(country: String, phone: String, token: String = "", proof: LoginProof? = null): SmsSendResult {
    val answer = if (proof == null) emptyMap() else mapOf("gee_challenge" to proof.challenge, "gee_seccode" to proof.seccode, "gee_validate" to proof.validate, "recaptcha_token" to token)
    val json = request(if (proof == null) "sms_send" else "sms_verified_send") {
      BiliHttpClient.postAppForm("https://passport.bilibili.com/x/passport-login/sms/send", AppSigner.tabletParams(common(country, phone) + answer), headers())
    }
    val code = json.optInt("code", -1)
    val data = json.optJSONObject("data")
    val key = data?.optString("captcha_key").orEmpty()
    if (code == 0 && data?.optString("recaptcha_url").isNullOrBlank() && key.isNotBlank()) return SmsSendResult.Sent(key)
    parseLoginCaptcha(data)?.let { return SmsSendResult.NeedCaptcha(it) }
    check(code == 0 || code == -105) { json.optString("message").ifBlank { "验证码没发出去，请重试" } }
    val pre = request("captcha_pre") { BiliHttpClient.postAppForm("https://passport.bilibili.com/x/safecenter/captcha/pre", emptyMap(), headers()) }
    return SmsSendResult.NeedCaptcha(checkNotNull(parseLoginCaptcha(pre.optJSONObject("data"))) { pre.optString("message").takeIf { it.isNotBlank() && it != "0" } ?: "人机验证没取到，请重新获取验证码" })
  }

  fun login(country: String, phone: String, code: String, key: String): LoginGrant {
    val answer = request("login_key") { BiliHttpClient.getPublic("https://passport.bilibili.com/x/passport-login/web/key") }
    check(answer.optInt("code", -1) == 0) { "登录准备失败，请重试" }
    val fields = common(country, phone) + mapOf("bili_local_id" to device, "captcha_key" to key, "code" to code, "device" to "phone", "device_id" to device,
      "dt" to AppSigner.encodeValue(sealed(answer.getJSONObject("data").getString("key"))), "from_pv" to "main.my-information.my-login.0.click",
      "from_url" to AppSigner.encodeValue("bilibili://user_center/mine"))
    val json = request("sms_login") { BiliHttpClient.postAppForm("https://passport.bilibili.com/x/passport-login/login/sms", AppSigner.tabletParams(fields), headers()) }
    check(json.optInt("code", -1) == 0) { json.optString("message").ifBlank { "登录失败，请重试" } }
    return checkNotNull(json.optJSONObject("data")?.let(::parseLoginGrant)?.takeIf { it.cookies.isNotEmpty() }) { "登录成功，但没有拿到凭据，请重试" }
  }

  /** 登录接口要求的一次性随机串，用网页公钥加密。 */
  private fun sealed(pem: String): String {
    val bytes = Base64.decode(pem.replace(Regex("-----[A-Z ]+-----|\\s"), ""), Base64.DEFAULT)
    val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))) }
    return Base64.encodeToString(cipher.doFinal(UUID.randomUUID().toString().replace("-", "").take(16).toByteArray()), Base64.NO_WRAP)
  }

  private fun request(stage: String, call: () -> Response): JSONObject = try {
    val json = call().use { JSONObject(it.body?.string().orEmpty()) }
    AuthLog.event(stage, json.optInt("code", -1))
    json
  } catch (e: Exception) {
    AuthLog.event("${stage}_${e.javaClass.simpleName}")
    throw e
  }
}

/** 电视扫码和短信登录给的凭据长得差不多：前者平铺，后者包在 token_info 里。 */
internal fun parseLoginGrant(data: JSONObject): LoginGrant {
  val token = data.optJSONObject("token_info") ?: data
  val list = data.optJSONObject("cookie_info")?.optJSONArray("cookies")
  val cookies = (0 until (list?.length() ?: 0)).mapNotNull { index ->
    val item = list!!.optJSONObject(index) ?: return@mapNotNull null
    val name = item.optString("name")
    val value = item.optString("value")
    if (name.isBlank() || value.isBlank()) return@mapNotNull null
    runCatching {
      Cookie.Builder().name(name).value(value).domain("bilibili.com").path("/").apply {
        item.optLong("expires").takeIf { it > 0 }?.let { expiresAt(it * 1_000L) }
        if (item.optInt("http_only") == 1) httpOnly()
        if (item.optInt("secure") == 1) secure()
      }.build()
    }.getOrNull()
  }
  // 只有一部分的当作没有，免得登录到一半。
  val whole = cookies.takeIf { list -> listOf("SESSDATA", "bili_jct", "DedeUserID").all { name -> list.any { it.name == name } } }.orEmpty()
  return LoginGrant(whole, token.optString("access_token"), token.optString("refresh_token"), token.optLong("expires_in"))
}

/** 题目可能直接给在字段里，也可能藏在一个网址的参数里。 */
internal fun parseLoginCaptcha(data: JSONObject?): LoginCaptcha? {
  data ?: return null
  val url = data.optString("recaptcha_url").toHttpUrlOrNull()
  fun field(name: String) = url?.queryParameter(name).orEmpty().ifBlank { data.optString(name) }
  return LoginCaptcha(field("gee_gt"), field("gee_challenge"), field("recaptcha_token")).takeIf { it.gt.isNotBlank() && it.challenge.isNotBlank() && it.token.isNotBlank() }
}
