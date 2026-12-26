package com.biliss.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.AuthLog
import com.biliss.core.bili.BiliAuthApi
import com.biliss.core.bili.LoginGrant
import com.biliss.core.bili.QrCodeInfo
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface LoginState {
  data object Loading : LoginState
  /** [again] 为真时是电视端没给全，换了网页的二维码要再扫一次。 */
  data class Waiting(val url: String, val scanned: Boolean = false, val again: Boolean = false) : LoginState
  data object Success : LoginState
  data class Failed(val message: String) : LoginState
}

/**
 * 扫码登录。用电视端的二维码，扫一次就连看 IP 属地要的凭据一起拿到；它没带网页凭据时退回网页二维码。
 * 二维码过期自动换新，页面一直开着也能随时扫。
 */
class LoginViewModel : ViewModel() {
  private val _state = MutableStateFlow<LoginState>(LoginState.Loading)
  val state = _state.asStateFlow()
  private val previousMid = AccountCenter.mid
  private var job: Job? = null
  private var web = false
  private var again = false

  val running: Boolean
    get() = job?.isActive == true

  init {
    start()
  }

  fun start() {
    job?.cancel()
    _state.value = LoginState.Loading
    job = viewModelScope.launch {
      try {
        while (!session()) Unit
        _state.value = LoginState.Success
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _state.value = LoginState.Failed(e.userMessage("登录失败，请重试"))
      }
    }
  }

  /** 短信登录开始以后，不再等扫码。 */
  fun stop() {
    job?.cancel()
  }

  /** 走完一张二维码；返回 false 表示要换一张。 */
  private suspend fun session(): Boolean {
    val code = (if (web) null else tvCode()) ?: run { web = true; withContext(Dispatchers.IO) { BiliAuthApi.generateQrCode() } } ?: throw IllegalStateException("二维码获取失败，请重试")
    _state.value = LoginState.Waiting(code.url, again = again)
    var failures = 0
    while (true) {
      delay(2_000)
      val (status, grant) = try {
        withContext(Dispatchers.IO) { poll(code) }.also { failures = 0 }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // 偶发断网不打断扫码。
        if (++failures >= 5) throw e
        continue
      }
      when (status) {
        0 -> {
          AuthLog.event("qr_confirmed", if (web) 1 else 0)
          if (!web && grant?.cookies.isNullOrEmpty()) {
            web = true
            again = true
            return false
          }
          finishLogin(previousMid, grant)
          return true
        }
        86090 -> _state.value = LoginState.Waiting(code.url, scanned = true)
        86038 -> return false
      }
    }
  }

  private suspend fun tvCode(): QrCodeInfo? = try {
    withContext(Dispatchers.IO) { BiliAuthApi.generateAppQrCode() }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    null
  }

  private fun poll(code: QrCodeInfo): Pair<Int, LoginGrant?> =
    if (web) BiliAuthApi.pollQrCode(code.qrcodeKey).code to null else BiliAuthApi.pollAppQrCode(code.qrcodeKey).let { it.code to it.grant }
}
