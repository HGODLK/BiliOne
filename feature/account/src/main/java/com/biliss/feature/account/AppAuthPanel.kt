package com.biliss.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliAuthApi
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.design.Corner
import com.biliss.core.design.Spinner
import com.biliss.core.design.pressable
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private sealed interface AuthStep {
  data object Loading : AuthStep
  data class Waiting(val url: String) : AuthStep
  data class Failed(val message: String) : AuthStep
}

/** 移动端授权：个人主页的 IP 属地只有带这份凭据才查得到。用当前账号扫码。 */
@Composable
fun ColumnScope.AppAuthPanel(onDone: () -> Unit) {
  var step by remember { mutableStateOf<AuthStep>(AuthStep.Loading) }
  var round by remember { mutableIntStateOf(0) }
  LaunchedEffect(round) {
    step = AuthStep.Loading
    try {
      val code = withContext(Dispatchers.IO) { BiliAuthApi.generateAppQrCode() } ?: error("二维码获取失败，请重试")
      step = AuthStep.Waiting(code.url)
      while (true) {
        delay(2_000)
        val status = withContext(Dispatchers.IO) { BiliAuthApi.pollAppQrCode(code.qrcodeKey) }
        when (status.code) {
          86039, 86090 -> Unit
          0 -> {
            check(status.accessToken.isNotBlank()) { "授权成功，但没有拿到凭据，请重试" }
            check(status.mid <= 0L || status.mid == AccountCenter.mid) { "扫码的账号和当前登录的不是同一个" }
            BiliHttpClient.saveAppAccessToken(status.accessToken, status.refreshToken, status.expiresInSeconds)
            onDone()
            return@LaunchedEffect
          }
          86038 -> error("二维码过期了")
          else -> error(status.message.ifBlank { "授权失败" })
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      step = AuthStep.Failed(e.userMessage("授权失败"))
    }
  }
  Text("移动端授权", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
  Text("用当前账号的哔哩哔哩扫码确认，之后个人主页会显示公开的 IP 属地。凭据只存在这台设备上。", Modifier.padding(horizontal = 12.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
  Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp).size(220.dp).background(Color.White, RoundedCornerShape(Corner.Panel)).padding(20.dp), contentAlignment = Alignment.Center) {
    when (val now = step) {
      AuthStep.Loading -> Spinner(color = Color.Black)
      is AuthStep.Waiting -> QrCode(now.url, Modifier.fillMaxSize())
      is AuthStep.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(now.message, color = Color.Black, style = MaterialTheme.typography.bodyMedium)
        Text("重试", Modifier.pressable { round++ }.background(Color.Black, CircleShape).padding(horizontal = 18.dp, vertical = 9.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}
