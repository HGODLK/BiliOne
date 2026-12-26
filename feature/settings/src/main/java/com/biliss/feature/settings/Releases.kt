package com.biliss.feature.settings

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import org.json.JSONArray
import org.json.JSONObject

/** 发布用的 GitHub 仓库，写成“用户名/仓库名”。仓库还没建，留空时不自动检查，“关于”里也不显示。 */
private const val UpdateRepository = ""

private const val UpdateGateway = "https://bili.shuyunrainbow.cn"

internal val UpdatesEnabled
  get() = UpdateRepository.isNotBlank()
internal const val ReleasePage = "https://github.com/$UpdateRepository/releases"

/** 三段数字，后面可以带代号；比大小只看数字。 */
internal data class AppVersion(val major: Int, val minor: Int, val patch: Int, val name: String = "") : Comparable<AppVersion> {
  val core: String
    get() = "$major.$minor.$patch"
  val label: String
    get() = if (name.isBlank()) core else "$core-$name"

  override fun compareTo(other: AppVersion) = compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

  companion object {
    private val Pattern = Regex("v?(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})(?:-(.+))?")

    fun parse(text: String): AppVersion? = Pattern.matchEntire(text.trim())?.groupValues?.let { AppVersion(it[1].toInt(), it[2].toInt(), it[3].toInt(), it[4]) }
  }
}

internal data class Release(val version: AppVersion, val url: String, val note: String) {
  /** 经过自己的下载网关，保留原链接里的编码。 */
  val gatewayUrl: String
    get() = "$UpdateGateway/$url"
}

/** 全部翻完才算数，免得只看到一半就说没有更新。 */
internal fun latestRelease(fetch: (Int) -> String = ::fetchReleases, repository: String = UpdateRepository): Release? {
  var best: Release? = null
  var page = 1
  do {
    val list = JSONArray(fetch(page++))
    for (index in 0 until list.length()) {
      val found = list.optJSONObject(index)?.let { parseRelease(it, repository) } ?: continue
      if (best == null || found.version > best.version) best = found
    }
  } while (list.length() == 100)
  return best
}

/** 只认官方仓库里、名字和版本对得上的正式安装包，例如 `BiliOne-v0.7.0.apk`。 */
internal fun parseRelease(value: JSONObject, repository: String): Release? {
  if (value.optBoolean("draft", true)) return null
  val tag = value.optString("tag_name")
  val version = AppVersion.parse(tag) ?: return null
  val assets = value.optJSONArray("assets") ?: return null
  for (index in 0 until assets.length()) {
    val asset = assets.optJSONObject(index) ?: continue
    val file = asset.optString("name").removePrefix("BiliOne-").removePrefix("v")
    val url = asset.optString("browser_download_url")
    val plain = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
    if (asset.optString("state") != "uploaded" || asset.optLong("size") <= 0L || "debug" in file) continue
    if (!plain.startsWith("https://github.com/$repository/releases/download/$tag/")) continue
    if (file != "${version.core}.apk" && !(file.startsWith("${version.core}-") && file.endsWith(".apk"))) continue
    val name = version.name.ifBlank { file.removePrefix(version.core).removeSuffix(".apk").trim('-') }
    return Release(version.copy(name = name), url, value.optString("body").trim())
  }
  return null
}

private fun fetchReleases(page: Int): String {
  val connection = URL("$UpdateGateway/api/update?page=$page").openConnection() as HttpURLConnection
  try {
    connection.connectTimeout = 10_000
    connection.readTimeout = 15_000
    connection.setRequestProperty("Accept", "application/json")
    check(connection.responseCode == 200) { "更新检查失败" }
    return connection.inputStream.bufferedReader().use { it.readText() }
  } finally {
    connection.disconnect()
  }
}
