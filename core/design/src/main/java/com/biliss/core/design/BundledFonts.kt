package com.biliss.core.design

import android.content.Context
import android.content.res.Resources
import android.util.Log
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 内置字体从私有目录里的解压文件加载。
 *
 * APK 里的字体是压缩的，系统按资源加载时会把整份读进 Java 堆并一直占着，三个字重就是四十多兆；
 * 从文件加载走内存映射，不占堆。第一次启动还没解压好，照旧按资源加载，同时在后台解压，下次起用文件。
 */
object BundledFonts {
  private const val TAG = "BilissFonts"
  private const val DIRECTORY = "bundled_fonts"
  private const val MIN_FREE_BYTES = 200L * 1024 * 1024

  @Volatile private var dir: File? = null
  @Volatile private var resources: Resources? = null
  private val scheduled: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap())
  private val worker = Executors.newSingleThreadExecutor { task ->
    Thread(task, "BilissFontUnpack").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
  }

  /** 必须在第一次用到字体之前调用。覆盖安装后目录名会变，旧的顺手清掉。 */
  @Synchronized
  fun initialize(context: Context) {
    if (dir != null) return
    val app = context.applicationContext
    val apk = File(app.applicationInfo.sourceDir)
    val root = File(app.noBackupFilesDir, DIRECTORY)
    val current = File(root, "${apk.lastModified()}-${apk.length()}")
    resources = app.resources
    dir = current
    worker.execute {
      current.mkdirs()
      root.listFiles()?.filter { it != current }?.forEach { it.deleteRecursively() }
    }
  }

  /** 界面字体。 */
  val sans: FontFamily by lazy {
    FontFamily(font(R.font.sarasa_ui_sc_regular, FontWeight.Normal), font(R.font.sarasa_ui_sc_semibold, FontWeight.Medium),
      font(R.font.sarasa_ui_sc_semibold, FontWeight.SemiBold), font(R.font.sarasa_ui_sc_bold, FontWeight.Bold))
  }

  private fun font(id: Int, weight: FontWeight): Font = file(id)?.let { Font(it, weight) } ?: Font(id, weight)

  private fun file(id: Int): File? {
    val base = dir ?: return null
    val res = resources ?: return null
    val target = File(base, "${res.getResourceEntryName(id)}.font")
    if (target.isFile && target.length() > 0L) return target
    if (scheduled.add(id)) worker.execute { unpack(res, id, target) }
    return null
  }

  private fun unpack(res: Resources, id: Int, target: File) {
    val parent = target.parentFile ?: return
    val temp = File(parent, "${target.name}.part")
    try {
      parent.mkdirs()
      if (parent.usableSpace < MIN_FREE_BYTES) return
      res.openRawResource(id).use { input -> temp.outputStream().use { input.copyTo(it, 64 * 1024) } }
      if (!temp.renameTo(target)) temp.delete()
    } catch (e: Exception) {
      temp.delete()
      Log.w(TAG, "字体解压失败，继续按资源加载：${target.name}", e)
    }
  }
}

/** 封面页和专栏的大标题。 */
val EditorialTitle: TextStyle
  get() = TextStyle(fontFamily = BundledFonts.sans, fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold)
