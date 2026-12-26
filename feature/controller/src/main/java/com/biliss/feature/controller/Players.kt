package com.biliss.feature.controller

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.videoCoinLimit
import com.biliss.core.danmaku.DanmakuLayer
import com.biliss.core.danmaku.liveDanmakuStyle
import com.biliss.core.danmaku.rememberDanmakuState
import com.biliss.core.design.LocalAppSettings
import com.biliss.core.design.LocalOverlay
import com.biliss.core.design.OverlayState
import com.biliss.core.design.formatCount
import com.biliss.core.design.formatDuration
import com.biliss.core.navigation.Route
import com.biliss.core.player.PlaybackRequest
import com.biliss.core.player.PlaybackSnapshot
import com.biliss.core.player.PlaybackStatus
import com.biliss.core.player.RecentVideo
import com.biliss.core.playerui.PlayerController
import com.biliss.core.playerui.RememberRecent
import com.biliss.core.playerui.SubtitleLayer
import com.biliss.core.playerui.VodDanmakuLayer
import com.biliss.core.playerui.ownedSnapshot
import com.biliss.core.playerui.rememberPlayerController
import com.biliss.core.playerui.rememberVodDanmaku
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.SettingsStore
import com.biliss.feature.bangumi.BangumiViewModel
import com.biliss.feature.bangumi.fullTitle
import com.biliss.feature.bangumi.group
import com.biliss.feature.bangumi.isMovie
import com.biliss.feature.bangumi.label
import com.biliss.feature.bangumi.next
import com.biliss.feature.live.LiveRoomViewModel
import com.biliss.feature.live.toDanmaku
import com.biliss.feature.video.NextEpisode
import com.biliss.feature.video.VideoUiState
import com.biliss.feature.video.VideoViewModel
import com.biliss.feature.video.allEpisodes
import com.biliss.feature.video.nextEpisode
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/** 每次打开各有一份页面状态，关掉就清，不和触屏页面混在一起。 */
@Composable
internal fun PadPlayer(play: PadPlay, host: PadStageHost) {
  val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
  DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
  CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
    when (val route = play.route) {
      is Route.Video -> PadVideo(route, play, host)
      is Route.Bangumi -> PadBangumi(route, play, host)
      is Route.Live -> PadLive(route, play, host)
      else -> LaunchedEffect(play) { host.onClosed() }
    }
  }
}

private fun PlayerController.share(): Float? = clock.durationMs.takeIf { it > 0 }?.let { (clock.positionMs / it.toFloat()).coerceIn(0f, 1f) }

@Composable
private fun PadVideo(route: Route.Video, play: PadPlay, host: PadStageHost) {
  val model = viewModel { VideoViewModel(route) }
  val state by model.state.collectAsStateWithLifecycle()
  val controller = rememberPlayerController(play.key)
  val danmaku = rememberVodDanmaku(controller)
  val snapshot = rememberUpdatedState(controller.ownedSnapshot())
  val settings = rememberUpdatedState(LocalAppSettings.current)
  val store = SettingsStore.get(LocalContext.current)
  val overlay = LocalOverlay.current
  val info = state.info
  val episodes = videoEpisodes({ state }, model)
  val next = nextEpisode(info, state.page)
  RememberRecent(controller, info?.let { it.bvid to state.page }) {
    info?.let { RecentVideo(it.bvid, it.aid, it.title, it.coverUrl.ifBlank { state.card.coverUrl }, it.uploaderName, 0L, 0L, state.page?.page ?: 1, state.page?.cid ?: 0L) }
  }
  PadStage(play, controller, host, info?.title ?: state.card.title, state.page?.takeIf { (info?.pages?.size ?: 0) > 1 }?.part ?: info?.uploaderName ?: state.card.uploaderName,
    mediaKey = state.selection,
    onLoad = { ready ->
      controller.engine.load(PlaybackRequest(key = play.key, videoUrl = state.url, title = info?.title ?: state.card.title, artist = state.card.uploaderName,
        coverUrl = state.card.coverUrl, page = state.page, startPositionMs = model.takeStartPosition(), playWhenReady = ready))
    },
    recent = {
      val card = state.card.copy(title = info?.title ?: state.card.title, uploaderName = info?.uploaderName ?: state.card.uploaderName, coverUrl = info?.coverUrl?.ifBlank { null } ?: state.card.coverUrl)
      val at = if (controller.ended) 0L else controller.clock.positionMs
      Route.Video(card, state.page, at).let { PadRecent(recentId(it), card.title, card.uploaderName, card.coverUrl, it, controller.share()) }
    },
    buttons = { deck -> vodButtons(deck, controller, snapshot::value, settings::value, store, episodes) },
    menu = { deck ->
      PadBoard("menu", "这个视频") {
        val given = state.engagement
        val limit = videoCoinLimit(info?.copyright ?: 1)
        listOf(
          PadItem("like", if (given.liked) "已点赞" else "点赞", formatCount(state.info?.likeCount ?: 0L), icon = if (given.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt) { signed(overlay) { model.toggleLike(overlay::toast) } },
          PadItem("coin", if (given.coins >= limit) "已投 ${given.coins} 枚" else "投币", formatCount(state.info?.coinCount ?: 0L), icon = Icons.Rounded.MonetizationOn) {
            signed(overlay) {
              if (given.coins >= limit) overlay.toast("这个视频最多投 $limit 枚")
              else deck.open(PadBoard("coins", "投币") {
                (1..(limit - given.coins)).map { count ->
                  PadItem("coin$count", "投 $count 枚", "") {
                    deck.hide()
                    model.coin(count, false, overlay::toast)
                  }
                }
              })
            }
          },
          PadItem("favorite", if (given.favorited) "已收藏" else "收藏", formatCount(state.info?.favoriteCount ?: 0L), icon = if (given.favorited) Icons.Rounded.Star else Icons.Rounded.StarBorder) {
            signed(overlay) {
              model.favorites.open(overlay::toast) {
                deck.open(PadBoard("folders", "收藏到") {
                  model.favorites.folders.map { folder ->
                    PadItem("f${folder.id}", folder.title, "", chosen = folder.favorited) {
                      model.favorites.toggle(folder.id, overlay::toast)
                    }
                  }
                })
              }
            }
          },
        )
      }
    },
    next = next?.let { step ->
      when (step) {
        is NextEpisode.Page -> PadNext("P${step.page.page} ${step.page.part}", state.card.coverUrl) { model.play(step) }
        is NextEpisode.Episode -> PadNext(step.episode.title, step.episode.coverUrl) { model.play(step) }
      }
    },
    related = state.related, trouble = state.error, onRetry = model::load,
  ) { settled ->
    VodDanmakuLayer(controller, danmaku, settled)
    SubtitleLayer(controller, settled)
  }
}

/** 分 P 用文字，合集带封面；没得选就不给。选项每次重新读，换集后标记跟着走。 */
private fun videoEpisodes(state: () -> VideoUiState, model: VideoViewModel): ((PadDeck) -> PadBoard)? {
  val info = state().info ?: return null
  if (info.pages.size > 1) return { deck ->
    PadBoard("episodes", "选集") { state().info?.pages.orEmpty().map { PadItem("p${it.cid}", "P${it.page} ${it.part}", chosen = it.cid == state().page?.cid) { deck.hide(); model.selectPage(it) } } }
  }
  if ((info.collection?.allEpisodes()?.size ?: 0) < 2) return null
  return { deck ->
    PadBoard("episodes", info.collection?.title?.ifBlank { null } ?: "合集", ShelfKind.COVER) {
      state().info?.collection?.allEpisodes().orEmpty().map { PadItem("e${it.bvid}", it.title, it.uploaderName, it.coverUrl, formatDuration(it.durationSeconds), chosen = it.bvid == state().info?.bvid) { deck.hide(); model.selectEpisode(it) } }
    }
  }
}

@Composable
private fun PadBangumi(route: Route.Bangumi, play: PadPlay, host: PadStageHost) {
  val context = LocalContext.current.applicationContext
  val model = viewModel { BangumiViewModel(route, context.getSharedPreferences("bangumi_episode", Context.MODE_PRIVATE)) }
  val state by model.state.collectAsStateWithLifecycle()
  val controller = rememberPlayerController(play.key)
  val danmaku = rememberVodDanmaku(controller)
  val snapshot = rememberUpdatedState(controller.ownedSnapshot())
  val settings = rememberUpdatedState(LocalAppSettings.current)
  val store = SettingsStore.get(context)
  val overlay = LocalOverlay.current
  val season = state.season
  val episode = state.episode
  val type = season?.seasonType ?: 0
  val name = season?.title ?: route.title
  val part = episode?.fullTitle(type)?.takeIf { it.isNotBlank() && season?.isMovie() != true }.orEmpty()
  val cover = route.coverUrl.ifBlank { season?.coverUrl.orEmpty() }
  val episodes: ((PadDeck) -> PadBoard)? = if (season == null || season.group(episode?.id ?: 0L).size < 2) null else { deck ->
    PadBoard("episodes", "选集", ShelfKind.COVER) {
      state.season?.group(state.episode?.id ?: 0L).orEmpty().map { PadItem("e${it.id}", it.label(type), it.longTitle, it.coverUrl.ifBlank { cover }, formatDuration(it.durationSeconds), chosen = it.id == state.episode?.id) { deck.hide(); model.play(it) } }
    }
  }
  RememberRecent(controller, episode?.id) {
    if (season == null || episode == null) null
    else RecentVideo(episode.bvid, episode.aid, name, cover, part, 0L, 0L, seasonId = season.seasonId, episodeId = episode.id, seasonType = type)
  }
  PadStage(play, controller, host, name, part,
    mediaKey = episode?.let { state.selection },
    onLoad = { ready ->
      if (episode != null) controller.engine.load(PlaybackRequest(key = play.key, videoUrl = "https://www.bilibili.com/bangumi/play/ep${episode.id}", title = "$name  $part".trim(), artist = season?.typeName.orEmpty(),
        coverUrl = episode.coverUrl.ifBlank { cover }, startPositionMs = model.takeStartPosition(), playWhenReady = ready, seasonId = season?.seasonId ?: route.seasonId, seasonType = type))
    },
    recent = {
      Route.Bangumi(season?.seasonId ?: route.seasonId, episode?.id ?: route.episodeId, name, episode?.coverUrl?.ifBlank { null } ?: cover).let { PadRecent(recentId(it), name, part, it.coverUrl, it, controller.share()) }
    },
    buttons = { deck -> vodButtons(deck, controller, snapshot::value, settings::value, store, episodes) },
    menu = { deck ->
      PadBoard("menu", name) {
        val verb = if (type == 1 || type == 4) "追番" else "追剧"
        listOf(PadItem("follow", if (state.season?.followed == true) "已$verb" else verb, formatCount(season?.followCount ?: 0L), icon = if (state.season?.followed == true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) {
          signed(overlay) { model.toggleFollow(overlay::toast) }
        })
      }
    },
    next = episode?.let { season?.next(it.id) }?.let { PadNext(it.fullTitle(type), it.coverUrl.ifBlank { cover }) { model.play(it) } },
    related = state.related, trouble = state.error, onRetry = model::load,
  ) { settled ->
    VodDanmakuLayer(controller, danmaku, settled)
    SubtitleLayer(controller, settled)
  }
}

/** 进度条下面那排：选集、画质、字幕、弹幕，没有的不列。 */
private fun vodButtons(deck: PadDeck, controller: PlayerController, now: () -> PlaybackSnapshot?, settings: () -> AppSettings, store: SettingsStore, episodes: ((PadDeck) -> PadBoard)?): List<PadItem> = buildList {
  val data = now()?.playData
  episodes?.let { add(PadItem("episodes", "选集", icon = Icons.AutoMirrored.Rounded.FormatListBulleted) { deck.open(it(deck)) }) }
  val streams = data?.streams.orEmpty()
  if (streams.isNotEmpty()) add(PadItem("quality", "画质", streams.getOrNull(data?.currentStreamIndex ?: 0)?.quality.orEmpty().substringBefore(' '), icon = Icons.Rounded.HighQuality) {
    deck.open(PadBoard("quality", "画质") {
      val playing = now()?.playData
      playing?.streams.orEmpty().mapIndexed { index, stream -> PadItem("q$index", stream.quality, chosen = index == playing?.currentStreamIndex) { controller.engine.selectQuality(controller.key, index) } }
    })
  })
  val tracks = now()?.subtitles?.tracks.orEmpty()
  if (tracks.isNotEmpty()) add(PadItem("subtitles", "字幕", if (now()?.subtitles?.selectedId != null) "开" else "关", icon = Icons.Rounded.Subtitles) {
    deck.open(PadBoard("subtitles", "字幕") {
      val chosen = now()?.subtitles?.selectedId
      listOf(PadItem("off", "关闭", chosen = chosen == null) { controller.engine.selectSubtitle(controller.key, null) }) +
        tracks.map { PadItem("s${it.id}", it.displayLabel, chosen = it.id == chosen) { controller.engine.selectSubtitle(controller.key, it.id) } }
    })
  })
  add(PadItem("danmaku", "弹幕", if (controller.danmakuOn) "开" else "关", icon = Icons.AutoMirrored.Rounded.Subject) { deck.open(danmakuBoard(controller, settings, store, false)) })
}

/** 弹幕的几项各占一格，按一下换到下一档。 */
private fun danmakuBoard(controller: PlayerController, settings: () -> AppSettings, store: SettingsStore, live: Boolean) = PadBoard("danmaku", "弹幕") {
  val now = settings()
  fun step(id: String, label: String, value: Float, steps: List<Float>, show: (Float) -> String, set: AppSettings.(Float) -> AppSettings) =
    PadItem(id, label, show(value)) { store.update { it.set(nextStep(value, steps)) } }
  val percent = { value: Float -> "${(value * 100).roundToInt()}%" }
  listOf(PadItem("on", if (controller.danmakuOn) "关掉弹幕" else "打开弹幕") { controller.danmakuOn = !controller.danmakuOn }) + if (live) listOf(
    step("area", "显示区域", now.liveDanmakuDisplayArea, Quarters, percent) { copy(liveDanmakuDisplayArea = it) },
    step("alpha", "不透明度", now.liveDanmakuOpacity, Opacities, percent) { copy(liveDanmakuOpacity = it) },
    step("size", "字号", now.liveDanmakuFontScale, Scales, percent) { copy(liveDanmakuFontScale = it) },
    step("speed", "速度", now.liveDanmakuSpeed, Scales, { "%.2g 倍".format(it) }) { copy(liveDanmakuSpeed = it) },
  ) else listOf(
    step("area", "显示区域", now.danmakuDisplayArea, Quarters, percent) { copy(danmakuDisplayArea = it) },
    step("alpha", "不透明度", now.danmakuOpacity, Opacities, percent) { copy(danmakuOpacity = it) },
    step("size", "字号", now.danmakuFontScale, Scales, percent) { copy(danmakuFontScale = it) },
    step("speed", "速度", now.danmakuSpeed, Scales, { "%.2g 倍".format(it) }) { copy(danmakuSpeed = it) },
    step("density", "密度", now.danmakuDensity.toFloat(), listOf(1f, 2f, 3f, 4f, 5f), { "${it.roundToInt()} 级" }) { copy(danmakuDensity = it.roundToInt()) },
  )
}

private val Quarters = listOf(.25f, .5f, .75f, 1f)
private val Opacities = listOf(.4f, .6f, .8f, 1f)
private val Scales = listOf(.75f, 1f, 1.25f, 1.5f)

/** 比现在大的第一档；到顶了从头来。 */
internal fun nextStep(value: Float, steps: List<Float>): Float = steps.firstOrNull { it > value + .01f } ?: steps.first()

private fun signed(overlay: OverlayState, action: () -> Unit) = if (AccountCenter.signedIn) action() else overlay.toast("先到“我的”里登录")

@Composable
private fun PadLive(route: Route.Live, play: PadPlay, host: PadStageHost) {
  val app = LocalContext.current.applicationContext as Application
  val model = viewModel { LiveRoomViewModel(app, route) }
  val state by model.state.collectAsStateWithLifecycle()
  val controller = rememberPlayerController(play.key)
  val settings = LocalAppSettings.current
  val latest = rememberUpdatedState(settings)
  val store = SettingsStore.get(app)
  val danmaku = rememberDanmakuState()
  remember(controller) {
    controller.seekable = false
    controller.danmakuOn = settings.liveShowDanmaku
  }
  val room = state.room
  val title = room?.title ?: route.title
  val anchor = state.anchor?.name ?: route.anchor
  val stream = state.play?.sources?.getOrNull(state.source)
  val owned = controller.ownedSnapshot()
  LifecycleStartEffect(Unit) {
    model.setForeground(true)
    controller.engine.seekToLiveEdge(controller.key)
    onStopOrDispose { model.setForeground(false) }
  }
  LaunchedEffect(settings) { danmaku.updateStyle(settings.liveDanmakuStyle()) }
  LaunchedEffect(model, danmaku) { model.incoming.collect { if (controller.danmakuOn) danmaku.append(listOf(it.toDanmaku())) } }
  LaunchedEffect(owned?.status) { if (owned?.status is PlaybackStatus.Failed) model.onTrouble() }
  LaunchedEffect(owned?.firstFrameRendered) { if (owned?.firstFrameRendered == true) model.onReady() }
  LaunchedEffect(controller.clock.buffering, owned != null) {
    if (owned != null && controller.clock.buffering) {
      delay(8_000)
      model.onTrouble()
    }
  }
  val trouble = state.error ?: state.playError ?: if (room != null && !state.living) (if (room.liveStatus == 2) "主播不在，正在轮播" else "主播还没开播") else null
  PadStage(play, controller, host, title, anchor,
    mediaKey = stream?.let { state.token },
    onLoad = { ready ->
      if (stream != null && room != null) {
        controller.engine.playLive(play.key, room.roomId, stream, title, anchor)
        if (!ready) controller.engine.pause(play.key)
      }
    },
    recent = { PadRecent(recentId(route), title, anchor, play.cover, route.copy(title = title, anchor = anchor, coverUrl = play.cover)) },
    buttons = { deck ->
      buildList {
        state.play?.let { now ->
          add(PadItem("quality", "画质", now.qualities.firstOrNull { it.qn == now.currentQn }?.description.orEmpty(), icon = Icons.Rounded.HighQuality) {
            deck.open(PadBoard("quality", "画质") { state.play?.let { live -> live.qualities.map { PadItem("q${it.qn}", it.description, chosen = it.qn == live.currentQn) { model.loadPlay(it.qn) } } }.orEmpty() })
          })
        }
        add(PadItem("danmaku", "弹幕", if (controller.danmakuOn) "开" else "关", icon = Icons.AutoMirrored.Rounded.Subject) { deck.open(danmakuBoard(controller, latest::value, store, true)) })
      }
    },
    trouble = trouble, onRetry = if (state.error != null) model::load else ({ model.loadPlay(10_000) }).takeIf { state.living },
  ) { settled ->
    if (settled && controller.danmakuOn) DanmakuLayer(danmaku, true, { SystemClock.elapsedRealtime() }, { 1f }, Modifier.matchParentSize())
  }
}
