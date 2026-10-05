package dev.openbili.webdemo.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.openbili.webdemo.api.BangumiRecommendation
import dev.openbili.webdemo.api.BangumiSeason
import dev.openbili.webdemo.feed.CoverImage

/** 无限轮播只预载当前项及左右邻项，首尾也保持相同的三项预算。 */
internal fun bangumiImagePreloadItems(
  items: List<BangumiRecommendation>,
  selectedIndex: Int,
): List<BangumiRecommendation> {
  if (items.isEmpty()) return emptyList()
  val current = Math.floorMod(selectedIndex, items.size)
  return listOf(0, 1, -1)
    .map { items[Math.floorMod(current + it, items.size)] }
    .distinctBy(BangumiRecommendation::stableId)
}

/** 隐藏预载图仍持有解码结果，因此只挂载当前轮播邻域。 */
@Composable
internal fun BangumiImagePreload(
  items: List<BangumiRecommendation>,
  seasons: Map<String, BangumiSeason>,
  onPreviewCoverLoaded: (String) -> Unit,
  onBackgroundLoaded: (String) -> Unit,
  onPosterLoaded: (String) -> Unit,
) {
  items.forEach { item ->
    val season = seasons[item.stableId]
    val visualCovers =
      listOf(
          "preview" to recommendationPlaybackCover(item, season),
          "card" to recommendationMainEpisodeCover(item, season),
        )
        .filter { (_, url) -> url.isNotBlank() }
        .distinctBy { (_, url) -> url }
    visualCovers.forEach { (role, coverUrl) ->
      CoverImage(
        coverUrl = coverUrl,
        contentDescription = null,
        modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f },
        shape = RectangleShape,
        enforceAspectRatio = false,
        requestWidth = 1600,
        requestHeight = 900,
        loadKey = "bangumi-$role-preload-${item.stableId}",
        bitmapCacheKey = bangumiPreviewCoverCacheKey(coverUrl),
        alwaysLoad = true,
        loadingEnabled = true,
        retainBitmap = true,
        onBitmapLoaded = {
          onPreviewCoverLoaded(bangumiPreviewCoverCacheKey(coverUrl))
        },
        fadeIn = false,
      )
    }
    CoverImage(
      coverUrl = item.bannerUrl,
      contentDescription = null,
      modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f },
      shape = RectangleShape,
      enforceAspectRatio = false,
      requestWidth = 1920,
      requestHeight = 720,
      loadKey = "bangumi-background-preload-${item.stableId}",
      bitmapCacheKey = "bangumi-background-bitmap-${item.stableId}",
      useOriginalSource = true,
      alwaysLoad = true,
      loadingEnabled = true,
      retainBitmap = true,
      onBitmapLoaded = {
        onBackgroundLoaded("bangumi-background-bitmap-${item.stableId}")
      },
      fadeIn = false,
      contentScale = ContentScale.Crop,
    )
    season?.coverUrl?.takeIf(String::isNotBlank)?.let { posterUrl ->
      CoverImage(
        coverUrl = posterUrl,
        contentDescription = null,
        modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f },
        shape = RectangleShape,
        enforceAspectRatio = false,
        requestWidth = 360,
        requestHeight = 480,
        loadKey = "bangumi-poster-preload-${item.stableId}",
        bitmapCacheKey = posterUrl,
        alwaysLoad = true,
        loadingEnabled = true,
        onBitmapLoaded = { onPosterLoaded(posterUrl) },
        fadeIn = false,
        contentScale = ContentScale.Fit,
      )
    }
  }
}
