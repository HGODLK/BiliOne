package com.biliss.feature.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliFavoriteApi
import com.biliss.core.bili.FavoriteFolder
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 老版 VideoScreenWidgets.kt 1216–1223、1345–1353 行。只补默认夹，不移除用户已经选中的其他夹。
internal fun List<FavoriteFolder>.defaultFirst(): List<FavoriteFolder> =
  sortedByDescending { it.title.trim() == "默认收藏夹" }

internal fun List<FavoriteFolder>.withSelection(id: Long, selected: Boolean) = map {
  if (it.id != id || it.favorited == selected) it else it.copy(favorited = selected,
    mediaCount = (it.mediaCount + if (selected) 1 else -1).coerceAtLeast(0))
}

/** 预读只查列表。点击后才写，连续勾选按顺序提交，失败回到最后一次确认的状态。 */
class VideoFavorites internal constructor(
  private val scope: CoroutineScope,
  private val currentAid: () -> Long?,
  private val changed: (Boolean, Boolean) -> Unit,
) {
  var folders by mutableStateOf<List<FavoriteFolder>>(emptyList())
    private set
  private var account = 0L
  private var aid = 0L
  private var loading: Job? = null
  private var pending: (() -> Unit)? = null
  private var confirmed = emptyList<FavoriteFolder>()
  private var writing = false
  private var failure = ""
  private var revisions = emptyMap<Pair<Long, Long>, Long>()

  internal fun prepare(id: Long) {
    val mid = AccountCenter.mid
    if (mid <= 0L || id <= 0L) return
    if (id == aid && mid == account && (loading?.isActive == true || writing ||
        folders.isNotEmpty() && revisions == BiliFavoriteApi.folderChanges.value)) return
    loading?.cancel()
    pending = null
    aid = id
    account = mid
    folders = emptyList()
    confirmed = emptyList()
    writing = false
    failure = ""
    loading = scope.launch {
      try {
        revisions = BiliFavoriteApi.folderChanges.value
        val list = withContext(Dispatchers.IO) { BiliFavoriteApi.getFavoriteFolders(mid, id).defaultFirst() }
        if (mid != AccountCenter.mid || id != currentAid()) return@launch
        confirmed = list
        folders = list
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        failure = e.userMessage("收藏夹加载失败")
      }
      pending?.also { pending = null }?.invoke()
    }
  }

  fun open(onError: (String) -> Unit, show: () -> Unit) {
    val id = currentAid() ?: return
    if (AccountCenter.mid <= 0L) return
    prepare(id)
    val ready: () -> Unit = {
      val first = folders.firstOrNull()
      if (first == null) onError(failure.ifBlank { "没有可用的收藏夹" })
      else {
        if (first.title.trim() == "默认收藏夹" && !first.favorited) toggle(first.id, onError)
        show()
      }
    }
    if (loading?.isActive == true) pending = ready else ready()
  }

  fun toggle(id: Long, onError: (String) -> Unit) {
    val folder = folders.firstOrNull { it.id == id } ?: return
    val video = aid
    val mid = account
    fun current() = mid == account && video == aid && mid == AccountCenter.mid && video == currentAid()
    if (!current()) return
    folders = folders.withSelection(id, !folder.favorited)
    if (writing) return
    writing = true
    scope.launch {
      try {
        while (current()) {
          val target = folders
          val before = confirmed.filter { it.favorited }.map { it.id }.toSet()
          val after = target.filter { it.favorited }.map { it.id }.toSet()
          if (before == after) break
          withContext(Dispatchers.IO) {
            if (AccountCenter.mid == mid) BiliFavoriteApi.setFavoriteFolders(video, (after - before).toList(), (before - after).toList())
          }
          if (!current()) return@launch
          confirmed = target
          revisions = BiliFavoriteApi.folderChanges.value
          changed(before.isNotEmpty(), after.isNotEmpty())
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (current()) {
          folders = confirmed
          onError(e.userMessage("收藏操作失败"))
        }
      } finally {
        if (mid == account && video == aid) writing = false
      }
    }
  }
}
