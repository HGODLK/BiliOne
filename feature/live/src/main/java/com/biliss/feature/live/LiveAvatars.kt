package com.biliss.feature.live

import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliPrivateMessageApi
import com.biliss.core.bili.live.LiveChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 聊天推送里常常不带头像，按 uid 成批补上，搬自老版：先等一小会儿攒一批，每批最多 50 个，查不到的隔一阵再查。 */
internal class LiveAvatars(private val scope: CoroutineScope, private val onFound: (Map<Long, Pair<String, String>>) -> Unit) {
  private val pending = linkedSetOf<Long>()
  private val retryAfter = mutableMapOf<Long, Long>()
  private val cache = object : LinkedHashMap<Long, Pair<String, String>>(128, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Pair<String, String>>?): Boolean = size > MAX_AVATAR_CACHE
  }
  private var job: Job? = null

  /** 查过的、和自己的，直接填上。 */
  fun fill(message: LiveChatMessage): LiveChatMessage {
    val uid = message.uid ?: return message
    val user = AccountCenter.user.value
    return message.named(cache[uid] ?: if (user.isLogin && user.mid == uid) user.name to user.face else return message)
  }

  fun enqueue(messages: List<LiveChatMessage>) {
    val now = System.currentTimeMillis()
    messages.forEach { message ->
      val uid = message.uid ?: return@forEach
      if (uid > 0L && message.faceUrl.isNullOrBlank() && cache[uid] == null && (retryAfter[uid] ?: 0L) <= now) pending += uid
    }
    if (pending.isEmpty() || job?.isActive == true) return
    job = scope.launch {
      delay(AVATAR_BATCH_DELAY_MS)
      while (pending.isNotEmpty()) {
        val batch = pending.take(50)
        pending.removeAll(batch.toSet())
        val profiles = withContext(Dispatchers.IO) {
          try {
            BiliPrivateMessageApi.getMessageUsers(batch)
          } catch (_: Exception) {
            emptyMap()
          }
        }
        val retryAt = System.currentTimeMillis() + AVATAR_FAILURE_BACKOFF_MS
        batch.filterNot(profiles::containsKey).forEach { retryAfter[it] = retryAt }
        profiles.forEach { (uid, profile) ->
          cache[uid] = profile
          retryAfter.remove(uid)
        }
        if (profiles.isNotEmpty()) onFound(profiles)
      }
    }
  }

  private companion object {
    const val MAX_AVATAR_CACHE = 400
    const val AVATAR_BATCH_DELAY_MS = 80L
    const val AVATAR_FAILURE_BACKOFF_MS = 60_000L
  }
}

/** 补上名字和头像；推送里已经有的不动。 */
internal fun LiveChatMessage.named(profile: Pair<String, String>): LiveChatMessage =
  copy(uname = uname ?: profile.first, faceUrl = faceUrl?.ifBlank { null } ?: profile.second.takeIf(String::isNotBlank))
