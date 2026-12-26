package com.biliss.core.offline

/** 按视频而不是按音视频轨控制并发：一个视频两条轨也只占一个名额。 */
internal class OfflineQueue(
  private val limit: Int,
  private val load: () -> List<OfflineEntry>,
  private val eligible: (OfflineEntry) -> Boolean,
  private val finished: (OfflineEntry) -> Boolean,
  private val start: (OfflineEntry) -> Unit,
) {
  private val active = linkedSetOf<String>()

  fun isActive(id: String): Boolean = id in active

  fun release(id: String) {
    active -= id
  }

  fun pump() {
    val waiting = load().filter { eligible(it) && !finished(it) }.sortedBy(OfflineEntry::order)
    active.retainAll(waiting.mapTo(HashSet(), OfflineEntry::id))
    val starts = waiting.filter { it.id !in active }.take((limit - active.size).coerceAtLeast(0))
    active += starts.map(OfflineEntry::id)
    starts.forEach(start)
  }
}
