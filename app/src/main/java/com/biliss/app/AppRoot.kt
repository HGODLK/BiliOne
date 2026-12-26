package com.biliss.app

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.biliss.core.bili.ArticleItem
import com.biliss.core.bili.RichToken
import com.biliss.core.design.ControllerMode
import com.biliss.core.design.ImageViewerHost
import com.biliss.core.design.ImageViewerState
import com.biliss.core.design.LocalImageViewer
import com.biliss.core.design.LocalRichLinkHandler
import com.biliss.core.design.OverlayHost
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.LocalPageStack
import com.biliss.core.navigation.PageHost
import com.biliss.core.navigation.PageStack
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.rememberPageStack
import com.biliss.core.navigation.videoStub
import com.biliss.core.offline.OfflineManager
import com.biliss.feature.account.LoginPage
import com.biliss.feature.account.RiskControlHost
import com.biliss.feature.article.ArticlePage
import com.biliss.feature.bangumi.BangumiPage
import com.biliss.feature.bangumi.BangumiSearchPage
import com.biliss.feature.bangumi.Featured
import com.biliss.feature.bangumi.LocalBangumiDownload
import com.biliss.feature.controller.ControllerQuestions
import com.biliss.feature.controller.ControllerRoot
import com.biliss.feature.controller.PadRecent
import com.biliss.feature.dynamic.DynamicPage
import com.biliss.feature.library.ChatPage
import com.biliss.feature.library.FolderPage
import com.biliss.feature.library.FollowingPage
import com.biliss.feature.library.HistoryPage
import com.biliss.feature.library.MessagesPage
import com.biliss.feature.library.WatchLaterPage
import com.biliss.feature.live.LivePage
import com.biliss.feature.offline.OfflinePage
import com.biliss.feature.offline.rememberBangumiDownload
import com.biliss.feature.offline.rememberVideoDownload
import com.biliss.feature.search.SearchPage
import com.biliss.feature.settings.ComponentsPage
import com.biliss.feature.settings.SettingsPage
import com.biliss.feature.settings.UpdateHost
import com.biliss.feature.space.CollectionPage
import com.biliss.feature.space.SpacePage
import com.biliss.feature.video.LocalVideoDownload
import com.biliss.feature.video.VideoPage
import kotlinx.coroutines.delay

/** 只负责把根页面、页面栈和全局宿主接起来；业务状态都在各自模块里。 */
@Composable
fun AppRoot() {
  val stack = rememberPageStack<Route>()
  val viewer = remember { ImageViewerState() }
  val uri = LocalUriHandler.current
  CompositionLocalProvider(
    LocalPageStack provides stack,
    LocalImageViewer provides viewer,
    LocalRichLinkHandler provides { token -> stack.follow(token) { url -> runCatching { uri.openUri(url) } } },
  ) {
    OverlayHost {
      // 首屏稳定后再检查有没有没下完的缓存。
      val context = LocalContext.current
      LaunchedEffect(Unit) { delay(3_000); OfflineManager.get(context); Featured.prepare(context) }
      LaunchedEffect(stack) { DebugCommands.routes.collect(stack::openPlain) }
      var carried by remember { mutableStateOf<PadRecent?>(null) }
      Crossfade(ControllerMode.active, animationSpec = motionTween(Pace.PAGE), label = "mode") { pad ->
        if (pad) ControllerRoot(carried) { carried = null } else UpdateHost(BuildConfig.VERSION_NAME) { TouchRoot(stack, viewer) }
      }
      RiskControlHost()
      ControllerQuestions { carried = takeOver(context, stack) }
    }
  }
}

/** 触屏的整套界面。 */
@Composable
private fun TouchRoot(stack: PageStack<Route>, viewer: ImageViewerState) {
  CompositionLocalProvider(LocalVideoDownload provides rememberVideoDownload(), LocalBangumiDownload provides rememberBangumiDownload()) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
      RootShell(stack) { root -> PageHost(stack, MaterialTheme.colorScheme.background, root) { frame ->
        when (val route = frame.route) {
          is Route.Video -> VideoPage(route, frame, stack)
          is Route.Dynamic -> DynamicPage(route)
          is Route.Login -> LoginPage()
          is Route.Live -> LivePage(route, frame, stack)
          is Route.Search -> SearchPage(route)
          is Route.Space -> SpacePage(route)
          is Route.Collection -> CollectionPage(route)
          is Route.Bangumi -> BangumiPage(route, frame, stack)
          is Route.BangumiSearch -> BangumiSearchPage(route)
          is Route.Article -> ArticlePage(route)
          is Route.Folder -> FolderPage(route)
          is Route.History -> HistoryPage()
          is Route.WatchLater -> WatchLaterPage()
          is Route.Following -> FollowingPage()
          is Route.Messages -> MessagesPage()
          is Route.Chat -> ChatPage(route)
          is Route.Offline -> OfflinePage()
          is Route.Settings -> SettingsPage(BuildConfig.VERSION_NAME)
          is Route.Components -> ComponentsPage()
        }
      } }
      ImageViewerHost(viewer)
    }
  }
}

/** 正文、评论里的链接：能在应用内打开的都进页面栈，其余交给系统。 */
private fun PageStack<Route>.follow(token: RichToken, openExternal: (String) -> Unit) {
  when (token) {
    is RichToken.Video -> openPlain(Route.Video(videoStub(token.id, token.title)))
    is RichToken.Mention -> openPlain(Route.Space(token.mid, token.name))
    is RichToken.Article -> openPlain(Route.Article(ArticleItem(token.id, token.title)))
    is RichToken.Link -> openExternal(token.url)
    else -> Unit
  }
}
