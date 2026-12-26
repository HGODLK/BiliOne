package com.biliss.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.design.BilissTheme
import com.biliss.core.design.OverlayHost
import com.biliss.core.navigation.LocalPageStack
import com.biliss.core.navigation.PageHost
import com.biliss.core.navigation.Route
import com.biliss.core.navigation.rememberPageStack
import com.biliss.core.settings.AppSettings
import com.biliss.core.settings.ThemeMode
import com.biliss.feature.settings.ComponentsPage
import com.biliss.feature.space.SpacePage
import com.biliss.feature.video.VideoPage
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Rule

/**
 * 用假数据把样板页在手机竖屏、平板横屏、平板竖屏和深浅色下完整排一遍，出错就不过。
 * 设了环境变量 SHOTS（一个文件夹）时把画面存成图片，不用开模拟器就能看排版；模糊和真实视频在这里看不到。
 * 用例分在两个类里，可以同时跑。
 */
abstract class RenderTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  protected val titles = listOf("用三年时间，我把一座废弃灯塔改成了工作室", "这可能是今年最离谱的显卡评测", "【4K】凌晨四点的重庆，只有它还亮着灯", "挑战用一百块在东京吃一整天", "十分钟讲清楚黑洞到底是什么", "给流浪猫盖了一栋三层小别墅，它们却只喜欢纸箱", "短标题")

  protected fun video(i: Int, flat: Boolean = false): String {
    val own = """"title":"${titles[i % titles.size]}","pic":"https://i0.hdslb.com/bfs/archive/c$i.jpg","pubdate":${1766000000 - i * 90000},"created":${1766000000 - i * 90000}"""
    return if (flat) """{"aid":${100 + i},"bvid":"BV1xx411c7m$i","author":"灯塔里的阿北","mid":22,"play":${128000 * (i + 1)},"video_review":${430 * (i + 1)},"length":"12:0${i % 10}",$own}"""
    else """{"id":${100 + i},"aid":${100 + i},"goto":"av","bvid":"BV1xx411c7m$i","cid":${900 + i},"duration":${300 + i * 77},"owner":{"mid":22,"name":"灯塔里的阿北","face":"https://i0.hdslb.com/bfs/face/f$i.jpg"},"stat":{"view":${128000 * (i + 1)},"danmaku":${430 * (i + 1)}},$own}"""
  }

  private fun reply(i: Int) = """{"rpid":${i + 1},"mid":${i + 5},"ctime":${1766000000 - i * 5000},"like":${1200 / (i + 1)},"rcount":${if (i == 0) 12 else 0},"action":${if (i == 1) 1 else 0},"up_action":{"like":${i == 0},"reply":false},
    "member":{"uname":"${listOf("海风与咸鱼", "机械键盘不加班", "官方小助手", "阿北")[i % 4]}","avatar":"https://i0.hdslb.com/bfs/face/r$i.jpg","level_info":{"current_level":${6 - i % 4}},"vip":{"vipStatus":${if (i % 2 == 0) 1 else 0}},"official_verify":{"type":${listOf(-1, -1, 1, 0)[i % 4]},"desc":"认证"}},
    "content":{"message":"${listOf("看到灯亮起来那一刻真的起鸡皮疙瘩了，三年坚持下来太不容易。", "推荐去看这期 BV1xx411c7m3 讲得更细", "活动详情见置顶。", "谢谢大家！第二期正在剪，这次会讲讲怎么把钢琴吊上去的，过程比想象中惊险得多。")[i % 4]}"},
    "replies":[${if (i == 0) """{"rpid":91,"mid":9,"ctime":1766000000,"member":{"uname":"阿北","avatar":""},"content":{"message":"谢谢你！"}}""" else ""}]}"""

  private val works = listOf("深海来信", "第七观测站", "雨后的旧书店", "星轨列车", "山间食堂", "無名の庭", "长安夜行录", "白塔之下")

  private fun work(i: Int, type: Int) = """{"title":"${works[i % works.size]}","cover":"https://i0.hdslb.com/bfs/bangumi/poster$i.jpg","hover":{"img":"https://i0.hdslb.com/bfs/bangumi/wide$i.jpg","text":["奇幻","冒险","更新至第${i + 3}话"]},
    "sub_title":"灯塔熄灭以后，海的另一边有人回信","rating":"${"%.1f".format(9.6 - i % 8 * .3)}","season_id":${type * 100 + i},"season_type":$type,"link":"https://www.bilibili.com/bangumi/play/ss${type * 100 + i}"}"""

  private fun channel(url: String): String {
    val name = url.substringAfter("name=").substringBefore('&')
    val v = if ("web/v3" in url) 3 else 2
    val type = mapOf("anime" to 1, "guochuang" to 4, "movie" to 2, "tv" to 5, "documentary" to 3, "variety" to 7)[name] ?: 1
    fun items(from: Int, count: Int) = (from until from + count).joinToString(",") { work(it, type) }
    return """{"code":0,"data":{"modules":[{"style":"web_hot_v$v","title":"新热推荐","items":[${items(0, 6)}]},{"style":"web_rank_v$v","title":"热播榜","items":[${items(8, 10)}]},{"style":"web_feed_v$v","title":"猜你喜欢","items":[${items(20, 12)}]}]}}"""
  }

  private fun season(url: String): String {
    val id = Regex("(\\d+)$").find(url)?.value?.toInt() ?: 100
    fun episode(i: Int, title: String) = """{"id":${id * 100 + i},"aid":${i + 1},"bvid":"BV1xx411c7m$i","cid":${900 + i},"title":"$title","long_title":"${titles[i % titles.size]}","cover":"https://i0.hdslb.com/bfs/archive/c$i.jpg","duration":1430000}"""
    val movie = id / 100 == 2
    return """{"code":0,"result":{"season_id":$id,"media_id":$id,"title":"${works[id % works.size]}","cover":"https://i0.hdslb.com/bfs/bangumi/poster${id % 100}.jpg","type":${id / 100},"evaluate":"灯塔熄灭的那个晚上，守塔人的女儿收到了一封没有邮戳的信。写信的人说，海的另一边也有一座塔，也在等一个人把灯点亮。她带着信和一只会说话的海鸥出发，沿着消失的航线一座岛一座岛地找过去。",
      "actors":"阿北：灯塔里的阿北\\n海鸥：海风与咸鱼","staff":"导演：某人\\n脚本：某人","areas":[{"name":"日本"}],"styles":["奇幻","冒险","治愈"],"new_ep":{"desc":"连载中, 每周四 22:00 更新"},"publish":{"pub_time_show":"2026年10月03日"},"rating":{"score":9.6,"count":182000},
      "stat":{"views":120000000,"danmakus":2300000,"favorites":5600000,"likes":930000,"coins":610000},"seasons":[{"season_id":$id,"season_title":"第一季"},{"season_id":${id + 1},"season_title":"第二季"}],
      "episodes":[${if (movie) episode(0, "正片") else (0 until 12).joinToString(",") { episode(it % 9, "${it + 1}").replace("\"id\":${id * 100 + it % 9}", "\"id\":${id * 100 + it}") }}],"section":[{"id":7,"title":"PV","episodes":[${episode(8, "预告")}]}]}}"""
  }

  private fun answer(url: String): String {
    val list = (0 until 20).joinToString(",") { video(it) }
    return when {
      "pgc/page/web" in url -> channel(url)
      "pgc/web/timeline" in url -> """{"code":0,"result":[${(0..6).joinToString(",") { day -> """{"date":"12-2$day","day_of_week":${day + 1},"is_today":${if (day == 3) 1 else 0},"episodes":[${(0 until 6).joinToString(",") { """{"season_id":${300 + it},"episode_id":${it + 1},"title":"${works[(it + day) % works.size]}","ep_cover":"https://i0.hdslb.com/bfs/archive/t$it.jpg","pub_index":"第${it + 4}话","pub_time":"2$it:00","published":${if (it < 2) 1 else 0}}""" }}]}""" }}]}"""
      "season/index/result" in url -> """{"code":0,"data":{"has_next":0,"total":8,"list":[${(0 until 8).joinToString(",") { """{"season_id":${700 + it},"title":"${works[it]}","cover":"https://i0.hdslb.com/bfs/bangumi/poster${it + 40}.jpg","score":"${"%.1f".format(9.1 - it * .2)}","index_show":"全1话"}""" }}]}}"""
      "pgc/view/web/season" in url -> season(url)
      "top/feed/rcmd" in url -> """{"code":0,"data":{"item":[$list]}}"""
      "web-interface/popular" in url -> """{"code":0,"data":{"list":[$list]}}"""
      "dynamic/v1/feed/space" in url -> """{"code":0,"data":{"has_more":false,"offset":"","items":[${(0 until 6).joinToString(",") { """{"id_str":"${800 + it}","basic":{"comment_id_str":"${800 + it}","comment_type":17},"modules":{"module_author":{"mid":22,"name":"灯塔里的阿北","face":"https://i0.hdslb.com/bfs/face/f0.jpg","pub_ts":1766000000},"module_dynamic":{"desc":{"text":"第${it + 1}条：今天把灯塔的旋转楼梯刷完了。"}},"module_stat":{"like":{"count":12},"comment":{"count":3},"forward":{"count":1}}}}""" }}]}}"""
      "acc/info" in url -> """{"code":0,"data":{"mid":22,"name":"灯塔里的阿北","face":"https://i0.hdslb.com/bfs/face/f0.jpg","top_photo":"https://i0.hdslb.com/bfs/space/banner.png","sign":"在海边修灯塔，也修别的东西。合作请私信。","sex":"男","level":6,"vip":{"status":1,"label":{"text":"年度大会员"}},"official":{"role":1,"type":0,"title":"知名生活区 UP 主","desc":""},"is_followed":false}}"""
      "interface/nav" in url -> """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png","sub_url":"https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"}}}"""
      "relation/stat" in url -> """{"code":0,"data":{"follower":1284000,"following":231}}"""
      "space/upstat" in url -> """{"code":0,"data":{"likes":20480000}}"""
      "arc/search" in url -> """{"code":0,"data":{"list":{"vlist":[${(0 until 20).joinToString(",") { video(it, true) }}]},"page":{"count":20}}}"""
      "web-interface/view" in url -> {
        val i = Regex("c7m(\\d+)").find(url)?.groupValues?.get(1)?.toInt() ?: 0
        """{"code":0,"data":{"bvid":"BV1xx411c7m$i","aid":${100 + i},"cid":${900 + i},"title":"${titles[i % titles.size]}","pic":"https://i0.hdslb.com/bfs/archive/c$i.jpg","pubdate":1766000000,"duration":754,"desc":"灯塔改造第一期","copyright":1,"owner":{"mid":22,"name":"灯塔里的阿北","face":"https://i0.hdslb.com/bfs/face/f0.jpg"},"stat":{"view":1280000,"danmaku":4300,"reply":3021,"favorite":88000,"coin":65000,"share":1200,"like":152000},"pages":[{"page":1,"cid":${900 + i},"part":"上","duration":754},{"page":2,"cid":${901 + i},"part":"下","duration":654}]}}"""
      }
      "archive/related" in url -> """{"code":0,"data":[$list]}"""
      "search/type" in url || "wbi/search" in url -> """{"code":0,"data":{"numPages":1,"result":[${(0 until 20).joinToString(",") { """{"type":"video","aid":${100 + it},"bvid":"BV1xx411c7m$it","title":"${titles[it % titles.size]}","author":"灯塔里的阿北","mid":22,"pic":"//i0.hdslb.com/bfs/archive/c$it.jpg","play":${128000 * (it + 1)},"video_review":430,"duration":"12:0${it % 10}","pubdate":1766000000,"upic":"https://i0.hdslb.com/bfs/face/f$it.jpg"}""" }}]}}"""
      "square" in url || "hotword" in url -> """{"code":0,"data":{"trending":{"list":[${(0 until 10).joinToString(",") { """{"keyword":"${titles[it % titles.size].take(9)}","show_name":"${titles[it % titles.size].take(9)}"}""" }}]}},"list":[${(0 until 10).joinToString(",") { """{"keyword":"${titles[it % titles.size].take(9)}","show_name":"${titles[it % titles.size].take(9)}"}""" }}]}"""
      "fav/folder/created/list-all" in url -> """{"code":0,"data":{"list":[{"id":7,"title":"灯塔合集","media_count":20,"attr":0}]}}"""
      "fav/resource" in url -> """{"code":0,"data":{"info":{"id":7,"title":"灯塔合集","media_count":20},"has_more":false,"medias":[${(0 until 20).joinToString(",") { """{"id":${100 + it},"type":2,"title":"${titles[it % titles.size]}","cover":"https://i0.hdslb.com/bfs/archive/c$it.jpg","page":1,"duration":${300 + it * 77},"attr":0,"bvid":"BV1xx411c7m$it","bv_id":"BV1xx411c7m$it","pubtime":1766000000,"upper":{"mid":22,"name":"灯塔里的阿北","face":"https://i0.hdslb.com/bfs/face/f$it.jpg"},"cnt_info":{"play":${128000 * (it + 1)},"danmaku":430,"collect":88},"ugc":{"first_cid":${900 + it}}}""" }}]}}"""
      "get_sessions" in url -> """{"code":0,"data":{"session_list":[${(0 until 12).joinToString(",") { """{"talker_id":${it + 1},"system_msg_type":7,"session_ts":${(1766000000L - it * 90000) * 1000000},"unread_count":${if (it == 1) 3 else 0},"account_info":{"name":"${listOf("海风与咸鱼", "机械键盘不加班", "官方小助手", "阿北")[it % 4]}","pic_url":"https://i0.hdslb.com/bfs/face/m$it.jpg"},"last_msg":{"msg_type":1,"sender_uid":${it + 1},"receiver_id":9,"msg_seqno":${it + 1},"msg_key":${it + 1},"content":"{\"content\":\"第二期什么时候更新呀，钢琴那段太精彩了\"}"}}""" }}]}}"""
      "fetch_session_msgs" in url -> {
        fun words(i: Int) = """{\"content\":\"${listOf("第二期在剪了，周末见", "太好了！钢琴是怎么吊上去的", "从窗户，拆了三扇", "先看这期，讲过一半", "")[i]}\"}"""
        val share = """{\"title\":\"${titles[0]}\",\"bvid\":\"BV1xx411c7m0\",\"cover\":\"https://i0.hdslb.com/bfs/archive/c0.jpg\"}"""
        """{"code":0,"data":{"has_more":0,"messages":[${listOf(0, 1, 2, 3, 4).joinToString(",") { """{"sender_uid":${if (it == 1) 1 else 3},"receiver_id":9,"msg_type":${if (it == 4) 7 else 1},"msg_seqno":${it + 1},"msg_key":${it + 50},"timestamp":${1766000000 + it * 60},"content":"${if (it == 4) share else words(it)}"}""" }}]}}"""
      }
      "user/cards" in url -> """{"code":0,"data":[{"mid":3,"name":"官方小助手","face":"https://i0.hdslb.com/bfs/face/m2.jpg"}]}"""
      "msgfeed/reply" in url -> """{"code":0,"data":{"cursor":{"is_end":true},"items":[${(0 until 5).joinToString(",") { """{"id":${it + 1},"reply_time":${1766000000 - it * 9000},"user":{"mid":${it + 5},"nickname":"${listOf("海风与咸鱼", "机械键盘不加班", "官方小助手", "阿北")[it % 4]}","avatar":"https://i0.hdslb.com/bfs/face/r$it.jpg"},"item":{"title":"回复了你的评论","business":"视频","business_id":1,"subject_id":${100 + it},"source_id":${it + 40},"root_id":${it + 40},"source_content":"我也觉得，那一段看了三遍","target_reply_content":"灯亮起来的那一刻真的好","uri":"https://www.bilibili.com/video/BV1xx411c7m$it"}}""" }}]}}"""
      "msgfeed/at" in url -> """{"code":0,"data":{"items":[]}}"""
      "tv-login/qrcode/auth_code" in url -> """{"code":0,"data":{"url":"https://example.com/scan","auth_code":"test"}}"""
      "qrcode/poll" in url -> """{"code":86039,"message":"","data":null}"""
      "x/v2/reply" in url -> """{"code":0,"data":{"cursor":{"all_count":3021,"is_end":true,"next":0},"page":{"count":4},"replies":[${(0 until 4).joinToString(",") { reply(it) }}]}}"""
      else -> """{"code":-1,"message":"无"}"""
    }
  }

  protected enum class Network { FULL, EMPTY, BROKEN, SLOW }

  /** 接口此刻的样子：有内容、什么都没有、报错、一直不回。 */
  protected var network = Network.FULL

  // 同一沙箱中的 OkHttpClient 可能复用，拦截器按当前测试分发，避免拿到上一例的响应。
  protected var commentReply: ((String) -> String)?
    get() = currentCommentReply
    set(value) { currentCommentReply = value }

  @org.junit.After fun clearCommentReply() {
    currentCommentReply = null
  }

  private fun fakeNetwork() {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val url = chain.request().url.toString()
      val intercepted = commentReply?.takeIf { chain.request().url.encodedPath.startsWith("/x/v2/reply") }
      val reply = intercepted?.invoke(chain.request().url.encodedPath) ?: when (network) {
        Network.FULL -> answer(url)
        Network.EMPTY -> """{"code":0,"data":{},"result":{}}"""
        Network.BROKEN -> """{"code":-500,"message":"服务器开小差了"}"""
        Network.SLOW -> { runCatching { Thread.sleep(20_000) }; throw java.io.IOException("没有回应") }
      }
      Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok").body(reply.toResponseBody("application/json".toMediaType())).build()
    }.build()
    BiliHttpClient.init(compose.activity)
    listOf("client", "publicClient").forEach { name ->
      BiliHttpClient::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }.let { field ->
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
        unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), lazyOf(client))
      }
    }
    SingletonImageLoader.setUnsafe { context ->
      ImageLoader.Builder(context).components { add(Interceptor { chain -> fake(chain.request.data.toString(), chain) }) }.build()
    }
  }

  protected fun shoot(name: String, dark: Boolean, then: () -> Unit = {}, content: @Composable () -> Unit) {
    fakeNetwork()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      BilissTheme(AppSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) { content() }
    }
    settle()
    then()
    settle()
    save(name)
  }

  protected fun save(name: String) {
    if (System.getenv("SHOTS") != null) write(name, picture())
  }

  private fun write(name: String, bitmap: Bitmap) {
    val folder = System.getenv("SHOTS") ?: return
    File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
  }

  protected fun picture(): Bitmap {
    val view = compose.activity.window.decorView
    return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
  }

  /** 缩成每格 4×4 像素的亮度图，比起来快，也不计较字边上的细微差别。 */
  protected fun glance(): Glance = picture().let { full ->
    val w = full.width / 4
    val h = full.height / 4
    val small = Bitmap.createScaledBitmap(full, w, h, true)
    val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
    Glance(w, h, IntArray(w * h) { pixels[it].let { c -> ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10 } })
  }

  protected class Glance(val width: Int, val height: Int, val light: IntArray) {
    /** 两张里明暗明显不同的地方占多少。 */
    fun differs(other: Glance, by: Int = 24): Float = light.indices.count { kotlin.math.abs(light[it] - other.light[it]) > by } / light.size.toFloat()
  }

  /** 某一帧和前后两帧都不同、而前后两帧彼此一样的地方占多少：就是闪了一下。[from] 只看这一列往右。 */
  protected fun blink(frames: List<Glance>, from: Float = 0f): Float = frames.windowed(3).maxOfOrNull { (a, b, c) ->
    a.light.indices.count { it % a.width >= a.width * from && kotlin.math.abs(a.light[it] - b.light[it]) > 40 && kotlin.math.abs(c.light[it] - b.light[it]) > 40 && kotlin.math.abs(a.light[it] - c.light[it]) < 16 } / a.light.size.toFloat()
  } ?: 0f

  /** 横移加交叉渐变时文字本来就在动，只看一大块一大块的平均亮度：某一帧偏离前后两帧的中间值多少，就是闪了一下。 */
  protected fun flash(frames: List<Glance>): Float {
    val blocks = frames.map { shot ->
      val sum = FloatArray(BlockColumns * BlockRows)
      val count = IntArray(sum.size)
      shot.light.forEachIndexed { at, light -> (at / shot.width * BlockRows / shot.height * BlockColumns + at % shot.width * BlockColumns / shot.width).let { sum[it] += light.toFloat(); count[it]++ } }
      FloatArray(sum.size) { sum[it] / count[it] }
    }
    return blocks.windowed(3).maxOfOrNull { (a, b, c) -> a.indices.maxOf { kotlin.math.abs(b[it] - (a[it] + c[it]) / 2) } }?.div(255f) ?: 0f
  }

  private val BlockColumns = 6
  private val BlockRows = 8

  /** 从屏幕高度的 [from] 往下，两张里亮度不同的地方占多少。 */
  protected fun below(a: Glance, b: Glance, from: Float): Float = (a.width * (a.height * from).toInt() until a.light.size).count { kotlin.math.abs(a.light[it] - b.light[it]) > 3 } / a.light.size.toFloat()

  /** 等封面都淡完、画面不再变，再量。 */
  protected fun calm(): Glance {
    settle()
    var last = glance()
    repeat(12) {
      repeat(4) { step(60); Thread.sleep(5) }
      val now = glance()
      if (now.differs(last, 2) == 0f) return now
      last = now
    }
    return last
  }

  /** 一帧一帧往下走。环境变量 FILM 为真时把每一帧存成图，第几段从 0 数起。 */
  protected fun film(count: Int): List<Glance> {
    val reel = reels++
    return List(count) { step(16); if (System.getenv("FILM") != null) save("film-${javaClass.simpleName}-$reel-%02d".format(it)); glance() }
  }

  private companion object {
    var reels = 0
    @Volatile var currentCommentReply: ((String) -> String)? = null
  }

  /** 返回并一帧一帧走完，页面撤掉的那一下画面不能跳。 */
  protected fun leave(what: String, back: () -> Unit = { compose.activityRule.scenario.onActivity { pages.back() } }) {
    val left = pages.frames.size - 1
    back()
    var last: Glance? = null
    var count = 0
    var before: Bitmap? = null
    while (pages.frames.size > left && count++ < 200) {
      if (pages.frames.last().motion.value < .02f) { last = glance(); before = picture() }
      step(16)
    }
    assertTrue("$what 没有退出去", pages.frames.size == left)
    if (System.getenv("SHOTS") != null) { before?.let { write("jump-$what-0", it) }; save("jump-$what-1") }
    val jump = last?.differs(glance()) ?: 1f
    assertTrue("$what 撤掉的那一下画面跳了 ${jump * 100}%", jump < .004f)
  }

  protected fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(150); Thread.sleep(8); org.robolectric.shadows.ShadowLooper.idleMainLooper() }

  protected lateinit var pages: com.biliss.core.navigation.PageStack<Route>

  @Composable protected fun Root(route: Route? = null) = Stage(route) { stack, host -> RootShell(stack) { host(it) } }

  /** 只放一样东西，单看它怎么长成页面。 */
  @Composable protected fun Stage(content: @Composable () -> Unit) = Stage(null) { _, host ->
    val root = com.biliss.core.design.rememberGlassBackdrop()
    com.biliss.core.design.GlassScene(Modifier.fillMaxSize(), backdrop = root, over = { host(root); com.biliss.core.navigation.UnifiedBackButton(pages, root) }) { content() }
  }

  @Composable protected fun Stage(route: Route?, base: @Composable (com.biliss.core.navigation.PageStack<Route>, @Composable (com.biliss.core.design.GlassBackdrop) -> Unit) -> Unit) {
    val stack = rememberPageStack<Route>().also { pages = it }
    val viewer = remember { com.biliss.core.design.ImageViewerState() }
    CompositionLocalProvider(LocalPageStack provides stack, com.biliss.core.design.LocalImageViewer provides viewer) {
      OverlayHost {
        LaunchedEffect(Unit) { if (route != null) stack.openPlain(route) }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
          base(stack) { root -> PageHost(stack, MaterialTheme.colorScheme.background, root) { frame ->
            when (val it = frame.route) {
              is Route.Space -> SpacePage(it)
              is Route.Video -> VideoPage(it, frame, stack)
              is Route.Bangumi -> com.biliss.feature.bangumi.BangumiPage(it, frame, stack)
              is Route.Folder -> com.biliss.feature.library.FolderPage(it)
              is Route.Search -> com.biliss.feature.search.SearchPage(it)
              is Route.Dynamic -> com.biliss.feature.dynamic.DynamicPage(it)
              is Route.Live -> com.biliss.feature.live.LivePage(it, frame, stack)
              is Route.BangumiSearch -> com.biliss.feature.bangumi.BangumiSearchPage(it)
              Route.Messages -> com.biliss.feature.library.MessagesPage()
              is Route.Chat -> com.biliss.feature.library.ChatPage(it)
              is Route.Article -> com.biliss.feature.article.ArticlePage(it)
              Route.Login -> com.biliss.feature.account.LoginPage()
              Route.History -> com.biliss.feature.library.HistoryPage()
              Route.WatchLater -> com.biliss.feature.library.WatchLaterPage()
              Route.Following -> com.biliss.feature.library.FollowingPage()
              Route.Offline -> com.biliss.feature.offline.OfflinePage()
              Route.Settings -> com.biliss.feature.settings.SettingsPage("0.1.0")
              else -> ComponentsPage()
            }
          } }
          com.biliss.core.design.ImageViewerHost(viewer)
        }
      }
    }
  }

  private fun fake(url: String, chain: Interceptor.Chain): ImageResult {
    val seed = url.substringBefore('@').hashCode()
    val hue = Math.floorMod(seed * 47, 360).toFloat()
    val w = if ("banner" in url) 800 else if ("face" in url) 160 else 320
    val h = if ("banner" in url) 125 else if ("face" in url) 160 else if ("poster" in url) 426 else 180
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawPaint(Paint().apply {
      shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Color.HSVToColor(floatArrayOf(hue, .65f, .85f)), android.graphics.Color.HSVToColor(floatArrayOf((hue + 70) % 360, .7f, .5f)), Shader.TileMode.CLAMP)
    })
    return SuccessResult(bitmap.asImage(), chain.request, DataSource.MEMORY_CACHE)
  }

  protected val video by lazy { Route.Video(com.biliss.core.bili.FeedCard.fromJson(org.json.JSONObject(video(0)))) }
  protected val space = Route.Space(22, "灯塔里的阿北", "https://i0.hdslb.com/bfs/face/f0.jpg")

  protected fun step(ms: Long) { compose.mainClock.advanceTimeBy(ms); org.robolectric.shadows.ShadowLooper.idleMainLooper() }

  /** 只在本地装作登录，用来看要登录才有的输入框。 */
  protected fun signIn() {
    val field = com.biliss.core.bili.AccountCenter::class.java.getDeclaredField("_user").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST") val state = field.get(com.biliss.core.bili.AccountCenter) as kotlinx.coroutines.flow.MutableStateFlow<com.biliss.core.bili.UserInfo>
    state.value = com.biliss.core.bili.UserInfo(1, "测试", "", isLogin = true)
  }

  /** 点开一张卡再返回，路上每一刻都要能画出来；[tag] 只用来给图片取名。 */
  /** 触屏播放页默认收起控件。一次轻点后等双击判定和控件淡入。 */
  protected fun tapPlayer() {
    compose.onRoot().performTouchInput { click(Offset(width * .36f, height * .16f)) }
    repeat(6) { step(120) }
  }

  protected fun fly(tag: String, title: String, dark: Boolean = false, content: @Composable () -> Unit = { Root() }, tap: TouchInjectionScope.() -> Unit = { click() }) = shoot("$tag-back", dark, {
    save("$tag-before")
    compose.onAllNodesWithText(title).onFirst().performTouchInput(tap)
    repeat(8) { step(48); save("$tag-open$it") }
    settle()
    save("$tag-shown")
    assertTrue("没有打开页面", pages.top != null)
    if (pages.top?.route is Route.Video) tapPlayer()
    compose.onNodeWithContentDescription("返回").performClick()
    repeat(8) { step(48); save("$tag-close$it") }
    settle()
    assertTrue("返回键没有生效", pages.frames.isEmpty())
  }, content)
}

internal const val Tablet = "sw924dp-w1480dp-h924dp-land-mdpi"
internal const val Upright = "sw924dp-w924dp-h1480dp-port-mdpi"
internal const val Phone = "sw430dp-w430dp-h932dp-port-mdpi"
