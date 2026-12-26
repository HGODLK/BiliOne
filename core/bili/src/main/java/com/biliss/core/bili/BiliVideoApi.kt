package com.biliss.core.bili

/**
 * 视频信息与播放地址接口。
 *
 * 覆盖视频/番剧播放地址（DASH 流优选、音轨选择、HDR/杜比回退）、视频资料缓存、
 * 在线人数、互动（点赞/投币）、相关推荐与帧率解析。
 */

import android.os.SystemClock
import android.util.Log
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject


/**
 * 视频信息与播放地址 API 集合。
 */
object BiliVideoApi {
  private const val VIDEO_INFO_CACHE_TTL_MS = 2 * 60 * 1000L
  private const val VIDEO_INFO_CACHE_LIMIT = 64
  private val videoInfoCache = ConcurrentHashMap<String, CachedVideoInfo>()
  private val videoInfoRequests = ConcurrentHashMap<String, BlockingRequest<VideoInfo?>>()

  // ── 视频信息 ────────────────────────────────────────────────────────────

  /** 按 BV 号读取视频资料（带进程内缓存与并发合并）。 */
  fun getVideoInfo(bvid: String): VideoInfo? {
    val key = bvid.trim()
    if (key.isBlank()) return null
    val now = SystemClock.elapsedRealtime()
    videoInfoCache[key]
      ?.takeIf { now - it.loadedAtMs < VIDEO_INFO_CACHE_TTL_MS }
      ?.let {
        return it.info
      }

    val request = BlockingRequest<VideoInfo?>()
    val active = videoInfoRequests.putIfAbsent(key, request)
    if (active != null) {
      return active.await()
    }

    return try {
      val loaded = requestVideoInfo(key)
      if (loaded != null) {
        val loadedAt = SystemClock.elapsedRealtime()
        videoInfoCache[key] = CachedVideoInfo(loaded, loadedAt)
        trimVideoInfoCache(loadedAt)
      }
      request.complete(loaded)
      loaded
    } catch (error: Throwable) {
      request.completeExceptionally(error)
      throw error
    } finally {
      videoInfoRequests.remove(key, request)
    }
  }

  private fun requestVideoInfo(bvid: String): VideoInfo? {
    return requestVideoInfoByParameter("bvid", bvid)
  }

  /** 按 aid 读取视频资料。 */
  fun getVideoInfoByAid(aid: Long): VideoInfo? {
    if (aid <= 0L) return null
    return requestVideoInfoByParameter("aid", aid.toString())
  }

  private fun requestVideoInfoByParameter(parameter: String, value: String): VideoInfo? {
    val resp = BiliHttpClient.get("https://api.bilibili.com/x/web-interface/view?$parameter=$value")
    val body = resp.body?.string().orEmpty()
    resp.close()
    val json = JSONObject(body)
    if (json.optInt("code") != 0) return null
    val data = json.getJSONObject("data")
    val stat = data.getJSONObject("stat")
    val owner = data.getJSONObject("owner")
    val pagesArr = data.optJSONArray("pages")
    val pages = mutableListOf<VideoPage>()
    if (pagesArr != null) {
      for (i in 0 until pagesArr.length()) {
        val p = pagesArr.getJSONObject(i)
        pages.add(
          VideoPage(
            page = p.getInt("page"),
            cid = p.getLong("cid"),
            part = p.optString("part", ""),
            durationSeconds = p.optLong("duration", 0),
          )
        )
      }
    }
    val collection =
      data.optJSONObject("ugc_season")?.let { season ->
        val sectionGroups = mutableListOf<VideoCollectionSection>()
        val episodes = buildList {
          val sections = season.optJSONArray("sections")
          if (sections != null) {
            for (sectionIndex in 0 until sections.length()) {
                val sectionEpisodes =
                  sections.optJSONObject(sectionIndex)?.optJSONArray("episodes") ?: continue
              val section = sections.optJSONObject(sectionIndex) ?: JSONObject()
              val sectionItems = buildList {
                for (episodeIndex in 0 until sectionEpisodes.length()) {
                  val episode = sectionEpisodes.optJSONObject(episodeIndex) ?: continue
                  val arc = episode.optJSONObject("arc") ?: JSONObject()
                  val author = arc.optJSONObject("author") ?: JSONObject()
                  val episodeStat = arc.optJSONObject("stat") ?: JSONObject()
                  val episodePage = episode.optJSONObject("page") ?: JSONObject()
                  val episodeBvid = episode.optString("bvid")
                  if (episodeBvid.isBlank()) continue
                  add(
                    VideoCollectionEpisode(
                      aid = arc.optLong("aid", episode.optLong("aid")),
                      bvid = episodeBvid,
                      cid = episodePage.optLong("cid", episode.optLong("cid")),
                      title = episode.optString("title", arc.optString("title")),
                      coverUrl =
                        com.biliss.core.bili.UrlPolicy.normalizeImageUrl(arc.optString("pic"))
                          .orEmpty(),
                      // page.duration 是当前子视频的时长，不能用合集或稿件总时长替代。
                      durationSeconds =
                        episodePage.optLong("duration")
                          .takeIf { it > 0L }
                          ?: episode.optLong("duration")
                            .takeIf { it > 0L }
                          ?: arc.optLong("duration"),
                      uploaderName = author.optString("name", owner.optString("name")),
                      uploaderFace =
                        com.biliss.core.bili.UrlPolicy.normalizeImageUrl(
                            author.optString("face", owner.optString("face"))
                          )
                          .orEmpty(),
                      uploaderMid = author.optLong("mid", owner.optLong("mid")),
                      playCount = episodeStat.optLong("view"),
                      danmakuCount = episodeStat.optLong("danmaku"),
                      publishedAt = arc.optLong("pubdate"),
                    )
                  )
                }
              }
              addAll(sectionItems)
              if (sectionItems.isNotEmpty()) {
                sectionGroups +=
                  VideoCollectionSection(
                    id = section.optLong("section_id", section.optLong("id", sectionIndex.toLong())),
                    title =
                      section.optString("title")
                        .ifBlank { section.optString("name") }
                        .ifBlank { "第 ${sectionIndex + 1} 组" },
                    episodes = sectionItems,
                  )
              }
            }
          }
        }
        VideoCollection(
            id = season.optLong("id"),
            title = season.optString("title").ifBlank { "视频合集" },
            episodes = episodes.distinctBy { it.bvid to it.cid },
            sections =
              sectionGroups.map {
                it.copy(episodes = it.episodes.distinctBy { episode -> episode.bvid to episode.cid })
              },
          )
          .takeIf { it.episodes.isNotEmpty() }
      }
    return VideoInfo(
      bvid = data.getString("bvid"),
      aid = data.getLong("aid"),
      cid = data.getLong("cid"),
      title = data.getString("title"),
      coverUrl = data.getString("pic"),
      uploaderName = owner.getString("name"),
      uploaderFace =
        com.biliss.core.bili.UrlPolicy.normalizeImageUrl(owner.getString("face")).orEmpty(),
      uploaderMid = owner.getLong("mid"),
      durationSeconds = data.optLong("duration", 0),
      playCount = stat.getLong("view"),
      danmakuCount = stat.getLong("danmaku"),
      replyCount = stat.getLong("reply"),
      likeCount = stat.getLong("like"),
      coinCount = stat.getLong("coin"),
      favoriteCount = stat.getLong("favorite"),
      shareCount = stat.getLong("share"),
      publishedAt = data.optLong("pubdate", 0),
      desc = data.optString("desc", ""),
      pages = pages,
      collection = collection,
      copyright = data.optInt("copyright", 0),
    )
  }

  private fun trimVideoInfoCache(now: Long) {
    videoInfoCache.entries.removeIf { now - it.value.loadedAtMs >= VIDEO_INFO_CACHE_TTL_MS }
    while (videoInfoCache.size > VIDEO_INFO_CACHE_LIMIT) {
      val oldest = videoInfoCache.entries.minByOrNull { it.value.loadedAtMs } ?: break
      videoInfoCache.remove(oldest.key, oldest.value)
    }
  }

  /** 读取"xx 人正在看"文案。 */
  fun getOnlineViewerText(aid: Long, cid: Long): String? {
    if (aid <= 0 || cid <= 0) return null
    val resp =
      BiliHttpClient.get("https://api.bilibili.com/x/player/online/total?aid=$aid&cid=$cid")
    val body = resp.body?.string().orEmpty()
    resp.close()
    val json = JSONObject(body)
    if (json.optInt("code") != 0) return null
    val data = json.optJSONObject("data") ?: return null
    val show = data.optJSONObject("show_switch")
    val total = data.optString("total").trim()
    val count = data.optString("count").trim()
    return when {
      show?.optBoolean("total", true) != false && total.isNotBlank() -> total
      show?.optBoolean("count", true) != false && count.isNotBlank() -> count
      else -> null
    }
  }

  // ── 播放地址 ──────────────────────────────────────────────────────────────

  /** 拉取普通视频播放地址（DASH 流）。 */
  fun getSeekFrames(bvid: String, aid: Long, cid: Long): SeekFrames? {
    val id = if (bvid.isNotBlank()) "bvid=$bvid" else "aid=$aid"
    val response = BiliHttpClient.get("https://api.bilibili.com/x/player/videoshot?$id&cid=$cid&index=1")
    val body = response.use { it.body?.string().orEmpty() }
    return parseSeekFrames(JSONObject(body).optJSONObject("data") ?: return null)
  }

  fun parseSeekFrames(data: JSONObject): SeekFrames? {
    fun array(name: String) = data.optJSONArray(name) ?: JSONArray()
    val sheets = array("image").let { list -> List(list.length()) { list.optString(it).let { url -> if (url.startsWith("//")) "https:$url" else url } } }.filter { it.startsWith("http") }
    val seconds = array("index").let { list -> List(list.length()) { list.optInt(it) } }
    val frames = SeekFrames(sheets, data.optInt("img_x_len"), data.optInt("img_y_len"), data.optInt("img_x_size"), data.optInt("img_y_size"), seconds)
    return frames.takeIf { sheets.isNotEmpty() && seconds.size > 1 && it.columns > 0 && it.rows > 0 && it.width > 0 && it.height > 0 }
  }

  fun getPlayUrl(bvid: String, cid: Long): PlayUrlData? {
    // 未签名的旧接口会间歇返回只有风控凭证、没有视频流的“成功”响应。
    val query =
      BiliApiCommon.signedParams(
        linkedMapOf("bvid" to bvid, "cid" to cid.toString(), "qn" to "127", "fnval" to "4048", "fourk" to "1")
      ).toSortedMap().entries.joinToString("&") { (key, value) ->
        "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
      }
    val resp = BiliHttpClient.get("https://api.bilibili.com/x/player/wbi/playurl?$query")
    val body = resp.body?.string().orEmpty()
    resp.close()
    val json = JSONObject(body)
    if (json.optInt("code") != 0) {
      Log.w(
        BiliApiCommon.TAG,
        "playurl failed: code=${json.optInt("code")} bvid=$bvid cid=$cid " +
          "message=${json.optString("message")}",
      )
      return null
    }
    val data = json.optJSONObject("data") ?: return null
    return parsePlayUrlData(data)
      ?: error(
        if (data.has("v_voucher")) "B 站风控拦截了播放请求，请稍后重试或登录后再看"
        else "这个视频没有可用的播放流"
      ).also { Log.w(BiliApiCommon.TAG, "playurl empty: keys=${data.keys().asSequence().toList()}") }
  }

  /** 拉取番剧（PGC）播放地址。 */
  fun getBangumiPlayUrl(episodeId: Long, cid: Long): PlayUrlData? {
    if (episodeId <= 0L || cid <= 0L) return null
    val resp =
      BiliHttpClient.get(
        "https://api.bilibili.com/pgc/player/web/playurl?ep_id=$episodeId&cid=$cid" +
          "&qn=127&fnval=4048&fourk=1"
      )
    val body = resp.body?.string().orEmpty()
    resp.close()
    val json = JSONObject(body)
    if (json.optInt("code") != 0) {
      Log.w(
        BiliApiCommon.TAG,
        "pgc playurl failed: code=${json.optInt("code")} ep=$episodeId cid=$cid " +
          "message=${json.optString("message")}",
      )
      return null
    }
    val data = json.optJSONObject("result") ?: json.optJSONObject("data") ?: return null
    return parsePlayUrlData(data).also { parsed ->
      if (parsed == null) {
        Log.w(BiliApiCommon.TAG, "pgc playurl returned no DASH streams: ep=$episodeId cid=$cid")
      }
    }
  }

  fun bangumiEpisodeId(videoUrl: String): Long? =
    Regex("(?:/|^|\\b)ep(\\d+)(?:[/?#]|$)", RegexOption.IGNORE_CASE)
      .find(videoUrl)
      ?.groupValues
      ?.getOrNull(1)
      ?.toLongOrNull()

  fun parsePlayUrlData(data: JSONObject): PlayUrlData? {
    val dash = data.optJSONObject("dash")
    val streams = mutableListOf<VideoStream>()
    var dashAudio: AudioStream? = null
    if (dash != null) {
      val videos = dash.optJSONArray("video")
      if (videos != null) {
        val candidates = mutableListOf<VideoStream>()
        for (i in 0 until videos.length()) {
          val v = videos.getJSONObject(i)
          val qLabel =
            when (val q = v.optInt("id")) {
              16 -> "360P"
              32 -> "480P"
              64 -> "720P"
              74 -> "720P60"
              80 -> "1080P"
              112 -> "1080P+"
              116 -> "1080P60"
              120 -> "4K"
              125 -> "HDR"
              126 -> "杜比视界"
              127 -> "8K"
              else -> continue // 跳过未知编码
            }
          val url = v.optString("baseUrl").ifBlank { v.optString("base_url") }
          if (url.isNotBlank()) {
            candidates +=
              VideoStream(
                id = v.optInt("id"),
                quality = qLabel,
                url = url,
                codecId = v.optInt("codecid"),
                codecs = v.optString("codecs"),
                width = v.optInt("width"),
                height = v.optInt("height"),
                frameRate =
                  parseFrameRate(v.optString("frameRate").ifBlank { v.optString("frame_rate") }),
                bandwidth = v.optLong("bandwidth"),
                mimeType =
                  v.optString("mimeType").ifBlank {
                    v.optString("mime_type").ifBlank { "video/mp4" }
                  },
                initializationRange = dashInitializationRange(v),
                indexRange = dashIndexRange(v),
                backupUrls = dashBackupUrls(v, url),
              )
          }
        }
        // 接口对每个清晰度返回多种编码：每个清晰度只保留一条流，兼容性优先
        // AVC，其次 HEVC，再次 AV1，并按清晰度从高到低排序。
        streams += selectPreferredStreams(candidates)
      }
      dashAudio = bestDashAudio(dash.opt("audio"))
    }
    if (streams.isEmpty()) return null
    val dolbyAudio = bestDashAudio(dash?.optJSONObject("dolby")?.opt("audio"))
    val hiResAudio = bestDashAudio(dash?.optJSONObject("flac")?.opt("audio"))
    return PlayUrlData(
      dashAudioUrl = dashAudio?.url,
      dolbyAudioUrl = dolbyAudio?.url,
      hiResAudioUrl = hiResAudio?.url,
      dashAudio = dashAudio,
      dolbyAudio = dolbyAudio,
      hiResAudio = hiResAudio,
      streams = streams,
      currentStreamIndex = defaultStreamIndex(streams),
    )
  }

  fun bestDashAudio(value: Any?): AudioStream? {
    val candidates =
      when (value) {
        is JSONObject -> listOf(value)
        is JSONArray ->
          buildList {
            for (index in 0 until value.length()) {
              value.optJSONObject(index)?.let(::add)
            }
          }
        else -> emptyList()
      }
    return candidates
      .filter {
        it.optString("baseUrl").isNotBlank() || it.optString("base_url").isNotBlank()
      }
      .maxByOrNull { it.optLong("bandwidth") }
      ?.let { audio ->
        AudioStream(
          id = audio.optInt("id"),
          url = audio.optString("baseUrl").ifBlank { audio.optString("base_url") },
          bandwidth = audio.optLong("bandwidth"),
          mimeType =
            audio.optString("mimeType").ifBlank {
              audio.optString("mime_type").ifBlank { "audio/mp4" }
            },
          codecs = audio.optString("codecs"),
          initializationRange = dashInitializationRange(audio),
          indexRange = dashIndexRange(audio),
          backupUrls =
            dashBackupUrls(
              audio,
              audio.optString("baseUrl").ifBlank { audio.optString("base_url") },
            ),
        )
      }
  }

  fun bestDashAudioUrl(value: Any?): String? = bestDashAudio(value)?.url

  private fun dashBackupUrls(value: JSONObject, primaryUrl: String): List<String> {
    val candidates = value.optJSONArray("backupUrl") ?: value.optJSONArray("backup_url")
    if (candidates == null) return emptyList()
    return buildList {
        for (index in 0 until candidates.length()) {
          candidates.optString(index).takeIf { it.isNotBlank() && it != primaryUrl }?.let(::add)
        }
      }
      .distinct()
  }

  private fun dashInitializationRange(value: JSONObject): String {
    val segmentBase =
      value.optJSONObject("SegmentBase") ?: value.optJSONObject("segment_base") ?: return ""
    return segmentBase.optString("Initialization").ifBlank {
      segmentBase.optString("initialization")
    }
  }

  private fun dashIndexRange(value: JSONObject): String {
    val segmentBase =
      value.optJSONObject("SegmentBase") ?: value.optJSONObject("segment_base") ?: return ""
    return segmentBase.optString("indexRange").ifBlank { segmentBase.optString("index_range") }
  }

  fun codecPreference(stream: VideoStream): Int =
    when (stream.codecId) {
      7 -> 0 // AVC/H.264：硬件兼容性最广。
      12 -> 1 // HEVC/H.265。
      13 -> 2 // AV1。
      else -> 3
    }

  fun selectPreferredStreams(candidates: List<VideoStream>): List<VideoStream> =
    candidates
      .groupBy { it.id }
      .toSortedMap(compareByDescending<Int> { it })
      .values
      .map { variants -> variants.minBy(::codecPreference) }

  fun defaultStreamIndex(streams: List<VideoStream>): Int {
    if (streams.isEmpty()) return 0
    // HDR 与杜比视界需要匹配的显示/解码链路：默认回退到最高普通分辨率，
    // 特殊档位仍可在清晰度菜单中手动选择。
    return streams.indices
      .filter { streams[it].id !in setOf(125, 126) }
      .maxByOrNull { streams[it].id } ?: 0
  }

  fun parseFrameRate(value: String): Float {
    if (value.isBlank()) return 0f
    value.toFloatOrNull()?.let {
      return it
    }
    val parts = value.split('/')
    if (parts.size != 2) return 0f
    val numerator = parts[0].toFloatOrNull() ?: return 0f
    val denominator = parts[1].toFloatOrNull()?.takeIf { it != 0f } ?: return 0f
    return numerator / denominator
  }

  /** 读取点赞/投币/收藏等互动数据。 */
  fun getVideoEngagement(aid: Long): VideoEngagement {
    require(aid > 0) { "视频参数无效" }
    val json =
      BiliHttpClient.get("https://api.bilibili.com/x/web-interface/archive/relation?aid=$aid")
        .use { response -> JSONObject(response.body?.string().orEmpty()) }
    if (json.optInt("code") != 0) {
      throw IllegalStateException(json.optString("message", "互动状态获取失败"))
    }
    return parseVideoEngagement(json.getJSONObject("data"))
  }

  fun setVideoLike(aid: Long, liked: Boolean) {
    require(aid > 0) { "视频参数无效" }
    postVideoAction(
      "https://api.bilibili.com/x/web-interface/archive/like",
      mapOf("aid" to aid.toString(), "like" to if (liked) "1" else "2"),
      "点赞失败",
    )
  }

  /** 点踩只有手机端接口，要用扫码或短信登录时发的授权；没有就请用户重新登录一次。 */
  fun setVideoDislike(aid: Long, disliked: Boolean) {
    require(aid > 0) { "视频参数无效" }
    val token = BiliHttpClient.appAccessToken() ?: throw IllegalStateException("“不喜欢”需要新的登录授权，重新扫码登录一次就能用")
    var message = ""
    // 电视端和平板端发的授权要各用各的签名，不知道是哪种就都试一次。
    for (tablet in listOf(false, true)) {
      val params = dislikeParams(aid, disliked, token, tablet)
      val signed = if (tablet) AppSigner.locallySignedParams(params, tablet = true) else AppSigner.signedParams(AppSigningOperation.VIDEO_DISLIKE, params)
      val json = BiliHttpClient.postAppForm("https://app.bilibili.com/x/v2/view/dislike", signed, emptyMap()).use { JSONObject(it.body?.string().orEmpty()) }
      if (json.optInt("code", -1) == 0) return
      message = json.optString("message")
    }
    throw IllegalStateException(message.ifBlank { "操作失败，请重试" })
  }

  /** 接口里 0 是点踩、1 是撤回，和直觉相反。 */
  internal fun dislikeParams(aid: Long, disliked: Boolean, token: String, tablet: Boolean): Map<String, String> = linkedMapOf(
    "access_key" to token, "aid" to aid.toString(), "build" to if (tablet) "2001100" else "8000000", "dislike" to if (disliked) "0" else "1",
    "mobi_app" to if (tablet) "android_hd" else "android", "platform" to "android", "ts" to (System.currentTimeMillis() / 1_000L).toString())

  fun coinVideo(aid: Long, multiply: Int = 1, selectLike: Boolean = false) {
    require(aid > 0 && multiply in 1..2) { "投币参数无效" }
    postVideoAction(
      "https://api.bilibili.com/x/web-interface/coin/add",
      mapOf(
        "aid" to aid.toString(),
        "multiply" to multiply.toString(),
        "select_like" to if (selectLike) "1" else "0",
      ),
      "投币失败",
    )
  }

  private fun postVideoAction(url: String, fields: Map<String, String>, fallback: String) {
    val csrf = BiliApiCommon.requireCsrf()
    val resp =
      BiliHttpClient.postForm(
        url,
        fields + mapOf("csrf" to csrf, "csrf_token" to csrf),
      )
    val json = JSONObject(resp.body?.string().orEmpty())
    resp.close()
    if (json.optInt("code") != 0) throw IllegalStateException(json.optString("message", fallback))
  }

  // ── 相关推荐 ───────────────────────────────────────────────────────────────

  /** 拉取视频相关推荐。 */
  fun getRelated(bvid: String): List<FeedCard> {
    val resp =
      BiliHttpClient.get("https://api.bilibili.com/x/web-interface/archive/related?bvid=$bvid")
    val body = resp.body?.string().orEmpty()
    resp.close()
    val json = JSONObject(body)
    if (json.optInt("code") != 0) return emptyList()
    val list = json.optJSONArray("data") ?: return emptyList()
    val cards = mutableListOf<FeedCard>()
    for (i in 0 until list.length()) {
      try {
        cards.add(FeedCard.fromJson(list.getJSONObject(i)))
      } catch (_: Exception) {}
    }
    return cards
  }

  private data class CachedVideoInfo(val info: VideoInfo, val loadedAtMs: Long)
}
