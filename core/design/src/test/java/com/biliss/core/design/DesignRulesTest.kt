package com.biliss.core.design

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignRulesTest {
  @Test fun 居中裁切后使用标题区域而非全图主色() {
    val pixels = IntArray(20 * 10) { -1 }
    for (y in 6..9) for (x in 5..9) pixels[y * 20 + x] = android.graphics.Color.BLACK
    val area = androidx.compose.ui.unit.IntSize(100, 100)
    val title = androidx.compose.ui.unit.IntSize(50, 40)
    assertEquals(androidx.compose.ui.graphics.Color.White, sheetInk(textRegionColor(pixels, 20, 10, area, title)))
    pixels.fill(-1)
    assertEquals(androidx.compose.ui.graphics.Color.Black, sheetInk(textRegionColor(pixels, 20, 10, area, title)))
  }

  @Test fun 文字随底色深浅切换() {
    assertEquals(androidx.compose.ui.graphics.Color.White, sheetInk(androidx.compose.ui.graphics.Color.Black))
    assertEquals(androidx.compose.ui.graphics.Color.Black, sheetInk(androidx.compose.ui.graphics.Color.White))
  }

  /** 界面统一用玻璃风格控件；material3 只允许作为主题载体以及 Text、Icon。 */
  @Test fun 界面不使用MD3成品控件() {
    val allowed = setOf(
      "MaterialTheme", "Text", "Icon", "Typography", "Shapes", "LocalContentColor", "LocalTextStyle",
      "LocalRippleConfiguration", "ExperimentalMaterial3Api", "lightColorScheme", "darkColorScheme", "ColorScheme",
    )
    val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    val sources = listOf("core", "feature", "app").map { File(root, it) }.flatMap { dir ->
      dir.walkTopDown().onEnter { it.name != "build" }.filter { it.extension == "kt" && "main" in it.invariantSeparatorsPath.split('/') }
    }
    assertTrue("没有扫描到源码", sources.size > 40)
    val usage = Regex("""androidx\.compose\.material3\.([\w.*]+)""")
    val offenders = sources.flatMap { file ->
      usage.findAll(file.readText()).map { it.groupValues[1] }.filter { it !in allowed }.map { "${file.name}: $it" }
    }
    assertEquals(emptyList<String>(), offenders)
  }

  /** 圆角和颜色只从 `Spec.kt`、主题里取；曲线只用 `core/motion`。 */
  @Test fun 页面里不写死圆角颜色和曲线() {
    val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    val rules = listOf(Regex("""RoundedCornerShape\([^)\n]*\d\.dp"""), Regex("""Color\(0x[0-9A-Fa-f]{8}\)"""), Regex("""androidx\.compose\.animation\.core\.(tween|spring|CubicBezierEasing|FastOut\w+)"""))
    val offenders = listOf("feature", "app").flatMap { dir ->
      File(root, dir).walkTopDown().onEnter { it.name != "build" }.filter { it.extension == "kt" && "main" in it.invariantSeparatorsPath.split('/') }
    }.flatMap { file -> rules.flatMap { rule -> rule.findAll(file.readText()).map { "${file.name}: ${it.value}" } } }
    assertEquals(emptyList<String>(), offenders)
  }

  /** 快慢只有 `Pace`、`Pull` 里那几档，写数字的一律不过（错开的几十毫秒除外）。 */
  @Test fun 动画快慢只用公共的几档() {
    val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    val rule = Regex("""motion(Tween|Spring)(<\w+>)?\(\s*(millis = |stiffness = )?\d[^)]*\)""")
    val offenders = listOf("core", "feature", "app").flatMap { dir ->
      File(root, dir).walkTopDown().onEnter { it.name != "build" }.filter { it.extension == "kt" && "main" in it.invariantSeparatorsPath.split('/') }
    }.flatMap { file -> rule.findAll(file.readText()).map { "${file.name}: ${it.value}" } }
    assertEquals(emptyList<String>(), offenders)
  }

  @Test fun 播放量与时长格式() {
    assertEquals("9999", formatCount(9_999))
    assertEquals("12.3万", formatCount(123_999))
    assertEquals("1亿", formatCount(100_000_000))
    assertEquals("1:02:03", formatDuration(3_723))
  }

  @Test fun 取色忽略透明像素并偏向鲜艳颜色() {
    assertEquals(0f, dominantHue(intArrayOf(0x00FF0000)).chroma, 0f)
    val hue = dominantHue(IntArray(90) { 0xFF101010.toInt() } + IntArray(10) { 0xFFFF0000.toInt() })
    assertTrue(hue.hue < 15f || hue.hue > 345f)
    assertTrue(hue.chroma > 0f)
  }
}
