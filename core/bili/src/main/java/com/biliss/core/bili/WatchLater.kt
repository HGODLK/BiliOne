package com.biliss.core.bili

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 按账号和 aid 共享已核实的状态。并发点击只能提交菜单显示的动作，不能把第二次点击解释为反向操作。 */
class WatchLaterStore(
  private val account: () -> Long,
  private val load: () -> List<FeedCard>,
  private val write: (Long, Boolean) -> Unit,
) {
  data class Snapshot(val mid: Long, val ids: Set<Long>, val revision: Long)
  private val lock = Mutex()
  private val current = MutableStateFlow<Snapshot?>(null)
  val state = current.asStateFlow()

  private fun verify(mid: Long) {
    check(mid > 0 && mid == account()) { "登录状态已变化，请重新打开菜单" }
  }

  suspend fun list(mid: Long): List<FeedCard> = lock.withLock {
    verify(mid)
    val cards = load()
    verify(mid)
    current.value = Snapshot(mid, cards.mapTo(hashSetOf(), FeedCard::aid), current.value?.revision ?: 0)
    cards
  }

  suspend fun set(mid: Long, aid: Long, add: Boolean) = lock.withLock {
    verify(mid)
    require(aid > 0) { "视频编号无效" }
    val before = checkNotNull(current.value?.takeIf { it.mid == mid }) { "请重新打开菜单" }
    if (before.ids.contains(aid) == add) return@withLock
    write(aid, add)
    verify(mid)
    current.value = Snapshot(mid, if (add) before.ids + aid else before.ids - aid, before.revision + 1)
  }
}

val WatchLater = WatchLaterStore({ AccountCenter.mid }, BiliHistoryApi::getWatchLater) { aid, add ->
  if (add) BiliHistoryApi.addToWatchLater(aid) else BiliHistoryApi.removeFromWatchLater(aid)
}
