package com.biliss.feature.controller

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BangumiExploreCategory
import com.biliss.core.bili.UserInfo
import com.biliss.core.design.ControllerMode
import com.biliss.core.design.Corner
import com.biliss.core.design.GlassTone
import com.biliss.core.design.LocalGlassBackdrop
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.PadKey
import com.biliss.core.design.PadKeys
import com.biliss.core.design.PadQuestion
import com.biliss.core.design.Spinner
import com.biliss.core.design.glass
import com.biliss.core.design.glassBackdrop
import com.biliss.core.design.pressable
import com.biliss.core.design.rememberGlassBackdrop
import com.biliss.core.motion.Pace
import com.biliss.core.motion.motionTween
import com.biliss.core.navigation.Route
import com.biliss.core.player.RecentVideoStore
import com.biliss.feature.account.LoginState
import com.biliss.feature.account.LoginViewModel
import com.biliss.feature.account.QrCode
import com.biliss.feature.account.words
import com.biliss.feature.bangumi.BangumiHomeViewModel
import com.biliss.feature.live.LiveHomeViewModel
import com.biliss.feature.search.SearchViewModel
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 按 960×540 排版再整体放大，手机横着和平板看到的比例一样。 */
@Composable
internal fun PadCanvas(content: @Composable BoxScope.() -> Unit) {
  BoxWithConstraints(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalDensity provides padDensity(maxWidth.value, maxHeight.value)) { Box(Modifier.fillMaxSize(), content = content) }
  }
}

@Composable
internal fun padDensity(width: Float, height: Float): Density = Density(LocalDensity.current.density * minOf(width / 960f, height / 540f).coerceIn(.8f, 2.4f), 1f)

/** 主页上光标在哪。 */
@Stable
internal class PadHome {
  var section by mutableStateOf(PadSection.RECOMMEND)
  /** 光标在左边的玻璃栏里；[spot] 最后一格是返回触屏。 */
  var railed by mutableStateOf(false)
  var spot by mutableIntStateOf(0)
  val cursors = PadSection.entries.associateWith { ShelfCursor() }
  val search = PadSearch()
  var channel by mutableStateOf<BangumiExploreCategory?>(null)
  var login by mutableStateOf(false)
  var play by mutableStateOf<PadPlay?>(null)
  /** 正往回缩，主页已经接得住按键之前的这一小段。 */
  private var serial = 0
  private var origin: ShelfCursor? = null

  val cursor: ShelfCursor
    get() = if (section == PadSection.SEARCH) search.cursor else cursors.getValue(section)

  fun open(route: Route, cover: String) {
    val flies = play == null
    if (flies) origin = cursor
    play = PadPlay(route, cover, flies, ++serial)
  }

  fun from(): Rect? = origin?.rect()

  fun enter(target: PadSection) {
    section = target
    railed = false
  }
}

/** 控制器模式的整套界面：左边一条玻璃，右边一排排大封面，点开就全屏放。 */
@Composable
fun ControllerRoot(
  /** 从触屏带过来的、刚才正在看的。 */
  carried: PadRecent?,
  onCarried: () -> Unit,
) {
  val home = remember { PadHome() }
  val overlay = LocalOverlay.current
  val scope = rememberCoroutineScope()
  val activity = LocalActivity.current
  val app = LocalContext.current.applicationContext as Application
  val user by AccountCenter.user.collectAsStateWithLifecycle()
  val accounts by AccountCenter.accounts.collectAsStateWithLifecycle()
  val recent = viewModel(key = "pad/recent/${user.mid}") { RecentModel(user.mid, RecentVideoStore.get(app).video.value?.recent()) }
  LaunchedEffect(carried) { if (carried != null) { recent.watched(carried); home.cursors.getValue(PadSection.RECOMMEND).select(RecentRow); onCarried() } }

  val searching = viewModel(key = "pad/search") { SearchViewModel(app, "") }
  val library = viewModel(key = "pad/library/${user.mid}") { LibraryModel(user.mid) }
  val series = viewModel(key = "pad/bangumi/${user.mid}") { BangumiHomeViewModel(user.mid, app) }
  val found = searchShelves(searching, home.search, home::open)
  val content = when (home.section) {
    PadSection.RECOMMEND -> recommend(recent, home::open)
    PadSection.BANGUMI -> bangumi(series, home.channel, { home.channel = it }, home::open)
    PadSection.LIVE -> live(viewModel(key = "pad/live/${user.mid}") { LiveHomeViewModel() }, home::open)
    PadSection.MINE -> mine(library, accounts, user.mid, home::open, { if (it != user.mid && !AccountCenter.switchTo(it)) overlay.toast("这个账号要重新登录") }, { home.login = true })
    PadSection.SEARCH -> null
  }
  // 在侧栏里上下走，停下来的那一项才换右边。
  LaunchedEffect(home.spot, home.railed) {
    val target = PadSection.entries.getOrNull(home.spot) ?: return@LaunchedEffect
    if (!home.railed || target == home.section) return@LaunchedEffect
    delay(160)
    home.section = target
  }

  fun more(item: PadItem?) {
    val card = item?.id?.removePrefix("v:")?.takeIf { item.id.startsWith("v:") }
    overlay.panel() {
      PadChoices(item?.title ?: home.section.label, "", buildList {
        if (card != null) {
          val later = com.biliss.core.navigation.watchLaterAction(card, scope, overlay) {
            overlay.dismiss()
            overlay.toast("先到“我的”里登录")
          }
          add(PadChoice(later.first, Icons.Rounded.WatchLater, act = later.second))
        }
        add(PadChoice("刷新这一页", Icons.Rounded.Refresh) { overlay.dismiss(); content?.refresh?.invoke() })
      }, 0, overlay::dismiss)
    }
  }
  fun quit() = overlay.panel() {
    PadChoices("退出 BiliOne？", "", listOf(PadChoice("退出") { overlay.dismiss(); activity?.finish() }, PadChoice("再看看", act = overlay::dismiss)), 1, overlay::dismiss)
  }

  fun toRail() {
    home.spot = home.section.ordinal
    home.railed = true
  }
  BackHandler { ControllerMode.back() }
  PadKeys(home.play == null && !home.login) { press ->
    // 面板没有自己接按键的（人机验证），交还给系统。
    if (overlay.open) return@PadKeys false
    if (!press.down) return@PadKeys true
    if (press.repeat > 0 && (press.key == PadKey.OK || press.key == PadKey.BACK || press.key == PadKey.MENU)) return@PadKeys true
    if (home.railed) when (press.key) {
      PadKey.UP -> home.spot = (home.spot - 1).coerceAtLeast(0)
      PadKey.DOWN -> home.spot = (home.spot + 1).coerceAtMost(PadSection.entries.size)
      PadKey.RIGHT, PadKey.OK -> PadSection.entries.getOrNull(home.spot).let { if (it != null) home.enter(it) else if (press.key == PadKey.OK) ControllerMode.ask(PadQuestion.LEAVE) }
      PadKey.BACK -> quit()
      PadKey.MENU, PadKey.LEFT -> Unit
    } else if (home.section == PadSection.SEARCH) {
      if (!home.search.press(press.key, searching)) toRail()
    } else when (press.key) {
      PadKey.OK -> if (content?.error != null && content.shelves.isEmpty()) content.refresh() else home.cursor.item?.act?.invoke()
      PadKey.BACK -> toRail()
      PadKey.MENU -> more(home.cursor.item)
      else -> if (!home.cursor.move(press.key) && press.key == PadKey.LEFT) toRail()
    }
    true
  }

  PadHomeStage(home, content, searching, found, user)

  home.play?.let { play ->
    val stage = remember { PadStageHost(home::from, home::open, onLeaving = { seen ->
      // 先落回原来的卡片，停一拍，再把它排到第一个。
      if (seen != null) scope.launch {
        delay(760)
        if (home.section == PadSection.RECOMMEND && home.cursor.row == RecentRow) home.cursor.select(RecentRow)
        recent.watched(seen)
        (seen.route as? Route.Bangumi)?.let { series.watched(series.state.value.watching.filter { card -> card.seasonId == it.seasonId }.map { card -> card.id }) }
        library.refreshHistory()
      }
    }, onClosed = { home.play = null }) }
    key(play.key) { PadPlayer(play, stage) }
  }
  if (home.login) PadLogin { home.login = false }
}

@Composable
private fun PadHomeStage(home: PadHome, content: PadContent?, searching: SearchViewModel, found: List<PadShelf>, user: UserInfo) {
  val backdrop = rememberGlassBackdrop()
  val colors = MaterialTheme.colorScheme
  var hue by remember { mutableStateOf<Color?>(null) }
  // 背景跟着选中的封面慢慢换颜色，很淡，字始终看得清。
  val glow = animateColorAsState((hue ?: colors.background).copy(alpha = if (hue == null) 0f else .3f), motionTween(Pace.LIGHT), label = "glow")
  val back by remember { derivedStateOf { home.play == null } }
  // 侧栏展开时内容一起往右让，名字不压在封面上。
  val aside = animateFloatAsState(if (home.railed) 1f else 0f, motionTween(), label = "aside")
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().glassBackdrop(backdrop).background(colors.background).drawBehind {
      drawRect(Brush.radialGradient(listOf(glow.value, glow.value.copy(alpha = 0f)), Offset(size.width * .72f, size.height * .1f), size.width * .8f))
    }) {
      PadCanvas {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).graphicsLayer { translationX = (RAIL_OPEN - RAIL).dp.toPx() * aside.value }) {
          AnimatedContent(home.section, Modifier.fillMaxSize(), transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            (slideInVertically(motionTween()) { it / 10 * side } + fadeIn(motionTween()) togetherWith slideOutVertically(motionTween()) { -it / 10 * side } + fadeOut(motionTween(Pace.TOUCH))) using null
          }, label = "section") { shown ->
            val here = shown == home.section
            val focused = here && !home.railed && back
            if (shown == PadSection.SEARCH) PadSearchPage(searching, home.search, found, focused, INSET.dp)
            else {
              // 换走的那页留着最后的样子滑出去。
              val last = remember { arrayOfNulls<PadContent>(1) }
              if (here && content != null) last[0] = content
              last[0]?.let { page ->
                Shelves(page.shelves, home.cursors.getValue(shown), focused, start = INSET, top = 34f, onColor = { if (here) hue = it })
                if (page.error != null) Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                  Text(page.error, style = MaterialTheme.typography.titleMedium)
                  Text("按确认重试", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else if (page.busy) Spinner(Modifier.align(Alignment.Center))
              }
            }
          }
        }
      }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
      PadCanvas { Rail(home, user, Modifier.windowInsetsPadding(WindowInsets.displayCutout)) }
    }
  }
}

/** 左边那条玻璃：平时只有图标，光标进来就展开出名字。 */
@Composable
private fun BoxScope.Rail(home: PadHome, user: UserInfo, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val open = animateFloatAsState(if (home.railed) 1f else 0f, motionTween(), label = "rail")
  val target = if (home.railed) home.spot else home.section.ordinal
  val at = animateFloatAsState(target.toFloat(), motionTween(), label = "at")
  val count = PadSection.entries.size
  Column(modifier.align(Alignment.CenterStart).padding(start = 16.dp, top = 18.dp, bottom = 18.dp).fillMaxHeight()
    .layout { measurable, constraints ->
      val width = lerp(RAIL.dp, RAIL_OPEN.dp, open.value).roundToPx()
      val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
      layout(width, placeable.height) { placeable.place(0, 0) }
    }.glass(RoundedCornerShape(Corner.Panel), GlassTone.BAR).drawBehind {
      // 选中块在几项之间滑；最后一格贴着底边。
      val cell = CELL.dp.toPx()
      val gap = 6.dp.toPx()
      val top = 8.dp.toPx()
      val bottom = size.height - top - cell
      val list = top + cell * minOf(at.value, count - 1f)
      val y = if (at.value <= count - 1) list else list + (bottom - list) * (at.value - (count - 1))
      drawRoundRect(lerp(colors.onSurface.copy(alpha = .1f), colors.onSurface, open.value), Offset(gap, y + gap / 2), Size(size.width - gap * 2, cell - gap), CornerRadius(20.dp.toPx()))
    }.padding(vertical = 8.dp)) {
    PadSection.entries.forEach { entry -> RailEntry(entry.icon, if (entry == PadSection.MINE && user.isLogin) user.name else entry.label, { (1f - abs(at.value - entry.ordinal)).coerceIn(0f, 1f) * open.value }, { open.value }) }
    Spacer(Modifier.weight(1f))
    RailEntry(Icons.Rounded.TouchApp, "返回触屏模式", { (at.value - (count - 1)).coerceIn(0f, 1f) * open.value }, { open.value }, Modifier.pressable { ControllerMode.ask(PadQuestion.LEAVE) })
  }
}

@Composable
private fun RailEntry(icon: ImageVector, label: String, on: () -> Float, open: () -> Float, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val ink by remember(colors) { derivedStateOf { lerp(colors.onSurface, colors.surface, on()) } }
  Row(modifier.fillMaxWidth().height(CELL.dp).padding(start = 17.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(icon, label, Modifier.size(22.dp), tint = ink)
    Text(label, Modifier.requiredWidth(110.dp).graphicsLayer { alpha = open() }, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** 用手机扫码登录；登上以后自己收起。 */
@Composable
private fun PadLogin(onDone: () -> Unit) {
  val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
  DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
  val model = viewModel(owner) { LoginViewModel() }
  val state by model.state.collectAsStateWithLifecycle()
  LaunchedEffect(state) { if (state == LoginState.Success) { delay(700); onDone() } }
  PadKeys { press ->
    if (press.first && press.key == PadKey.BACK) onDone()
    if (press.first && press.key == PadKey.OK && state is LoginState.Failed) model.start()
    true
  }
  var shown by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { shown = true }
  val fade by animateFloatAsState(if (shown) 1f else 0f, motionTween(), label = "login")
  Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(MaterialTheme.colorScheme.background)) {
    PadCanvas {
      Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(230.dp).background(Color.White, RoundedCornerShape(Corner.Panel)).padding(22.dp), contentAlignment = Alignment.Center) {
          when (val now = state) {
            is LoginState.Waiting -> QrCode(now.url, Modifier.fillMaxSize())
            LoginState.Loading -> Spinner(color = Color.Black)
            LoginState.Success -> Text("欢迎回来", color = Color.Black, style = MaterialTheme.typography.titleLarge)
            is LoginState.Failed -> Text("按确认重试", color = Color.Black, style = MaterialTheme.typography.titleMedium)
          }
        }
        Text(state.words(), style = MaterialTheme.typography.titleLarge)
        Text("登录信息只保存在这台设备上，按返回取消", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}

/** 封面从这里开始排，左边让出玻璃栏。 */
private const val INSET = 104f
private const val RAIL = 56
private const val RAIL_OPEN = 186
private const val CELL = 50
