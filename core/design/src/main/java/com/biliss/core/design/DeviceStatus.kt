package com.biliss.core.design

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.biliss.core.motion.isPhone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** 平板不显示系统状态栏，每页右上角用这块玻璃补上；手机上什么都不放。 */
@Composable
fun StatusCapsule(modifier: Modifier = Modifier) {
  if (isPhone(LocalConfiguration.current.smallestScreenWidthDp)) return
  Box(modifier.height(ControlSize.Normal).glass(CircleShape, GlassTone.BAR).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
    DeviceStatus(color = MaterialTheme.colorScheme.onSurface)
  }
}

/** 时间、网络和电量。系统状态栏被隐藏的地方用它补上。 */
@Composable
fun DeviceStatus(modifier: Modifier = Modifier, color: Color = Color.White) {
  val context = LocalContext.current
  var time by remember { mutableStateOf("") }
  var network by remember { mutableStateOf(Icons.Rounded.Wifi) }
  var level by remember { mutableStateOf(100) }
  var charging by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    val format = SimpleDateFormat("HH:mm", Locale.getDefault())
    while (true) {
      time = format.format(Date())
      network = networkIcon(context)
      delay(10_000L)
    }
  }
  DisposableEffect(context) {
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(c: Context?, intent: Intent) {
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
        charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
      }
    }
    context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    onDispose { context.unregisterReceiver(receiver) }
  }
  Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Icon(network, null, Modifier.size(16.dp), tint = color)
    Icon(if (charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull, null, Modifier.size(16.dp), tint = color)
    Text("$level%", color = color, style = MaterialTheme.typography.labelMedium)
    Text(time, color = color, style = MaterialTheme.typography.labelLarge)
  }
}

private fun networkIcon(context: Context) = try {
  val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
  when {
    capabilities == null -> Icons.Rounded.WifiOff
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Icons.Rounded.SignalCellularAlt
    else -> Icons.Rounded.Wifi
  }
} catch (_: SecurityException) {
  Icons.Rounded.Wifi
}
