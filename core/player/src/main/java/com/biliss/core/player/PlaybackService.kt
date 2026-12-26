package com.biliss.core.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** 把当前播放来源发布到系统媒体控件，自身从不创建播放器。 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
  private var session: MediaSession? = null
  private var bound: SessionSource? = null
  private val listener =
    object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) {
        if (
          events.containsAny(
            Player.EVENT_IS_PLAYING_CHANGED,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
          )
        ) showNotification()
      }
    }

  override fun onCreate() {
    super.onCreate()
    setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)
    createChannel()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    bind()
    when (intent?.action) {
      ACTION_TOGGLE -> bound?.player?.let { if (it.isPlaying) it.pause() else it.play() }
    }
    showNotification()
    if (bound == null) stopSelf()
    return super.onStartCommand(intent, flags, startId)
  }

  override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) =
    showNotification()

  override fun onTaskRemoved(rootIntent: Intent?) {
    bound?.onTaskRemoved?.invoke()
    pauseAllPlayersAndStopSelf()
  }

  override fun onDestroy() {
    bound?.player?.removeListener(listener)
    bound = null
    session?.release()
    session = null
    super.onDestroy()
  }

  private fun bind() {
    val next = PlaybackSession.source ?: return
    if (bound === next) return
    bound?.player?.removeListener(listener)
    val current = session
    if (current == null) {
      session =
        MediaSession.Builder(this, next.player).apply { launchIntent()?.let(::setSessionActivity) }.build()
    } else current.player = next.player
    next.player.addListener(listener)
    bound = next
  }

  private fun launchIntent(): PendingIntent? =
    packageManager.getLaunchIntentForPackage(packageName)?.let {
      it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
      PendingIntent.getActivity(this, 0, it, PENDING_FLAGS)
    }

  /** startForegroundService 之后必须尽快进入前台，没有会话时也要先挂一条通知再退出。 */
  private fun showNotification() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } else startForeground(NOTIFICATION_ID, notification)
  }

  private fun buildNotification(): Notification {
    val source = bound
    val metadata = source?.player?.mediaMetadata
    val playing = source?.player?.isPlaying == true
    @Suppress("DEPRECATION")
    val builder =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
      else Notification.Builder(this)
    builder
      .setSmallIcon(R.drawable.ic_notice)
      .setContentTitle(metadata?.title ?: applicationInfo.loadLabel(packageManager))
      .setContentText(metadata?.artist ?: source?.fallbackArtist)
      .setContentIntent(launchIntent())
      .setCategory(Notification.CATEGORY_TRANSPORT)
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setOnlyAlertOnce(true)
      .setOngoing(playing)
      .setShowWhen(false)
    if (playing) builder.action(android.R.drawable.ic_media_pause, "暂停", ACTION_TOGGLE)
    else builder.action(R.drawable.ic_notice, "播放", ACTION_TOGGLE)
    session?.let {
      builder.setStyle(Notification.MediaStyle().setMediaSession(it.platformToken).setShowActionsInCompactView(0))
    }
    return builder.build()
  }

  @Suppress("DEPRECATION")
  private fun Notification.Builder.action(icon: Int, title: String, action: String) {
    val intent = Intent(this@PlaybackService, PlaybackService::class.java).setAction(action)
    val pending = PendingIntent.getService(this@PlaybackService, action.hashCode(), intent, PENDING_FLAGS)
    addAction(Notification.Action.Builder(icon, title, pending).build())
  }

  private fun createChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val channel =
      NotificationChannel(CHANNEL_ID, "媒体播放", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "显示当前视频与系统播放控件"
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
      }
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }

  private companion object {
    const val NOTIFICATION_ID = 2333
    const val CHANNEL_ID = "biliss_playback"
    const val ACTION_TOGGLE = "com.biliss.action.TOGGLE"
    const val PENDING_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
  }
}
