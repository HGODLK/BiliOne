package com.biliss.feature.account

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biliss.core.bili.GeetestChallenge
import com.biliss.core.bili.RiskChallenge
import com.biliss.core.bili.RiskControlManager
import com.biliss.core.design.Corner
import com.biliss.core.design.LoadingPane
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.MessagePane
import com.biliss.core.design.SoftButton
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** B 站要求人机验证时弹出极验，由用户完成；关掉就先不验证，内容可以稍后手动重试。 */
@Composable
fun RiskControlHost() {
  val overlay = LocalOverlay.current
  val challenge by RiskControlManager.challenge.collectAsStateWithLifecycle()
  LaunchedEffect(challenge) { challenge?.let { current -> overlay.panel { ChallengePanel(current) } } }
}

@Composable
private fun ChallengePanel(challenge: RiskChallenge) {
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  var config by remember { mutableStateOf<GeetestChallenge?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  var attempt by remember { mutableIntStateOf(0) }
  var checking by remember { mutableStateOf(false) }
  DisposableEffect(Unit) { onDispose { RiskControlManager.dismiss(challenge) } }
  LaunchedEffect(attempt) {
    config = null
    failure = null
    try {
      config = withContext(Dispatchers.IO) { RiskControlManager.register(challenge) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      failure = e.userMessage("验证码准备失败")
    }
  }
  fun submit(target: GeetestChallenge, validate: String, seccode: String) {
    if (checking) return
    checking = true
    scope.launch {
      try {
        withContext(Dispatchers.IO) { RiskControlManager.validate(target, validate, seccode) }
        overlay.dismiss()
        overlay.toast("验证通过，正在重新加载")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        failure = e.userMessage("验证没有通过")
        config = null
      } finally {
        checking = false
      }
    }
  }
  Text("确认一下不是机器人", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleLarge)
  Text("完成哔哩哔哩的验证后，刚才没加载出来的内容会自动重试", Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
  Box(Modifier.fillMaxWidth().padding(top = 14.dp).height(400.dp).clip(RoundedCornerShape(Corner.Feature)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .05f)), contentAlignment = Alignment.Center) {
    val current = config
    when {
      failure != null -> MessagePane(failure.orEmpty()) { attempt++ }
      current == null || checking -> LoadingPane()
      else -> key(current.token) { CaptchaView(current, { validate, seccode -> submit(current, validate, seccode) }) { failure = it } }
    }
  }
  SoftButton("稍后再说", overlay::dismiss, Modifier.fillMaxWidth().padding(top = 12.dp))
}

/** 只用来显示极验官方组件；不带任何应用数据，也不允许跳到别的页面。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CaptchaView(config: GeetestChallenge, onSolved: (String, String) -> Unit, onFailed: (String) -> Unit) {
  AndroidView({ context ->
    WebView(context).apply {
      setBackgroundColor(android.graphics.Color.TRANSPARENT)
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame
      }
      addJavascriptInterface(CaptchaBridge({ a, b -> post { onSolved(a, b) } }, { post { onFailed(it) } }), "Captcha")
      loadDataWithBaseURL("https://www.bilibili.com/", captchaHtml(config.gt, config.challenge), "text/html", "UTF-8", null)
    }
  }, Modifier.fillMaxSize(), onRelease = {
    it.removeJavascriptInterface("Captcha")
    it.stopLoading()
    it.destroy()
  })
}

private class CaptchaBridge(private val onSolved: (String, String) -> Unit, private val onFailed: (String) -> Unit) {
  @JavascriptInterface
  fun solved(validate: String, seccode: String) = onSolved(validate, seccode)

  @JavascriptInterface
  fun failed(message: String) = onFailed(message)
}

internal fun captchaHtml(gt: String, challenge: String): String = """
<!doctype html><html lang="zh-CN"><head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<style>html,body{height:100%;margin:0;background:transparent}body{display:flex;align-items:center;justify-content:center}#captcha{width:min(320px,90%)}</style>
<script src="https://static.geetest.com/static/tools/gt.js"></script></head><body><div id="captcha"></div><script>
var ready = false;
setTimeout(function(){ if (!ready) Captcha.failed('验证码加载超时'); }, 12000);
try {
  initGeetest({gt: ${JSONObject.quote(gt)}, challenge: ${JSONObject.quote(challenge)}, new_captcha: true, offline: false, product: 'popup', width: '100%', https: true}, function(captcha) {
    captcha.appendTo('#captcha');
    captcha.onReady(function(){ ready = true; });
    captcha.onSuccess(function() {
      var result = captcha.getValidate();
      if (result) Captcha.solved(result.geetest_validate, result.geetest_seccode); else Captcha.failed('没有取得验证结果');
    });
    captcha.onError(function(){ Captcha.failed('验证码加载失败'); });
  });
} catch (e) { Captcha.failed('验证码加载失败'); }
</script></body></html>
"""
