package com.biliss.feature.comment

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biliss.core.bili.AccountCenter
import com.biliss.core.bili.BiliCommentApi
import com.biliss.core.bili.BiliCommentWebRiskProvider
import com.biliss.core.bili.BiliEmotePackage
import com.biliss.core.bili.BiliFollowApi
import com.biliss.core.bili.BiliPrivateMessageApi
import com.biliss.core.bili.BiliSearchApi
import com.biliss.core.bili.CommentItem
import com.biliss.core.bili.CommentNavigationTarget
import com.biliss.core.bili.CommentSort
import com.biliss.core.bili.MentionSuggestion
import com.biliss.core.design.LoaderShelf
import com.biliss.core.design.PageSlice
import com.biliss.core.design.PagedLoader
import com.biliss.core.design.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 评论区归属：[type] 1 视频，12 专栏，11/17 动态。[ownerMid] 用于 UP 标识和管理权限。 */
data class CommentSubject(val oid: Long, val type: Int = 1, val ownerMid: Long = 0L)

/** 一层楼中楼。 */
class CommentFloor(val root: CommentItem, val replies: PagedLoader<Int, CommentItem>, val targetRpid: Long)

/** 正在写的评论；关掉编辑框后保留，发送成功才清空。 */
data class CommentDraft(val text: String = "", val image: Uri? = null, val root: CommentItem? = null, val parent: CommentItem? = null)

class CommentViewModel(val subject: CommentSubject) : ViewModel() {
  private val _total = MutableStateFlow(0L)
  val total: StateFlow<Long> = _total.asStateFlow()
  private val _sort = MutableStateFlow(CommentSort.DEFAULT)
  val sort: StateFlow<CommentSort> = _sort.asStateFlow()
  private val _floor = MutableStateFlow<CommentFloor?>(null)
  val floor: StateFlow<CommentFloor?> = _floor.asStateFlow()
  private val _emotes = MutableStateFlow<List<BiliEmotePackage>>(emptyList())
  val emotes: StateFlow<List<BiliEmotePackage>> = _emotes.asStateFlow()
  val editor = androidx.compose.foundation.text.input.TextFieldState()
  var draft by mutableStateOf(CommentDraft())
  internal fun resetDraft(next: CommentDraft) {
    draft = next
    editor.edit { replace(0, length, next.text) }
  }
  /** 正在写评论，播放页据此暂停。 */
  var editing by mutableStateOf(false)
    internal set
  var sending by mutableStateOf(false)
    private set

  /** 刚发出去、还没在列表里展开过的那条。 */
  var written by mutableLongStateOf(0L)
    private set

  internal fun settled() { written = 0L }

  /** 每种排序各留一份，切回来不用重取。 */
  private val shelf = LoaderShelf<CommentSort, CommentItem> { sort ->
    // 老版 AppRootVideoState.kt 1041–1044 行，主楼不按缓存中的账号状态切换接口。
    PagedLoader(viewModelScope, 1, CommentItem::rpid) { page: Int ->
      val response = BiliCommentApi.getComments(subject.oid, page, sort.apiValue, subject.type)
      if (response.totalCount > 0) _total.value = response.totalCount
      PageSlice(response.items, (page + 1).takeIf { response.hasMore && response.items.isNotEmpty() })
    }
  }
  fun comments(sort: CommentSort): PagedLoader<*, CommentItem> = shelf[sort]
  private val comments: PagedLoader<*, CommentItem>
    get() = shelf[_sort.value]

  // 评论面板实际挂载时由 LoaderShelf 发出首个请求，避免只浏览视频就请求评论。
  fun changeSort(sort: CommentSort) {
    if (_sort.value == sort) return
    _sort.value = sort
  }

  fun openFloor(root: CommentItem, targetRpid: Long = 0L) {
    val loader = PagedLoader(viewModelScope, 1, CommentItem::rpid) { page: Int ->
      val response = BiliCommentApi.getCommentReplies(subject.oid, root.rpid, page, subject.type)
      PageSlice(response.items, (page + 1).takeIf { response.hasMore })
    }
    loader.refresh()
    _floor.value = CommentFloor(root, loader, targetRpid)
  }

  fun closeFloor() {
    _floor.value = null
  }

  /** 从消息通知进入：直接展开目标所在楼层。 */
  fun openTarget(target: CommentNavigationTarget) = act({}) {
    val thread = io { BiliCommentApi.getCommentThread(target.oid, target.rootRpid, target.type) }
      ?: error("这条评论已被删除")
    openFloor(thread.root, target.targetRpid)
  }

  fun loadEmotes() {
    if (_emotes.value.isEmpty()) act({}) { _emotes.value = io { BiliCommentApi.getReplyEmotes() } }
  }

  fun toggleLike(item: CommentItem, onError: (String) -> Unit) {
    val liked = !item.liked
    fun apply(value: Boolean) = update(item.rpid) {
      if (it.liked == value) it else it.copy(liked = value, likeCount = (it.likeCount + if (value) 1 else -1).coerceAtLeast(0))
    }
    // 先改界面，失败再退回。
    apply(liked)
    act({ apply(!liked); onError(it) }) { io { BiliCommentApi.setCommentLike(subject.oid, item.rpid, liked, subject.type) } }
  }

  fun delete(item: CommentItem, onError: (String) -> Unit) = act(onError) {
    io { BiliCommentApi.deleteComment(subject.oid, item.rpid, subject.type) }
    shelf.all.forEach { loader -> loader.edit { list -> list.filter { it.rpid != item.rpid } } }
    _floor.value?.replies?.edit { list -> list.filter { it.rpid != item.rpid } }
    if (_floor.value?.root?.rpid == item.rpid) closeFloor()
    _total.value = (_total.value - 1).coerceAtLeast(0)
  }

  fun togglePinned(item: CommentItem, onError: (String) -> Unit) = act(onError) {
    io { BiliCommentApi.setCommentTop(subject.oid, item.rpid, !item.isPinned, subject.type) }
    comments.refresh()
  }

  fun canDelete(item: CommentItem) = AccountCenter.signedIn && AccountCenter.mid.let { it == item.mid || it == subject.ownerMid }

  fun canPin(item: CommentItem) =
    AccountCenter.signedIn && AccountCenter.mid == subject.ownerMid && comments.state.value.items.any { it.rpid == item.rpid }

  fun send(context: Context, onSent: (visible: Boolean) -> Unit, onError: (String) -> Unit) {
    val current = draft.copy(text = editor.text.toString())
    if (sending || current.text.isBlank() && current.image == null) return
    sending = true
    act(onError, always = { sending = false }) {
      val risk = BiliCommentWebRiskProvider.collect(context.applicationContext)
      val sent = io {
        val image = current.image?.let { upload(context, it) }
        val root = current.root
        if (root == null) BiliCommentApi.addComment(subject.oid, current.text, risk, subject.type, image)
        else BiliCommentApi.addReply(subject.oid, root.rpid, (current.parent ?: root).rpid, current.text, risk, subject.type, image)
      }
      written = sent.rpid
      if (current.root == null) comments.edit { listOf(sent) + it } else {
        _floor.value?.takeIf { it.root.rpid == current.root.rpid }?.replies?.edit { it + sent }
        update(current.root.rpid) { it.copy(replyCount = it.replyCount + 1) }
      }
      _total.value += 1
      resetDraft(CommentDraft())
      onSent(current.root == null || _floor.value?.root?.rpid == current.root.rpid)
    }
  }

  /** 空关键词列出我的关注，否则搜索用户并把已关注的排在前面。 */
  suspend fun suggestMentions(keyword: String): List<MentionSuggestion> = try {
    io {
      val followed = if (AccountCenter.signedIn) BiliFollowApi.getFollowings(AccountCenter.mid, 1).items else emptyList()
      val own = followed.filter { keyword.isBlank() || it.name.contains(keyword, ignoreCase = true) }
        .map { MentionSuggestion(it.mid, it.name, it.face, "已关注", true) }
      val found = if (keyword.isBlank()) emptyList()
        else BiliSearchApi.searchUsers(keyword).map { MentionSuggestion(it.mid, it.name, it.face, "${it.fans} 粉丝", false) }
      (own + found).distinctBy { it.mid }.take(20)
    }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    emptyList()
  }

  private fun upload(context: Context, uri: Uri): BiliPrivateMessageApi.PrivateImageUpload {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("图片读取失败")
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
    return BiliPrivateMessageApi.uploadCommentImage(bytes, "comment.${mime.substringAfter('/')}", mime, size.outWidth, size.outHeight)
  }

  private fun update(rpid: Long, change: (CommentItem) -> CommentItem) {
    val edit = { list: List<CommentItem> -> list.map { if (it.rpid == rpid) change(it) else it } }
    shelf.all.forEach { it.edit(edit) }
    _floor.value?.let { floor ->
      floor.replies.edit(edit)
      if (floor.root.rpid == rpid) _floor.value = CommentFloor(change(floor.root), floor.replies, floor.targetRpid)
    }
  }

  private fun act(onError: (String) -> Unit, always: () -> Unit = {}, block: suspend () -> Unit) {
    viewModelScope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        onError(e.userMessage("操作失败，请重试"))
      } finally {
        always()
      }
    }
  }

  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}
