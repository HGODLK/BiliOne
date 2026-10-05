package dev.openbili.webdemo.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import dev.openbili.webdemo.api.BiliVideoApi
import dev.openbili.webdemo.api.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** 仅为已组合的合集条目补充分 P 数，复用视频详情缓存并限制请求并发。 */
@Stable
internal class CollectionPageCounts(
  private val fetch: suspend (String) -> Int? = { bvid ->
    withContext(Dispatchers.IO) { BiliVideoApi.getVideoInfo(bvid)?.pages?.size }
  }
) {
  private val counts = mutableStateMapOf<String, Int>()
  private val requests = Semaphore(2)

  operator fun get(bvid: String): Int? = counts[bvid]

  fun update(info: VideoInfo) {
    if (info.pages.isNotEmpty()) counts[info.bvid] = info.pages.size
  }

  suspend fun load(bvid: String) {
    requests.withPermit {
      if (counts.containsKey(bvid)) return
      val count =
        try {
          fetch(bvid)?.coerceAtLeast(0) ?: 0
        } catch (error: CancellationException) {
          throw error
        } catch (_: Exception) {
          0
        }
      // 加载期间当前视频详情可能已提供权威页数。
      if (!counts.containsKey(bvid)) counts[bvid] = count
    }
  }
}

@Composable
internal fun rememberCollectionPageCounts(info: VideoInfo): CollectionPageCounts {
  val counts = remember(info.collection?.id) { CollectionPageCounts().apply { update(info) } }
  SideEffect { counts.update(info) }
  return counts
}
