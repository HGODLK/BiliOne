package com.biliss.core.design

import androidx.annotation.OptIn
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.ThemeMode

/** 全局设置快照；页面用它决定玻璃、彩色卡片等外观开关。 */
val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

/** 卡片、封面、内嵌播放器共用的圆角，转场两端一致才不会在落位时跳变。 */
val CardCorner = 16.dp

private val AppShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(CardCorner),
    extraLarge = RoundedCornerShape(26.dp),
  )

/** 播放器上的控件：画面颜色不定，不管应用是深是浅都用深色玻璃配白字。 */
@Composable
fun DarkControls(content: @Composable () -> Unit) {
  val scheme = DarkSchemes.getValue(LocalAppSettings.current.themeAccent)
  MaterialTheme(scheme) { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) }
}

/** 层次靠字号和字重拉开，不靠底色。 */
private fun text(size: Int, line: Int, weight: FontWeight, spacing: Float = 0f) =
  TextStyle(fontFamily = BundledFonts.sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

private val AppTypography by lazy {
  Typography(
    displayLarge = text(36, 44, FontWeight.Bold, -1.1f),
    displayMedium = text(34, 40, FontWeight.Bold, -1.1f),
    displaySmall = text(28, 36, FontWeight.Bold, -.6f),
    headlineLarge = text(28, 36, FontWeight.Bold, -.4f),
    headlineMedium = text(24, 32, FontWeight.Bold, -.3f),
    headlineSmall = text(20, 28, FontWeight.Bold),
    titleLarge = text(19, 26, FontWeight.Bold),
    titleMedium = text(16, 23, FontWeight.SemiBold),
    titleSmall = text(14, 20, FontWeight.SemiBold),
    bodyLarge = text(15, 24, FontWeight.Normal),
    bodyMedium = text(14, 21, FontWeight.Normal),
    bodySmall = text(12, 17, FontWeight.Normal),
    labelLarge = text(14, 20, FontWeight.SemiBold),
    labelMedium = text(12, 16, FontWeight.SemiBold),
    labelSmall = text(11, 16, FontWeight.Normal),
  )
}

/** 页面左右留白：手机 20dp，宽屏 32dp。 */
val PageEdge: Dp
  @Composable get() = if (LocalConfiguration.current.screenWidthDp >= 600) 32.dp else 20.dp

/**
 * MaterialTheme 只当颜色和字号的载体；界面控件一律用本模块的玻璃风格实现，
 * 不使用 Material 成品按钮、菜单、对话框和水波纹。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BilissTheme(settings: AppSettings, content: @Composable () -> Unit) {
  val dark =
    when (settings.themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.LIGHT -> false
      ThemeMode.DARK -> true
    }
  val scheme = (if (dark) DarkSchemes else LightSchemes).getValue(settings.themeAccent)
  CompositionLocalProvider(
    LocalAppSettings provides settings,
    // 字号由界面自己排版，不跟系统字体大小，避免撑坏卡片和控件。
    LocalDensity provides Density(LocalDensity.current.density, 1f),
    LocalIndication provides NoIndication,
    LocalRippleConfiguration provides null,
  ) {
    MaterialTheme(scheme, AppShapes, AppTypography) {
      CompositionLocalProvider(
        LocalContentColor provides scheme.onSurface,
        LocalTextStyle provides AppTypography.bodyMedium,
        content = content,
      )
    }
  }
}

/** 所有页面顶上的大标题。 */
val BigTitle = TextStyle(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp)
