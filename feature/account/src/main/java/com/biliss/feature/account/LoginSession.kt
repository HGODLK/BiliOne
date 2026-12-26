package com.biliss.feature.account

import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliAuthApi
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.bili.LoginGrant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 拿到凭据以后的最后一步，两种登录方式共用：核对账号、存进多账号、连同移动端凭据一起记下。
 * 中途失败或离开都恢复到 [previousMid]，半完成的登录不会顶掉原来的账号。
 */
internal suspend fun finishLogin(previousMid: Long, grant: LoginGrant?) {
  try {
    grant?.cookies?.takeIf { it.isNotEmpty() }?.let { cookies -> withContext(Dispatchers.IO) { BiliHttpClient.useLoginCookies(cookies) } }
    val user = withContext(Dispatchers.IO) { BiliAuthApi.getUserInfo() }
    check(user.isLogin) { "登录信息校验失败，请重试" }
    AccountCenter.remember(user)
    // 换账号时旧的移动端凭据会被清掉，所以要在记住账号之后再存。
    if (grant != null && grant.accessToken.isNotBlank()) BiliHttpClient.saveAppAccessToken(grant.accessToken, grant.refreshToken, grant.expiresInSeconds)
    AccountCenter.sync()
  } catch (e: Throwable) {
    AccountCenter.restoreAfterCancelledLogin(previousMid)
    throw e
  }
}
