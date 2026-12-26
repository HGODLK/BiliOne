package com.biliss.feature.account

import com.biliss.core.bili.LoginCaptcha
import com.biliss.core.bili.LoginProof
import com.biliss.core.bili.SmsSendResult
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SmsLoginTest {
  private val main = StandardTestDispatcher()
  private val captcha = LoginCaptcha("g", "c", "t")
  private val proof = LoginProof("c", "v", "s")
  private val asked = CopyOnWriteArrayList<String>()

  @Before fun start() = Dispatchers.setMain(main)
  @After fun stop() = Dispatchers.resetMain()

  private fun model(answer: (LoginProof?) -> SmsSendResult = { if (it == null) SmsSendResult.NeedCaptcha(captcha) else SmsSendResult.Sent("key") }) =
    SmsLoginViewModel { country, phone, token, given -> asked += "$country/$phone/$token"; answer(given) }.also { it.setPhone("138 0013 8000") }

  /** 请求在别的线程上，等它回来再往下走。 */
  private fun until(model: SmsLoginViewModel, done: (SmsState) -> Boolean) {
    val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!done(model.state.value) && System.nanoTime() < limit) { main.scheduler.runCurrent(); Thread.sleep(2) }
    assertTrue("没等到：${model.state.value.message}", done(model.state.value))
  }

  @Test fun 过了验证才算发出去并倒数六十秒() {
    val model = model()
    model.request()
    until(model) { it.captcha != null }
    model.solved(captcha, proof)
    until(model) { it.key == "key" && !it.busy }
    assertEquals(listOf("86/13800138000/", "86/13800138000/t"), asked.toList())
    main.scheduler.runCurrent()
    assertEquals(60, model.state.value.wait)
    model.request()
    assertEquals("倒数时不能再发", 2, asked.size)
    main.scheduler.advanceTimeBy(61_000)
    assertEquals(0, model.state.value.wait)
  }

  @Test fun 改号码或换方式以后之前的作废() {
    val gate = CountDownLatch(1)
    val model = model { gate.await(5, TimeUnit.SECONDS); SmsSendResult.Sent("old") }
    model.request()
    val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (asked.isEmpty() && System.nanoTime() < limit) { main.scheduler.runCurrent(); Thread.sleep(2) }
    model.setPhone("13900139000")
    gate.countDown()
    repeat(30) { main.scheduler.runCurrent(); Thread.sleep(3) }
    assertNull("旧号码的验证码不能用在新号码上", model.state.value.key)
    assertFalse(model.state.value.busy)
  }

  @Test fun 关掉验证窗算取消() {
    val model = model()
    model.request()
    until(model) { it.captcha != null && !it.busy }
    model.closed(captcha)
    assertNull(model.state.value.captcha)
    assertFalse("自己关的不算出错", model.state.value.failed)
    model.solved(captcha, proof)
    main.scheduler.runCurrent()
    assertEquals("关掉以后迟到的答案不再发", 1, asked.size)
  }

  @Test fun 号码没填完不发送没有验证码不登录() {
    val model = model()
    model.setPhone("1380")
    model.request()
    assertTrue(asked.isEmpty())
    model.setCode("12a34567")
    assertEquals("123456", model.state.value.code)
    assertEquals("先获取验证码", model.state.value.message)
  }
}
