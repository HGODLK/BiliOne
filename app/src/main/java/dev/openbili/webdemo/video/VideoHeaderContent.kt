package dev.openbili.webdemo.video

/**
 * 视频页头部内容：标题/UP 主/简介、选集瓦片与信息瓦片尺寸适配。
 */

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.openbili.webdemo.api.ArticleItem
import dev.openbili.webdemo.api.BiliEmote
import dev.openbili.webdemo.api.CommentImage
import dev.openbili.webdemo.api.CommentItem
import dev.openbili.webdemo.api.FollowingGroup
import dev.openbili.webdemo.api.VideoInfo
import dev.openbili.webdemo.feed.FeedItem
import dev.openbili.webdemo.ui.PullRefreshContainer
import dev.openbili.webdemo.ui.VideoPageSurfaceTokens
import dev.openbili.webdemo.ui.controlFocusOutline
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged

/** 视频页头部组合体。 */
@Composable
internal fun VideoHeader(
  item: FeedItem,
  info: VideoInfo?,
  onlineViewerText: String?,
  description: String,
  currentCid: Long,
  onOpenSelection: () -> Unit,
  selectionExpanded: Boolean = false,
  onSelectionBoundsChanged: (Rect) -> Unit = {},
  onBack: () -> Unit,
  onHome: () -> Unit,
  onProfileClick: (Long, String?, String?, Rect) -> Unit,
  onUploaderProfileClick: (Long, String?, String?, Rect) -> Unit,
  showFollowButton: Boolean,
  followed: Boolean,
  followBusy: Boolean,
  followingGroups: List<FollowingGroup>,
  followingGroupsLoading: Boolean,
  loggedIn: Boolean,
  onLoadFollowingGroups: () -> Unit,
  onSelectFollowingGroup: (Long) -> Unit,
  onUnfollow: () -> Unit,
  onLogin: () -> Unit,
  onShowInfo: () -> Unit,
  panelSlideProgress: () -> Float,
  showDeviceStatus: Boolean,
  foregroundColor: Color? = null,
  glassBackdrop: PlaybackPageGlassBackdrop = PlaybackPageGlassBackdrop(),
  controlFocus: PlaybackHeaderControlFocus? = null,
) {
  val collection = info?.collection
  val collectionIndex =
    collection?.let { collectionSelectedIndex(it.episodes, info.bvid, currentCid) } ?: -1
  val pageIndex = info?.pages?.indexOfFirst { it.cid == currentCid } ?: -1
  val selectionTitle =
    when {
      collection != null -> "合集 ${collection.title}"
      (info?.pages?.size ?: 0) > 1 -> "视频选集"
      else -> null
    }
  val selectionProgress =
    when {
      collection != null -> selectionProgressText(collectionIndex, collection.episodes.size)
      (info?.pages?.size ?: 0) > 1 ->
        selectionProgressText(pageIndex, info?.pages?.size ?: 0)
      else -> ""
    }
  val face = info?.uploaderFace?.takeIf(String::isNotBlank) ?: item.uploaderFace
  val ownerName = info?.uploaderName ?: item.uploader.orEmpty()
  val ownerMid = info?.uploaderMid ?: item.uploaderMid
  val metadata =
    buildList {
        add("${formatCompactCount(info?.playCount ?: 0)} 播放")
        add("${formatCompactCount(info?.danmakuCount ?: item.danmakuCount)} 弹幕")
        onlineViewerText?.takeIf(String::isNotBlank)?.let { add("$it 人在看") }
        formatPublishDate(info?.publishedAt ?: 0)?.let(::add)
        (info?.bvid ?: item.id).takeIf { it.startsWith("BV") }?.let(::add)
      }
      .joinToString("  ·  ")
  PlaybackHeader(
    model =
      PlaybackHeaderUiModel(
        stableId = item.id,
        title = info?.title ?: item.title,
        ownerMid = ownerMid,
        ownerName = ownerName,
        ownerFace = face,
        description = description,
        metadata = metadata,
        selectionTitle = selectionTitle,
        selectionProgress = selectionProgress,
      ),
    onBack = onBack,
    onHome = onHome,
    onOwnerProfileClick = onUploaderProfileClick,
    showFollowButton = showFollowButton,
    followed = followed,
    followBusy = followBusy,
    followingGroups = followingGroups,
    followingGroupsLoading = followingGroupsLoading,
    loggedIn = loggedIn,
    onLoadFollowingGroups = onLoadFollowingGroups,
    onSelectFollowingGroup = onSelectFollowingGroup,
    onUnfollow = onUnfollow,
    onLogin = onLogin,
    onShowInfo = onShowInfo,
    onOpenSelection = onOpenSelection.takeIf { selectionTitle != null },
    selectionExpanded = selectionExpanded,
    onSelectionBoundsChanged = onSelectionBoundsChanged,
    panelSlideProgress = panelSlideProgress,
    showDeviceStatus = showDeviceStatus,
    foregroundColor = foregroundColor,
    glassBackdrop = glassBackdrop,
    controlFocus = controlFocus,
  )
}

internal data class VideoInfoTileSize(val width: Dp, val height: Dp)

internal fun videoInfoTileSizeForWindow(maxWidth: Dp, maxHeight: Dp): VideoInfoTileSize {
  val horizontalMargin = if (maxWidth < 420.dp) 12.dp else 24.dp
  val verticalMargin = if (maxHeight < 560.dp) 12.dp else 32.dp
  return VideoInfoTileSize(
    width =
      (maxWidth - horizontalMargin - horizontalMargin).coerceAtLeast(1.dp).coerceAtMost(760.dp),
    height = (maxHeight - verticalMargin - verticalMargin).coerceAtLeast(1.dp).coerceAtMost(620.dp),
  )
}

@Composable
fun VideoInfoTile(
  item: FeedItem,
  info: VideoInfo?,
  onlineViewerText: String?,
  description: String,
  onDismiss: () -> Unit,
  onWatchLaterClick: (() -> Unit)? = null,
  watchLaterAdded: Boolean = false,
  watchLaterBusy: Boolean = false,
  onCacheClick: (() -> Unit)? = null,
  onNotInterested: (() -> Unit)? = null,
  onNotInterestedUploader: (() -> Unit)? = null,
  controlEnabled: Boolean = false,
) {
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val displayedInfo = remember { info }
  val displayedOnlineViewerText = remember { onlineViewerText }
  val displayedDescription = remember { description }
  val videoLink = remember(displayedInfo?.bvid, item.id, item.videoUrl) {
    buildVideoShareUrl(displayedInfo, item)
  }
  val revealProgress = remember { Animatable(0f) }
  var dismissing by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val controlCopyFocusRequester = remember { FocusRequester() }
  val controlCacheFocusRequester = remember { FocusRequester() }
  val controlCloseFocusRequester = remember { FocusRequester() }
  fun dismissThen(action: () -> Unit) {
    if (dismissing) return
    dismissing = true
    scope.launch {
      revealProgress.animateTo(
        0f,
        tween(durationMillis = 140, easing = FastOutSlowInEasing),
      )
      action()
    }
  }
  LaunchedEffect(Unit) {
    withFrameNanos {}
    revealProgress.animateTo(
      1f,
      tween(durationMillis = 260, easing = FastOutSlowInEasing),
    )
  }
  LaunchedEffect(controlEnabled, onCacheClick != null, videoLink) {
    if (controlEnabled) {
      withFrameNanos {}
      withFrameNanos {}
      runCatching {
        when {
          onCacheClick != null -> controlCacheFocusRequester.requestFocus()
          videoLink.isNotBlank() -> controlCopyFocusRequester.requestFocus()
          else -> controlCloseFocusRequester.requestFocus()
        }
      }
    }
  }
  Dialog(
    onDismissRequest = { dismissThen(onDismiss) },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      val tileSize = videoInfoTileSizeForWindow(maxWidth, maxHeight)
      val darkPage = MaterialTheme.colorScheme.background.luminance() < .5f
      Box(
        modifier =
          Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { dismissThen(onDismiss) })
          }
      )
      Surface(
        modifier =
          Modifier.width(tileSize.width).height(tileSize.height).graphicsLayer {
            val progress = revealProgress.value.coerceIn(0f, 1f)
            alpha = progress
            val scale = .92f + .08f * progress
            scaleX = scale
            scaleY = scale
          }
            // 卡片自身占据点击命中区域，避免外部点击层把卡内留白误判为关闭。
            .pointerInput(Unit) { detectTapGestures(onTap = {}) },
        shape = RoundedCornerShape(28.dp),
        color =
          MaterialTheme.colorScheme.surface.copy(
            alpha =
              if (darkPage) VideoPageSurfaceTokens.DarkDialogAlpha
              else VideoPageSurfaceTokens.LightDialogAlpha
          ),
        tonalElevation = 4.dp,
        shadowElevation = 0.dp,
      ) {
        Column(
          modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text(
            text = displayedInfo?.title ?: item.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
          )
          val uploaderFace =
            displayedInfo?.uploaderFace?.takeIf(String::isNotBlank) ?: item.uploaderFace
          val uploaderName = displayedInfo?.uploaderName ?: item.uploader.orEmpty()
          Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!uploaderFace.isNullOrBlank()) {
              AsyncImage(
                model = uploaderFace,
                contentDescription = uploaderName,
                modifier = Modifier.size(40.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
              )
              Spacer(Modifier.width(10.dp))
            }
            Text(
              text = uploaderName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          val bvid = (displayedInfo?.bvid ?: item.id).takeIf { it.startsWith("BV") }
          val publishDate = formatPublishDate(displayedInfo?.publishedAt ?: 0)
          Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
              buildList {
                  add("${formatCompactCount(displayedInfo?.playCount ?: 0)} 播放")
                  add("${formatCompactCount(displayedInfo?.danmakuCount ?: item.danmakuCount)} 弹幕")
                  add("${formatCompactCount(displayedInfo?.replyCount ?: 0)} 评论")
                  displayedOnlineViewerText?.takeIf(String::isNotBlank)?.let {
                    add("$it 人在看")
                  }
                }
                .joinToString("  ·  "),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (publishDate != null || bvid != null) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (publishDate != null) {
                  Text(
                    text = publishDate,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
                if (publishDate != null && bvid != null) {
                  Text(
                    text = "·",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (bvid != null) {
                  Text(
                    text = bvid,
                    modifier =
                      Modifier.pointerInput(bvid) {
                        detectTapGestures(
                          onLongPress = {
                            clipboard.setText(AnnotatedString(bvid))
                            Toast.makeText(context, "已复制 BV 号", Toast.LENGTH_SHORT).show()
                          }
                        )
                      },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
              }
            }
          }
          LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(vertical = 4.dp),
          ) {
            item {
              BiliRichText(
                text = displayedDescription.ifBlank { "这个视频暂时没有填写简介。" },
                emotes = emptyMap(),
                onTextLongClick = {
                  val copyText = displayedDescription.ifBlank { "这个视频暂时没有填写简介。" }
                  clipboard.setText(AnnotatedString(copyText))
                  Toast.makeText(context, "已复制简介", Toast.LENGTH_SHORT).show()
                },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = Int.MAX_VALUE,
              )
            }
          }
          if (
            onWatchLaterClick != null || onNotInterested != null || onNotInterestedUploader != null
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
              if (onWatchLaterClick != null) {
                OutlinedButton(
                  enabled = !watchLaterBusy,
                  onClick = { dismissThen(onWatchLaterClick) },
                ) {
                  Text(if (watchLaterAdded) "移出稍后再看" else "添加到稍后再看")
                }
              }
              if (onNotInterested != null) {
                OutlinedButton(onClick = { dismissThen(onNotInterested) }) {
                  Text("内容不感兴趣")
                }
              }
              if (onNotInterestedUploader != null) {
                OutlinedButton(onClick = { dismissThen(onNotInterestedUploader) }) {
                  Text("不想看此 UP 主")
                }
              }
            }
          }
          Row(
            modifier = Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (videoLink.isNotBlank()) {
              TextButton(
                onClick = {
                  clipboard.setText(AnnotatedString(videoLink))
                  Toast.makeText(context, "已复制视频链接", Toast.LENGTH_SHORT).show()
                },
                modifier =
                  Modifier.then(
                    if (controlEnabled) {
                      Modifier.focusRequester(controlCopyFocusRequester)
                        .focusProperties {
                          left = FocusRequester.Cancel
                          right =
                            if (onCacheClick != null) controlCacheFocusRequester
                            else controlCloseFocusRequester
                        }
                        .controlFocusOutline(
                          RoundedCornerShape(14.dp),
                          MaterialTheme.colorScheme.primary,
                          enabled = true,
                        )
                    } else Modifier
                  ),
              ) {
                Text("复制视频链接")
              }
            }
            if (onCacheClick != null) {
              TextButton(
                onClick = { dismissThen(onCacheClick) },
                modifier =
                  Modifier.then(
                    if (controlEnabled) {
                      Modifier.focusRequester(controlCacheFocusRequester)
                        .focusProperties {
                          left =
                            if (videoLink.isNotBlank()) controlCopyFocusRequester
                            else FocusRequester.Cancel
                          right = controlCloseFocusRequester
                        }
                        .controlFocusOutline(
                          RoundedCornerShape(14.dp),
                          MaterialTheme.colorScheme.primary,
                          enabled = true,
                        )
                    } else Modifier
                  ),
              ) {
                Text("缓存视频")
              }
            }
            TextButton(
              onClick = { dismissThen(onDismiss) },
              modifier =
                Modifier.then(
                  if (controlEnabled) {
                    Modifier.focusRequester(controlCloseFocusRequester)
                      .focusProperties {
                        left =
                          when {
                            onCacheClick != null -> controlCacheFocusRequester
                            videoLink.isNotBlank() -> controlCopyFocusRequester
                            else -> FocusRequester.Cancel
                          }
                        right = FocusRequester.Cancel
                      }
                      .controlFocusOutline(
                        RoundedCornerShape(14.dp),
                        MaterialTheme.colorScheme.primary,
                        enabled = true,
                      )
                  } else Modifier
                ),
            ) {
              Text("关闭")
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun ReplyThreadPanel(
  root: CommentItem,
  replies: List<CommentItem>,
  hasMore: Boolean,
  loading: Boolean,
  showEmotes: Boolean = true,
  emoteCatalog: Map<String, BiliEmote> = emptyMap(),
  showLocation: Boolean,
  onLike: (CommentItem) -> Unit,
  uploaderMid: Long,
  onProfileClick: (Long, CommentItem, CommentProfileAnchor) -> Unit,
  onImagePreview: (List<CommentImage>, Int, Rect) -> Unit,
  onReply: (CommentItem, CommentItem) -> Unit,
  onLoadMore: () -> Unit,
  navigationTargetRpid: Long? = null,
  navigationRequestId: Long? = null,
  onNavigationTargetReached: () -> Unit = {},
  onRefresh: () -> Unit,
  onDismiss: () -> Unit,
  bottomClearancePx: Float,
  hiddenCommentAvatarRpid: Long? = null,
  hiddenLinkedVideoCoverItemId: String? = null,
  onLinkedVideoClick: (FeedItem, Rect) -> Unit = { _, _ -> },
  onLinkedVideoBoundsChanged: (FeedItem, Rect) -> Unit = { _, _ -> },
  onLinkedVideoLongClick: (FeedItem) -> Unit = {},
  onTimestampClick: (Long, Int) -> Unit = { _, _ -> },
  hiddenLinkedArticleItemId: String? = null,
  onLinkedArticleClick: (ArticleItem, Rect) -> Unit = { _, _ -> },
  onLinkedArticleBoundsChanged: (ArticleItem, Rect) -> Unit = { _, _ -> },
  deletionSelectedRpid: Long? = null,
  canDeleteComment: (CommentItem) -> Boolean = { false },
  onDeleteRequest: (CommentItem, Rect) -> Unit = { _, _ -> },
  onDeleteConfirm: (CommentItem) -> Unit = {},
  onDeleteCancel: () -> Unit = {},
  onDeletionBoundsChanged: (Rect) -> Unit = {},
  pinActionAvailable: Boolean = false,
  pinActionLabel: (CommentItem) -> String = { "置顶" },
  onPinRequest: (CommentItem) -> Unit = {},
  largeCommentText: Boolean = false,
  backHandlingEnabled: Boolean = true,
  controlEnabled: Boolean = false,
  controlInitialFocusRequester: FocusRequester? = null,
  initialFirstVisibleItemIndex: Int = 0,
  initialFirstVisibleItemScrollOffset: Int = 0,
  onScrollPositionChanged: (Int, Int) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  val controlBackFocusRequester = remember { FocusRequester() }
  var replyViewportHeightPx by remember(root.rpid) { mutableStateOf(0f) }
  val replyListState =
    remember(root.rpid) {
      LazyListState(
        firstVisibleItemIndex = initialFirstVisibleItemIndex.coerceAtLeast(0),
        firstVisibleItemScrollOffset = initialFirstVisibleItemScrollOffset.coerceAtLeast(0),
      )
    }
  var reachedNavigationRequestId by remember(root.rpid) { mutableStateOf<Long?>(null) }
  LaunchedEffect(root.rpid, replyListState) {
    snapshotFlow {
        replyListState.firstVisibleItemIndex to replyListState.firstVisibleItemScrollOffset
      }
      .distinctUntilChanged()
      .collect { (index, offset) -> onScrollPositionChanged(index, offset) }
  }
  LaunchedEffect(navigationRequestId, navigationTargetRpid, replies, hasMore, loading) {
    val targetRpid = navigationTargetRpid ?: return@LaunchedEffect
    val requestId = navigationRequestId ?: return@LaunchedEffect
    if (reachedNavigationRequestId == requestId) return@LaunchedEffect
    val targetIndex =
      if (targetRpid == root.rpid) 1
      else replies.indexOfFirst { it.rpid == targetRpid }.takeIf { it >= 0 }?.plus(3)
    if (targetIndex != null) {
      replyListState.animateScrollToItem(targetIndex)
      reachedNavigationRequestId = requestId
      onNavigationTargetReached()
    } else if (hasMore && !loading) {
      onLoadMore()
    } else if (!hasMore && !loading) {
      reachedNavigationRequestId = requestId
      onNavigationTargetReached()
    }
  }
  val replyBottomPadding =
    with(LocalDensity.current) {
      maxOf(104.dp.toPx(), bottomClearancePx + 16.dp.toPx()).toDp()
    }
  BackHandler(
    enabled = backHandlingEnabled && deletionSelectedRpid == null,
    onBack = onDismiss,
  )
  Box(modifier.clip(RoundedCornerShape(24.dp))) {
    Surface(
      modifier = Modifier.fillMaxSize(),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      border =
        androidx.compose.foundation.BorderStroke(
          .75.dp,
          MaterialTheme.colorScheme.outlineVariant.copy(alpha = .72f),
        ),
    ) {
      Column(Modifier.fillMaxSize()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .42f))
              .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onDismiss,
            modifier =
              Modifier.then(
                if (controlEnabled) {
                  Modifier.focusRequester(controlBackFocusRequester)
                    .controlFocusOutline(
                      CircleShape,
                      MaterialTheme.colorScheme.primary,
                      width = 3.dp,
                      enabled = true,
                    )
                } else Modifier
              ),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "关闭回复")
          }
          Text(
            "${root.replyCount} 条回复",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            "楼中楼",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        PullRefreshContainer(
          refreshing = loading,
          onRefresh = onRefresh,
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
          LazyColumn(
            state = replyListState,
            modifier =
              Modifier.fillMaxSize().onGloballyPositioned {
                replyViewportHeightPx = it.size.height.toFloat()
              },
            contentPadding =
              PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = replyBottomPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            item(key = "root_label") {
              Text(
                "原评论",
                modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            item(key = "root") {
              CommentRow(
                root,
                showEmotes,
                emoteCatalog,
                showLocation,
                onLike,
                uploaderMid,
                onProfileClick,
                onImagePreview,
                { _, _ -> },
                { onReply(root, root) },
                bottomClearancePx = bottomClearancePx,
                viewportHeightPx = replyViewportHeightPx,
                flat = true,
                avatarVisible = hiddenCommentAvatarRpid != root.rpid,
                hiddenLinkedVideoCoverItemId = hiddenLinkedVideoCoverItemId,
                onLinkedVideoClick = onLinkedVideoClick,
                onLinkedVideoBoundsChanged = onLinkedVideoBoundsChanged,
                onLinkedVideoLongClick = onLinkedVideoLongClick,
                onTimestampClick = onTimestampClick,
                hiddenLinkedArticleItemId = hiddenLinkedArticleItemId,
                onLinkedArticleClick = onLinkedArticleClick,
                onLinkedArticleBoundsChanged = onLinkedArticleBoundsChanged,
                deletionSelected = deletionSelectedRpid == root.rpid,
                onDeleteRequest =
                  { bounds: Rect -> onDeleteRequest(root, bounds) }.takeIf {
                    canDeleteComment(root)
                  },
                onDeleteConfirm = { onDeleteConfirm(root) },
                onDeleteCancel = onDeleteCancel,
                onDeletionBoundsChanged = onDeletionBoundsChanged,
                pinActionAvailable = pinActionAvailable,
                pinActionLabel = pinActionLabel(root),
                onPinRequest = { onPinRequest(root) },
                largeText = largeCommentText,
                controlEnabled = controlEnabled,
                controlFocusRequester = controlInitialFocusRequester,
                controlUpFocusRequester = controlBackFocusRequester,
                controlAtListEnd = replies.isEmpty() && !hasMore,
              )
            }
            if (replies.isNotEmpty()) {
              item(key = "reply_label") {
                Text(
                  "全部回复",
                  modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            itemsIndexed(
              items = replies,
              key = { _, reply -> "reply_${reply.rpid}" },
              contentType = { _, _ -> "reply" },
            ) { index, reply ->
              CommentRow(
                reply,
                showEmotes,
                emoteCatalog,
                showLocation,
                onLike,
                uploaderMid,
                onProfileClick,
                onImagePreview,
                { _, _ -> },
                { onReply(root, reply) },
                bottomClearancePx = bottomClearancePx,
                viewportHeightPx = replyViewportHeightPx,
                flat = true,
                avatarVisible = hiddenCommentAvatarRpid != reply.rpid,
                hiddenLinkedVideoCoverItemId = hiddenLinkedVideoCoverItemId,
                onLinkedVideoClick = onLinkedVideoClick,
                onLinkedVideoBoundsChanged = onLinkedVideoBoundsChanged,
                onLinkedVideoLongClick = onLinkedVideoLongClick,
                onTimestampClick = onTimestampClick,
                hiddenLinkedArticleItemId = hiddenLinkedArticleItemId,
                onLinkedArticleClick = onLinkedArticleClick,
                onLinkedArticleBoundsChanged = onLinkedArticleBoundsChanged,
                deletionSelected = deletionSelectedRpid == reply.rpid,
                onDeleteRequest =
                  { bounds: Rect -> onDeleteRequest(reply, bounds) }.takeIf {
                    canDeleteComment(reply)
                  },
                onDeleteConfirm = { onDeleteConfirm(reply) },
                onDeleteCancel = onDeleteCancel,
                onDeletionBoundsChanged = onDeletionBoundsChanged,
                largeText = largeCommentText,
                controlEnabled = controlEnabled,
                controlAtListEnd = index == replies.lastIndex && !hasMore,
              )
            }
            if (hasMore || loading) {
              item(key = "more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                  if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                  else
                    TextButton(
                      onClick = onLoadMore,
                      modifier =
                        Modifier.controlFocusOutline(
                          RoundedCornerShape(14.dp),
                          MaterialTheme.colorScheme.primary,
                          width = 3.dp,
                          enabled = controlEnabled,
                        ),
                    ) {
                      Text("加载更多回复")
                    }
                }
              }
            }
          }
        }
      }
    }
    // 让回复瓦片延续穿过其下圆角边：全局输入坞位于该区域之上，因此额外的表面
    // 遮住底下评论列表而不盖住回复内容。
    Surface(
      modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp),
      shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
      color = MaterialTheme.colorScheme.surface.copy(alpha = .72f),
      tonalElevation = 1.dp,
    ) {}
  }
}

internal fun formatCompactCount(value: Long): String =
  when {
    value >= 100_000_000 -> "%.1f亿".format(value / 100_000_000f)
    value >= 10_000 -> "%.1f万".format(value / 10_000f)
    else -> value.toString()
  }

internal fun formatPublishDate(epochSeconds: Long): String? =
  epochSeconds
    .takeIf { it > 0 }
    ?.let {
      DateTimeFormatter.ofPattern("yyyy-MM-dd")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochSecond(it))
    }

@Composable
internal fun FadingVisibility(
  visible: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  AnimatedVisibility(
    visible = visible,
    modifier = modifier,
    enter = fadeIn(tween(140)),
    exit = fadeOut(tween(180)),
  ) {
    content()
  }
}
