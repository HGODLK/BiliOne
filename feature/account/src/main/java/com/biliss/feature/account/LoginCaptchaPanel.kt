package com.biliss.feature.account

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.biliss.core.bili.AuthLog
import com.biliss.core.bili.LoginCaptcha
import com.biliss.core.bili.LoginProof
import com.biliss.core.design.Corner
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.SoftButton
import org.json.JSONObject

/** 发短信前的人机验证。[onClosed] 带文字是验证出了错，不带就是用户自己关掉。 */
@Composable
internal fun LoginCaptchaPanel(captcha: LoginCaptcha, onSolved: (LoginProof) -> Unit, onClosed: (String?) -> Unit) {
  val overlay = LocalOverlay.current
  // 只报一次结果；窗没了还没有结果，就是用户关掉的。
  val open = remember(captcha) { booleanArrayOf(true) }
  fun finish(report: () -> Unit) {
    if (!open[0]) return
    open[0] = false
    report()
    overlay.dismiss()
  }
  DisposableEffect(captcha) {
    AuthLog.event("captcha_open")
    onDispose { if (open[0]) { open[0] = false; onClosed(null) } }
  }
  Text("安全验证", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleLarge)
  Text("完成后会自动发送短信", Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
  Box(Modifier.fillMaxWidth().padding(top = 14.dp).height(400.dp).clip(RoundedCornerShape(Corner.Feature)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .05f))) {
    CaptchaPage(captcha) { type, data ->
      AuthLog.event("captcha_$type")
      when (type) {
        "success" -> finish { onSolved(LoginProof(data.optString("geetest_challenge"), data.optString("geetest_validate"), data.optString("geetest_seccode"))) }
        "close" -> finish { onClosed(null) }
        "error" -> finish { onClosed(captchaError(data.optString("stage"))) }
      }
    }
  }
  SoftButton("取消", overlay::dismiss, Modifier.fillMaxWidth().padding(top = 12.dp))
}

internal fun captchaError(stage: String) = when (stage) {
  "SCRIPT", "CONFIG", "NETWORK" -> "安全验证没加载出来，检查网络后重新获取验证码"
  "TIMEOUT" -> "安全验证加载太久了，重新获取验证码试试"
  else -> "安全验证没有通过，请重新获取验证码"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CaptchaPage(captcha: LoginCaptcha, onMessage: (String, JSONObject) -> Unit) {
  AndroidView({ context ->
    WebView(context).apply {
      setBackgroundColor(android.graphics.Color.TRANSPARENT)
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      settings.useWideViewPort = true
      settings.loadWithOverviewMode = true
      settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      webViewClient = object : WebViewClient() {
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
          if (request.isForMainFrame) onMessage("error", JSONObject().put("stage", "NETWORK"))
        }
      }
      addJavascriptInterface(LoginCaptchaBridge { type, data -> post { onMessage(type, data) } }, "Captcha")
      loadDataWithBaseURL("https://passport.bilibili.com", loginCaptchaHtml(captcha.gt, captcha.challenge), "text/html", "UTF-8", null)
    }
  }, Modifier.fillMaxSize(), onRelease = {
    it.removeJavascriptInterface("Captcha")
    it.stopLoading()
    it.destroy()
  })
}

private class LoginCaptchaBridge(private val onMessage: (String, JSONObject) -> Unit) {
  /** 网页只回传固定的几种消息，原始报错不外传。 */
  @JavascriptInterface
  fun send(type: String, data: String) {
    if (type in setOf("ready", "success", "close", "error")) onMessage(type, runCatching { JSONObject(data) }.getOrDefault(JSONObject()))
  }
}

/** 极验脚本和配置各自加载，都好了才初始化，而且只初始化一次。 */
internal fun loginCaptchaHtml(gt: String, challenge: String): String {
  val gtText = JSONObject.quote(gt).replace("<", "\\u003c")
  val challengeText = JSONObject.quote(challenge).replace("<", "\\u003c")
  return """
<!doctype html><html lang="zh-CN"><head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;width:100%;height:100%;background:transparent}#msg{position:fixed;inset:0;display:flex;align-items:center;justify-content:center;font:14px sans-serif;color:#888}</style>
</head><body><div id="msg">正在加载安全验证</div><script>
var config = null, received = false, script = false, started = false, finished = false, ready = false;
// 极验只认约定格式的回调名，注册的和请求的必须一样。
var callback = 'geetest_' + Date.now();
function report(type, data) { if (window.Captcha) window.Captcha.send(type, JSON.stringify(data || {})); }
function fail(stage) { if (finished) return; finished = true; report('error', {stage: stage}); }
var timer = setTimeout(function() { if (!ready) fail('TIMEOUT'); }, 20000);
window.addEventListener('error', function(event) { if (event.message) fail('INITIALIZE'); });
function start() {
  if (!config || !script || started || finished) return;
  started = true;
  try {
    var captcha = Geetest(config);
    captcha.onSuccess(function() { if (finished) return; finished = true; report('success', captcha.getValidate()); });
    captcha.onClose(function() { if (finished) return; finished = true; report('close'); });
    captcha.onError(function() { fail('VERIFY'); });
    captcha.onReady(function() {
      if (finished) return;
      ready = true; clearTimeout(timer);
      document.getElementById('msg').style.display = 'none';
      report('ready'); captcha.verify();
    });
  } catch (e) { fail('INITIALIZE'); }
}
window[callback] = function(data) {
  received = true;
  if (finished) return;
  if (!data || data.status !== 'success' || !data.data) { fail('CONFIG'); return; }
  config = Object.assign({}, data.data, {gt: $gtText, challenge: $challengeText, offline: false, new_captcha: true, product: 'bind', width: '100%', https: true, protocol: 'https://'});
  start();
};
function load(url, stage, done) {
  var item = document.createElement('script'); item.src = url;
  item.onload = done; item.onerror = function() { fail(stage); }; document.head.appendChild(item);
}
load('https://static.geetest.com/static/js/fullpage.0.0.0.js', 'SCRIPT', function() { script = true; start(); });
load('https://api.geetest.com/gettype.php?gt=' + encodeURIComponent($gtText) + '&callback=' + encodeURIComponent(callback), 'CONFIG', function() { if (!received) fail('CONFIG'); });
</script></body></html>
"""
}
