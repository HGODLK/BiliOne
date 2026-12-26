package com.biliss.core.design

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit

enum class PadKey { UP, DOWN, LEFT, RIGHT, OK, BACK, MENU }

/** 一次按键。[repeat] 大于 0 是按住不放时系统连发的。 */
data class PadPress(val key: PadKey, val down: Boolean, val repeat: Int = 0) {
  /** 刚按下的那一下。 */
  val first: Boolean
    get() = down && repeat == 0
}

enum class PadQuestion {
  /** 触屏时按了手柄：要不要转过去。 */
  ENTER,
  /** 在控制器模式里选了“返回触屏模式”。 */
  LEAVE,
  /** 手柄断开了。 */
  UNPLUGGED,
}

/**
 * 控制器模式的开关和按键分发。
 *
 * 触屏和控制器是两套界面，互不热切换：触屏时按手柄只会弹出询问，触屏页面本身不认手柄；
 * 控制器模式里按键直接交给最上面那层界面的 [PadKeys]，不经过系统焦点，也不受碰屏幕影响。
 */
@Stable
object ControllerMode {
  var active by mutableStateOf(false)
    private set
  var question by mutableStateOf<PadQuestion?>(null)
    private set
  /** 调试包里键盘和 adb 发来的方向键也算手柄。 */
  var allowKeyboard = false
  /** 选过“继续触屏”：重新接上手柄之前不再问。 */
  private var declined = false
  /** 叫出弹窗的那一下，松手前都不往下传。 */
  private var swallowed = 0
  private val handlers = mutableListOf<Handler>()
  /** 按下时由谁接的，松手也只交给它。 */
  private val holders = HashMap<Int, Handler>()
  private var save: (Boolean) -> Unit = {}

  internal class Handler(var onPad: (PadPress) -> Boolean)

  /** 上次停在控制器模式、手柄也还连着，就直接进去。 */
  fun restore(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences("controller_mode", Context.MODE_PRIVATE)
    save = { on -> prefs.edit { putBoolean("on", on) } }
    if (prefs.getBoolean("on", false) && connected()) active = true
  }

  fun enter() {
    question = null
    declined = false
    active = true
    save(true)
  }

  fun leave() {
    question = null
    declined = true
    active = false
    save(false)
  }

  fun ask(what: PadQuestion) {
    question = what
  }

  /** 不改模式，关掉询问。 */
  fun dismiss() {
    if (question == PadQuestion.ENTER) declined = true
    question = null
  }

  internal fun add(handler: Handler) {
    handlers += handler
  }

  internal fun remove(handler: Handler) {
    handlers -= handler
  }

  /** 返回 true 表示已处理；[forward] 把按键交给系统和触屏界面，[back] 执行一次普通返回。 */
  fun dispatch(event: KeyEvent, typing: Boolean, forward: (KeyEvent) -> Boolean, back: () -> Unit): Boolean {
    if (event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return forward(event)
    return dispatch(event.keyCode, event.action == KeyEvent.ACTION_DOWN, event.repeatCount, isPad(event.device), typing, { forward(event) }, back)
  }

  internal fun dispatch(code: Int, down: Boolean, repeat: Int, pad: Boolean, typing: Boolean, forward: () -> Boolean, back: () -> Unit): Boolean {
    val key = padKey(code) ?: return forward()
    if (swallowed == code) {
      if (!down) swallowed = 0
      return true
    }
    if (active || question != null) {
      // 触屏时的返回键仍归系统，弹窗自己会接住。
      if (!active && !pad && key == PadKey.BACK) return forward()
      return deliver(code, PadPress(key, down, repeat)) || if (key != PadKey.BACK) forward() else {
        if (!down) back()
        true
      }
    }
    // 回车、菜单和返回键盘上也有，不当成要用手柄。
    if (!asks(code) || !pad && !allowKeyboard) return forward()
    if (declined || typing) return if (pad) true else forward()
    if (down) {
      swallowed = code
      question = PadQuestion.ENTER
    }
    return true
  }

  /** 系统手势，或者没走按键分发的遥控器返回键：当成按了一下返回。 */
  fun back() {
    if (deliver(KeyEvent.KEYCODE_BACK, PadPress(PadKey.BACK, true))) deliver(KeyEvent.KEYCODE_BACK, PadPress(PadKey.BACK, false))
  }

  private fun deliver(code: Int, press: PadPress): Boolean {
    if (!press.first) {
      // 按下时就没人要的，松手也按没人要处理。
      val holder = holders[code] ?: return false
      if (!press.down) holders.remove(code)
      // 按住的途中换了界面，剩下的连发和松手都不算。
      if (holder in handlers) holder.onPad(press)
      return true
    }
    val taker = handlers.toList().asReversed().firstOrNull { it.onPad(press) }
    if (taker == null) holders.remove(code) else holders[code] = taker
    return taker != null
  }

  /** 设备有变化：重新接上就可以再问；在控制器模式里断开则问要不要回去。 */
  internal fun devicesChanged(added: Boolean) {
    if (added) {
      declined = false
      if (question == PadQuestion.UNPLUGGED) question = null
    } else if (active && question == null && !connected()) question = PadQuestion.UNPLUGGED
  }

  internal fun isPad(device: InputDevice?): Boolean = device != null && !device.isVirtual && isPadSource(device.sources)

  internal fun connected(): Boolean = InputDevice.getDeviceIds().any { isPad(InputDevice.getDevice(it)) }

  internal fun reset() {
    active = false
    question = null
    declined = false
    swallowed = 0
    handlers.clear()
    holders.clear()
    save = {}
  }
}

internal fun isPadSource(sources: Int): Boolean =
  intArrayOf(InputDevice.SOURCE_DPAD, InputDevice.SOURCE_GAMEPAD, InputDevice.SOURCE_JOYSTICK).any { sources and it == it }

/** 手柄、遥控器和键盘的按键统一成这几个；不参与操作的返回 null。 */
internal fun padKey(code: Int): PadKey? = when (code) {
  KeyEvent.KEYCODE_DPAD_UP -> PadKey.UP
  KeyEvent.KEYCODE_DPAD_DOWN -> PadKey.DOWN
  KeyEvent.KEYCODE_DPAD_LEFT -> PadKey.LEFT
  KeyEvent.KEYCODE_DPAD_RIGHT -> PadKey.RIGHT
  KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> PadKey.OK
  KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> PadKey.BACK
  KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START -> PadKey.MENU
  else -> null
}

private fun asks(code: Int): Boolean = when (code) {
  KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU -> false
  else -> true
}

/** 接按键的一层。后出现的先接，返回 false 就交给下面那层。 */
@Composable
fun PadKeys(enabled: Boolean = true, onPad: (PadPress) -> Boolean) {
  val current by rememberUpdatedState(onPad)
  val handler = remember { ControllerMode.Handler { current(it) } }
  DisposableEffect(enabled) {
    if (enabled) ControllerMode.add(handler)
    onDispose { ControllerMode.remove(handler) }
  }
}

/** 留意手柄的接上和断开。 */
@Composable
fun WatchControllers() {
  val context = LocalContext.current
  DisposableEffect(context) {
    val input = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    val listener = object : InputManager.InputDeviceListener {
      override fun onInputDeviceAdded(id: Int) { if (ControllerMode.isPad(InputDevice.getDevice(id))) ControllerMode.devicesChanged(true) }
      override fun onInputDeviceChanged(id: Int) = Unit
      override fun onInputDeviceRemoved(id: Int) = ControllerMode.devicesChanged(false)
    }
    input.registerInputDeviceListener(listener, null)
    onDispose { input.unregisterInputDeviceListener(listener) }
  }
}
