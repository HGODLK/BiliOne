package com.biliss.core.bili

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val SignedOutUser = UserInfo(mid = 0, name = "", face = "", isLogin = false)

/** 当前登录账号的唯一来源。各页面观察 [user]，账号变化时自行重新加载。 */
object AccountCenter {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _user = MutableStateFlow(SignedOutUser)
  val user: StateFlow<UserInfo> = _user.asStateFlow()
  private val _confirmed = MutableStateFlow<UserInfo?>(null)
  /** 本次运行中由服务端确认过的账号；只有它能用来判断会员是否真的失效。 */
  val confirmed: StateFlow<UserInfo?> = _confirmed.asStateFlow()
  private val _accounts = MutableStateFlow<List<SavedAccount>>(emptyList())
  val accounts: StateFlow<List<SavedAccount>> = _accounts.asStateFlow()
  private val _appAuthorized = MutableStateFlow(false)
  /** 是否有移动端授权，用于读取 IP 属地。 */
  val appAuthorized: StateFlow<Boolean> = _appAuthorized.asStateFlow()

  val mid: Long
    get() = _user.value.mid

  val signedIn: Boolean
    get() = _user.value.isLogin

  /** 每次账号变动递增，旧请求返回时据此丢弃。 */
  private var generation = 0L

  /** 冷启动先用本地保存的账号摘要，随后在后台校验。 */
  fun restore() {
    BiliHttpClient.savedAccounts().firstOrNull { it.mid.toString() == BiliHttpClient.cookieValue("DedeUserID") }
      ?.let { _user.value = it.asUser() }
    sync()
    verify()
  }

  fun verify() {
    val token = ++generation
    scope.launch {
      val info = try {
        withContext(Dispatchers.IO) { BiliAuthApi.getUserInfo() }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // 离线时继续使用本地摘要，不把用户踢下线。
        return@launch
      }
      if (token != generation) return@launch
      if (info.isLogin) remember(info) else if (_user.value.isLogin) signOut()
    }
  }

  fun remember(info: UserInfo) {
    generation++
    BiliHttpClient.rememberCurrentAccount(info)
    _user.value = info
    _confirmed.value = info
    sync()
  }

  fun switchTo(mid: Long): Boolean {
    val account = BiliHttpClient.activateSavedAccount(mid) ?: return false.also { sync() }
    _confirmed.value = null
    _user.value = account.asUser()
    sync()
    verify()
    return true
  }

  fun signOut() {
    generation++
    BiliHttpClient.clearLoginSession()
    _confirmed.value = null
    _user.value = SignedOutUser
    sync()
  }

  /** 扫码中途取消：恢复原账号，半完成的登录凭据不能覆盖当前会话。 */
  fun restoreAfterCancelledLogin(previousMid: Long) {
    if (previousMid <= 0L || !switchTo(previousMid)) signOut()
  }

  fun sync() {
    _accounts.value = BiliHttpClient.savedAccounts()
    _appAuthorized.value = BiliHttpClient.hasValidAppAccessToken()
  }

  private fun SavedAccount.asUser() = UserInfo(mid, name, face, isLogin = true, vipActive = vipActive)
}
