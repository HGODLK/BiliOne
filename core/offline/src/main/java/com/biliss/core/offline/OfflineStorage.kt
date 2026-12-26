package com.biliss.core.offline

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File

private const val DIRECTORY = "offline_media"
private const val RESERVE_BYTES = 32L * 1024 * 1024
private const val REPORT_BYTES = 512L * 1024

/** 缓存放在哪里：本机私有目录，或可移除 SD 卡上的应用目录。 */
internal class OfflineStorage(private val context: Context, private val store: OfflineStore) {
  val root: File
    get() = if (store.placeId == InternalStorage || store.placeRoot.isBlank()) internal else File(store.placeRoot)
  private val internal = File(context.filesDir, DIRECTORY)

  /** SD 卡被拔掉时为 false，此时保留清单但不读写。 */
  val available: Boolean
    get() = store.placeId == InternalStorage || root.parentFile?.let { it.exists() && it.canWrite() } == true

  fun places(): List<StoragePlace> {
    val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    val removable = context.getExternalFilesDirs(null).filterNotNull()
      .filter { runCatching { Environment.isExternalStorageRemovable(it) }.getOrDefault(false) && it.exists() && it.canWrite() }
      .mapIndexed { index, directory ->
        val volume = if (Build.VERSION.SDK_INT >= 24) runCatching { manager.getStorageVolume(directory) }.getOrNull() else null
        val key = (if (Build.VERSION.SDK_INT >= 24) volume?.uuid else null)?.ifBlank { null } ?: directory.absolutePath.hashCode().toString()
        val name = if (Build.VERSION.SDK_INT >= 24) volume?.getDescription(context).orEmpty().trim() else ""
        StoragePlace("sd:$key", name.ifBlank { if (index == 0) "SD 卡" else "SD 卡 ${index + 1}" }, File(directory, DIRECTORY), free(directory), store.placeId == "sd:$key")
      }
    return listOf(StoragePlace(InternalStorage, "本机存储", internal, free(internal), store.placeId == InternalStorage)) + removable
  }

  /** 先完整复制到临时目录并核对大小，再改名生效；中途失败不影响原缓存。 */
  fun copyTo(target: StoragePlace, onProgress: (Float) -> Unit) {
    val total = size(root)
    check(target.freeBytes > total + RESERVE_BYTES) { "目标存储空间不足" }
    check(target.root.listFiles().isNullOrEmpty()) { "目标位置已有缓存内容" }
    val temporary = File(target.root.parentFile ?: error("目标路径无效"), "${DIRECTORY}_migrating")
    try {
      if (temporary.exists()) temporary.deleteRecursively()
      check(temporary.mkdirs()) { "无法创建迁移目录" }
      copyTree(root, temporary) { onProgress(if (total <= 0) 1f else (it / total.toFloat()).coerceIn(0f, 1f)) }
      check(size(temporary) == total) { "缓存校验失败" }
      if (target.root.exists()) check(target.root.delete()) { "无法准备目标目录" }
      check(temporary.renameTo(target.root)) { "无法完成迁移" }
    } catch (e: Throwable) {
      temporary.deleteRecursively()
      throw e
    }
  }
}

internal fun size(directory: File): Long = if (!directory.exists()) 0L else directory.walkTopDown().filter(File::isFile).sumOf(File::length)

private fun free(path: File): Long {
  val existing = generateSequence(path) { it.parentFile }.firstOrNull(File::exists) ?: return 0L
  return runCatching { StatFs(existing.absolutePath).availableBytes }.getOrDefault(0L)
}

internal fun copyTree(source: File, target: File, onCopied: (Long) -> Unit) {
  if (!source.exists()) return
  var copied = 0L
  var reported = 0L
  val buffer = ByteArray(64 * 1024)
  source.walkTopDown().forEach { file ->
    val copy = File(target, file.relativeTo(source).path)
    if (file.isDirectory) check(copy.isDirectory || copy.mkdirs()) { "无法创建迁移目录" }
    else {
      file.inputStream().use { input -> copy.outputStream().use { output ->
        while (true) {
          val count = input.read(buffer)
          if (count < 0) break
          output.write(buffer, 0, count)
          copied += count
          if (copied - reported >= REPORT_BYTES) {
            reported = copied
            onCopied(copied)
          }
        }
      } }
      copy.setLastModified(file.lastModified())
    }
  }
  onCopied(copied)
}
