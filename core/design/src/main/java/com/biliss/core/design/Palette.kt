package com.biliss.core.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.biliss.core.settings.ThemeAccent

/** 主题色只点在开关状态、链接和播放进度这类小地方；底色、按钮和文字一律中性。 */
private data class Accent(val light: Color, val onLight: Color, val dark: Color, val onDark: Color)

private fun ThemeAccent.accent(): Accent = when (this) {
  ThemeAccent.CYAN -> Accent(Color(0xFF1A7B8B), Color.White, Color(0xFF66D3E5), Color(0xFF00363E))
  ThemeAccent.BILI_PINK -> Accent(Color(0xFFFB7299), Color.White, Color(0xFFFB7299), Color(0xFF5F1134))
  ThemeAccent.BLUE -> Accent(Color(0xFF3566A8), Color.White, Color(0xFFAAC7FF), Color(0xFF003064))
  ThemeAccent.PURPLE -> Accent(Color(0xFF73558F), Color.White, Color(0xFFDDB9F8), Color(0xFF42245C))
  ThemeAccent.GREEN -> Accent(Color(0xFF3F6F4A), Color.White, Color(0xFFA6D7AD), Color(0xFF12391E))
}

private fun light(accent: Accent): ColorScheme = lightColorScheme(
  primary = accent.light, onPrimary = accent.onLight,
  background = Color.White, onBackground = Color(0xFF19202C),
  surface = Color.White, onSurface = Color(0xFF19202C),
  surfaceVariant = Color(0xFFF4F5F7), onSurfaceVariant = Color(0xFF687181),
  surfaceContainerLow = Color(0xFFF7F8FA), surfaceContainer = Color(0xFFF3F4F6),
  surfaceContainerHigh = Color(0xFFECEEF2), surfaceContainerHighest = Color(0xFFE5E8ED),
  outline = Color(0xFFDCE0E6), outlineVariant = Color(0xFFE4E7ED), surfaceTint = Color.Transparent,
  error = Color(0xFFC62828), onError = Color.White,
)

private fun dark(accent: Accent): ColorScheme = darkColorScheme(
  primary = accent.dark, onPrimary = accent.onDark,
  background = Color(0xFF121314), onBackground = Color(0xFFF1F1F1),
  surface = Color(0xFF121314), onSurface = Color(0xFFF1F1F1),
  surfaceVariant = Color(0xFF292B2D), onSurfaceVariant = Color(0xFFBCC0C3),
  surfaceContainerLow = Color(0xFF191A1B), surfaceContainer = Color(0xFF202123),
  surfaceContainerHigh = Color(0xFF292B2D), surfaceContainerHighest = Color(0xFF343638),
  outline = Color(0xFF858A8E), outlineVariant = Color(0xFF424548), surfaceTint = Color.Transparent,
  error = Color(0xFFFF8A85), onError = Color(0xFF690005),
)

internal val LightSchemes = ThemeAccent.entries.associateWith { light(it.accent()) }
internal val DarkSchemes = ThemeAccent.entries.associateWith { dark(it.accent()) }

/** 设置页色板上的样色。 */
fun ThemeAccent.sample(dark: Boolean): Color = accent().let { if (dark) it.dark else it.light }
