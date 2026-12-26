package com.biliss.feature.account

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.design.ControlSize
import com.biliss.core.design.Corner
import com.biliss.core.design.Gap
import com.biliss.core.design.GlassTabs
import com.biliss.core.design.IconSize
import com.biliss.core.design.InkButton
import com.biliss.core.design.InputField
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MenuOption
import com.biliss.core.design.Panes
import com.biliss.core.design.SoftButton
import com.biliss.core.design.Spinner
import com.biliss.core.design.anchored
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberPanes
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.PageScaffold
import com.biliss.core.navigation.requireStack
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 登录：扫码和短信两种，左右滑着换。 */
@Composable
fun LoginPage() {
  val stack = requireStack()
  val scan = viewModel { LoginViewModel() }
  val sms = viewModel { SmsLoginViewModel() }
  val scanned by scan.state.collectAsStateWithLifecycle()
  val typed by sms.state.collectAsStateWithLifecycle()
  val pager = rememberPanes { 2 }
  val scope = rememberCoroutineScope()
  val keyboard = LocalFocusManager.current
  val done = scanned == LoginState.Success || typed.done
  LaunchedEffect(done) {
    if (!done) return@LaunchedEffect
    keyboard.clearFocus()
    delay(700)
    stack.back()
  }
  // 换了方式，另一种正在进行的就作废。
  val method = pager.target
  LaunchedEffect(method) {
    if (done) return@LaunchedEffect
    if (method == 0) {
      keyboard.clearFocus()
      sms.cancel()
      if (scan.state.value !is LoginState.Waiting || !scan.running) scan.start()
    } else scan.stop()
  }
  PageScaffold("登录", atTop = { true }, tabs = {
    GlassTabs(listOf("扫码登录", "短信登录"), pager.position, { scope.launch { pager.slideTo(it) } })
  }) { padding ->
    Panes(pager, Modifier.fillMaxSize()) { index -> if (index == 0) ScanPane(scanned, scan::start, padding) else SmsPane(typed, sms, padding) }
  }
}

@Composable
private fun ScanPane(state: LoginState, onRetry: () -> Unit, padding: PaddingValues) {
  Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 32.dp), Arrangement.spacedBy(28.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Box(Modifier.size(272.dp).background(Color.White, RoundedCornerShape(Corner.Panel)).padding(26.dp), contentAlignment = Alignment.Center) {
      when (state) {
        is LoginState.Waiting -> QrCode(state.url, Modifier.fillMaxSize())
        LoginState.Loading -> Spinner(color = Color.Black)
        LoginState.Success -> Text("欢迎回来", color = Color.Black, style = MaterialTheme.typography.titleLarge)
        is LoginState.Failed -> SoftButton("重试", onRetry)
      }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
      FadingText(state.words(), true)
      Text("登录信息只保存在这台设备上，二维码过期会自动更换", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
  }
}

fun LoginState.words() = when (this) {
  LoginState.Loading -> "正在准备二维码"
  is LoginState.Waiting -> if (scanned) "在手机上点一下确认" else if (again) "还差一步，再扫一次就好" else "用哔哩哔哩扫一扫登录"
  LoginState.Success -> "登录成功"
  is LoginState.Failed -> message
}

@Composable
private fun FadingText(text: String, title: Boolean, color: Color = Color.Unspecified) =
  AnimatedContent(text, transitionSpec = { fadeIn(motionTween(Pace.TOUCH)) togetherWith fadeOut(motionTween(Pace.TOUCH)) }, label = "words") {
    Text(it, color = color, style = if (title) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
  }

/** 手机号、验证码；填满六位自动登录。 */
@Composable
private fun SmsPane(state: SmsState, model: SmsLoginViewModel, padding: PaddingValues) {
  val overlay = LocalOverlay.current
  val colors = MaterialTheme.colorScheme
  val captcha = state.captcha
  LaunchedEffect(captcha) {
    if (captcha != null) overlay.panel { LoginCaptchaPanel(captcha, { model.solved(captcha, it) }, { model.closed(captcha, it) }) }
  }
  val field = Modifier.height(ControlSize.Normal).background(colors.onSurface.copy(alpha = .06f), CircleShape)
  // 上下留白里已经算进键盘，不再让一次。
  Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).widthIn(max = 400.dp).fillMaxWidth(), Arrangement.spacedBy(Gap.M)) {
      Row(horizontalArrangement = Arrangement.spacedBy(Gap.S), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.anchored { at ->
          overlay.menu("国家和地区", at, Countries.map { country -> MenuOption(country.name, "+${country.code}", selected = country.code == state.country) { model.setCountry(country.code) } })
        }.then(field).padding(start = 16.dp, end = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
          Text("+${state.country}", style = MaterialTheme.typography.titleSmall)
          Icon(Icons.Rounded.UnfoldMore, "换国家和地区", Modifier.size(IconSize.Small), tint = colors.onSurfaceVariant)
        }
        InputField(state.phone, model::setPhone, "手机号", Modifier.weight(1f).then(field), imeAction = ImeAction.Send, keyboard = KeyboardType.Phone, onSubmit = model::request, plain = true)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(Gap.S), verticalAlignment = Alignment.CenterVertically) {
        InputField(state.code, model::setCode, "六位验证码", Modifier.weight(1f).then(field), keyboard = KeyboardType.NumberPassword, onSubmit = model::login, plain = true)
        val able = state.phoneReady && state.wait == 0 && !state.busy
        val on by animateFloatAsState(if (able) 1f else .4f, motionTween(Pace.TOUCH), label = "send")
        Box(Modifier.pressable(enabled = able, onClick = model::request).then(field).padding(horizontal = 18.dp).widthIn(min = 76.dp), contentAlignment = Alignment.Center) {
          Text(if (state.wait > 0) "${state.wait} 秒后重发" else if (state.key != null) "重新获取" else "获取验证码", Modifier.graphicsLayer { alpha = on }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
      }
      InkButton(if (state.busy && state.key != null) "正在登录" else "登录", model::login, Modifier.fillMaxWidth(), enabled = state.key != null && state.code.length == CodeLength && !state.busy)
      // 提示出不出现都占着位置，上面的不会跳。
      Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.TopCenter) {
        FadingText(state.message ?: "手机号和验证码只用来登录，不会保存", false, if (state.failed) colors.error else colors.onSurfaceVariant)
      }
    }
  }
}

@Composable
fun QrCode(text: String, modifier: Modifier) {
  val matrix = remember(text) {
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
  }
  Canvas(modifier) {
    val cell = size.minDimension / matrix.width
    for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
      // 略微放大一点，避免相邻方块之间出现细缝。
      if (matrix[x, y]) drawRoundRect(Color.Black, Offset(x * cell, y * cell), Size(cell + .6f, cell + .6f), CornerRadius(cell * .18f))
    }
  }
}
