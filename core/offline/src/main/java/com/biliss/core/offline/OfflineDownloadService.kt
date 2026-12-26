package com.biliss.core.offline

import android.app.Notification
import android.app.PendingIntent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import androidx.media3.exoplayer.scheduler.Scheduler

private const val CHANNEL = "offline_downloads"

/** 让下载在后台继续，并在网络恢复后由系统拉起。 */
@OptIn(UnstableApi::class)
class OfflineDownloadService : DownloadService(41_201, DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL, CHANNEL, R.string.offline_channel, R.string.offline_channel_description) {
  private val notifications by lazy { DownloadNotificationHelper(this, CHANNEL) }

  override fun getDownloadManager(): DownloadManager = OfflineManager.get(this).downloads

  override fun getScheduler(): Scheduler = PlatformScheduler(this, 41_202)

  override fun getForegroundNotification(downloads: List<Download>, notMetRequirements: Int): Notification {
    val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
      PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    return notifications.buildProgressNotification(this, R.drawable.ic_offline, open, null, downloads, notMetRequirements)
  }
}
