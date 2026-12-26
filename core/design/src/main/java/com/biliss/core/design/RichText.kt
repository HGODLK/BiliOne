package com.biliss.core.design

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.biliss.core.bili.RichToken

/** 正文里的链接点击去向，由 app 统一接到页面栈。 */
val LocalRichLinkHandler = staticCompositionLocalOf<(RichToken) -> Unit> { {} }

/** 渲染 [tokens]：表情为行内图片，@、视频、专栏、链接和时间点可点击。 */
@Composable
fun RichText(
  tokens: List<RichToken>,
  modifier: Modifier = Modifier,
  style: TextStyle = MaterialTheme.typography.bodyMedium,
  color: Color = MaterialTheme.colorScheme.onSurface,
  maxLines: Int = Int.MAX_VALUE,
  onOverflow: (Boolean) -> Unit = {},
  onTime: ((Long) -> Unit)? = null,
) {
  val handler by rememberUpdatedState(LocalRichLinkHandler.current)
  val seek by rememberUpdatedState(onTime)
  val accent = MaterialTheme.colorScheme.primary
  val text = remember(tokens, accent) {
    val styles = TextLinkStyles(SpanStyle(color = accent, fontWeight = FontWeight.Medium))
    buildAnnotatedString {
      tokens.forEachIndexed { index, token ->
        fun link(label: String) = withLink(LinkAnnotation.Clickable("$index", styles) {
          if (token is RichToken.Time) seek?.invoke(token.seconds) else handler(token)
        }) { append(label) }
        when (token) {
          is RichToken.Text -> append(token.value)
          is RichToken.Emote -> appendInlineContent(token.token, token.token)
          is RichToken.Mention -> link("@${token.name}")
          is RichToken.Video -> link("▶ ${token.title}")
          is RichToken.Article -> link("≡ ${token.title}")
          is RichToken.Link -> link(token.title)
          is RichToken.Time -> if (seek != null) link(token.text) else append(token.text)
        }
      }
    }
  }
  val inline = remember(tokens) {
    tokens.filterIsInstance<RichToken.Emote>().distinctBy { it.token }.associate { emote ->
      emote.token to InlineTextContent(Placeholder(1.45.em, 1.45.em, PlaceholderVerticalAlign.Center)) {
        AsyncImage(sizedImageUrl(emote.url, 96, 96, crop = false), emote.token)
      }
    }
  }
  Text(text, modifier, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    inlineContent = inline, onTextLayout = { onOverflow(it.hasVisualOverflow) })
}
