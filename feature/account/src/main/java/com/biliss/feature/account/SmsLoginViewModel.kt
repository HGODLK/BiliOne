package com.biliss.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.AuthLog
import com.biliss.core.bili.BiliSmsApi
import com.biliss.core.bili.LoginCaptcha
import com.biliss.core.bili.LoginProof
import com.biliss.core.bili.SmsSendResult
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 国家和地区的区号，常用的在前。 */
internal data class Country(val name: String, val code: String)

internal val Countries = listOf(Country("中国大陆", "86"), Country("中国香港", "852"), Country("中国澳门", "853"), Country("中国台湾", "886"), Country("日本", "81"), Country("韩国", "82"),
  Country("新加坡", "65"), Country("马来西亚", "60"), Country("泰国", "66"), Country("越南", "84"), Country("印度尼西亚", "62"), Country("菲律宾", "63"), Country("美国、加拿大", "1"),
  Country("英国", "44"), Country("法国", "33"), Country("德国", "49"), Country("意大利", "39"), Country("西班牙", "34"), Country("荷兰", "31"), Country("俄罗斯", "7"),
  Country("澳大利亚", "61"), Country("新西兰", "64"), Country("巴西", "55"), Country("阿联酋", "971"))

internal const val CodeLength = 6

/** 手机号和验证码只留在内存里，离开登录页就没了。 */
data class SmsState(
  val country: String = "86",
  val phone: String = "",
  val code: String = "",
  val busy: Boolean = false,
  /** 正等着做的人机验证。 */
  val captcha: LoginCaptcha? = null,
  /** 验证码发出去以后服务端给的凭证，登录时要带上。 */
  val key: String? = null,
  val wait: Int = 0,
  val message: String? = null,
  val failed: Boolean = false,
  val done: Boolean = false,
) {
  val phoneReady: Boolean
    get() = if (country == "86") phone.length == 11 else phone.length >= 5
}

class SmsLoginViewModel(private val send: (String, String, String, LoginProof?) -> SmsSendResult = BiliSmsApi::send) : ViewModel() {
  private val _state = MutableStateFlow(SmsState())
  val state = _state.asStateFlow()
  private val previousMid = AccountCenter.mid
  private var job: Job? = null
  private var timer: Job? = null

  fun setCountry(code: String) = restart { copy(country = code) }

  fun setPhone(text: String) = restart { copy(phone = text.filter(Char::isDigit).take(15)) }

  /** 换了号码、区号或登录方式，之前发出去的一律作废。 */
  fun cancel() = restart { this }

  private fun restart(change: SmsState.() -> SmsState) {
    job?.cancel()
    timer?.cancel()
    _state.update { it.change().copy(code = "", busy = false, captcha = null, key = null, wait = 0, message = null, failed = false) }
  }

  fun request() {
    val now = _state.value
    if (now.busy || now.wait > 0 || !now.phoneReady) return
    act { handle(withContext(Dispatchers.IO) { send(now.country, now.phone, "", null) }) }
  }

  fun solved(captcha: LoginCaptcha, proof: LoginProof) {
    val now = _state.value
    if (now.captcha != captcha) return
    _state.update { it.copy(captcha = null) }
    if (!proof.complete) return fail("验证结果不完整，请重新获取验证码")
    act { handle(withContext(Dispatchers.IO) { send(now.country, now.phone, captcha.token, proof) }) }
  }

  /** 关掉验证窗算取消；[message] 是验证本身出的错。 */
  fun closed(captcha: LoginCaptcha, message: String? = null) {
    if (_state.value.captcha != captcha) return
    _state.update { it.copy(captcha = null, message = message ?: "已取消，可以重新获取验证码", failed = message != null) }
  }

  private fun handle(result: SmsSendResult) = when (result) {
    is SmsSendResult.NeedCaptcha -> _state.update { it.copy(captcha = result.captcha) }
    is SmsSendResult.Sent -> {
      _state.update { it.copy(key = result.key, code = "", message = "验证码已发送", failed = false) }
      timer?.cancel()
      timer = viewModelScope.launch {
        for (left in 60 downTo 0) {
          _state.update { it.copy(wait = left) }
          if (left > 0) delay(1_000)
        }
      }
    }
  }

  /** 填满六位就直接登录。 */
  fun setCode(text: String) {
    val code = text.filter(Char::isDigit).take(CodeLength)
    if (_state.value.done || code == _state.value.code) return
    _state.update { it.copy(code = code) }
    if (code.length == CodeLength) login()
  }

  fun login() {
    val now = _state.value
    val key = now.key ?: return fail("先获取验证码")
    if (now.busy || now.code.isBlank()) return
    act {
      val grant = withContext(Dispatchers.IO) { BiliSmsApi.login(now.country, now.phone, now.code, key) }
      finishLogin(previousMid, grant)
      timer?.cancel()
      _state.update { it.copy(done = true, message = "登录成功", failed = false, phone = "", code = "", key = null) }
    }
  }

  private fun fail(message: String) = _state.update { it.copy(message = message, failed = true) }

  private fun act(block: suspend CoroutineScope.() -> Unit) {
    job?.cancel()
    _state.update { it.copy(busy = true, message = null, failed = false) }
    job = viewModelScope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        AuthLog.event("sms_cancelled")
        throw e
      } catch (e: Exception) {
        fail(e.userMessage("没有成功，请重试"))
      }
      _state.update { it.copy(busy = false) }
    }
  }
}
