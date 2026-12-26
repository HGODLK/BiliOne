package com.biliss.core.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** 卡片展开时分开走的几样东西；没有登记、或页面里没有对应位置的，都算在 [CARD] 里跟着淡掉。 */
enum class CardPart {
  /** 整张卡：它的范围长成整页。 */
  CARD,
  TITLE,
  NAME,
  FACE,
  /** 动态的正文和图片。 */
  BODY,
  MEDIA,
}

/** 卡片和页面之间的联系，由调用方接到页面栈；卡片自身不知道页面栈的存在。默认什么都不接。 */
open class CardAnchors {
  open val cover: Modifier get() = Modifier
  open val phoneVideoCover: Modifier get() = cover

  /** 挂在封面以外的字、头像和遮罩上：点开前先淡掉，封面落回来以后再显出。 */
  open val words: Modifier get() = Modifier

  /** 文字要给出字号 [font]，两头字号不同时才能按比例缩放；[corner] 只对整张卡有用。 */
  open fun part(part: CardPart, font: TextUnit = TextUnit.Unspecified, corner: Dp = 0.dp): Modifier = Modifier

  /** 只给图文动态：整张卡已经离开原位，底色也不该再画。 */
  open fun lifted(): Boolean = false

  /** 只给图文动态：卡片底的渐变两端，展开时由整页接着画。 */
  open fun surface(colors: () -> Pair<Color, Color>) = Unit
}

val NoAnchors = CardAnchors()
