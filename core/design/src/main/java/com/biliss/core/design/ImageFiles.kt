package com.biliss.core.design

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import com.biliss.core.bili.BiliHttpClient
import com.biliss.core.bili.UrlPolicy

internal fun download(url: String): ByteArray {
  // 去掉服务端缩放后缀，取上传时的原图。
  val original = UrlPolicy.normalizeImageUrl(url)?.let { if ("hdslb.com/" in it) it.substringBefore('@') else it } ?: error("图片地址无效")
  return BiliHttpClient.getPublic(original).use { response ->
    check(response.isSuccessful) { "图片下载失败" }
    response.body?.bytes() ?: error("图片下载失败")
  }
}

/** 直接写入原始字节，不重新压缩。返回给用户看的结果说明。 */
internal fun saveOriginal(context: Context, url: String): String {
  val bytes = download(url)
  val extension = url.substringBefore('@').substringBefore('?').substringAfterLast('.', "jpg").takeIf { it.length in 3..4 } ?: "jpg"
  val name = "BiliOne_${System.currentTimeMillis()}.$extension"
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, name)
      put(MediaStore.Images.Media.MIME_TYPE, if (extension == "jpg") "image/jpeg" else "image/$extension")
      put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BiliOne")
    }
    val target = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("无法写入相册")
    context.contentResolver.openOutputStream(target)?.use { it.write(bytes) } ?: error("无法写入相册")
    return "已保存到相册"
  }
  // 旧系统写公共相册需要存储权限，改存应用目录，免去授权。
  val folder = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
  val file = File(folder, name).apply { writeBytes(bytes) }
  return "已保存到 ${file.absolutePath}"
}
