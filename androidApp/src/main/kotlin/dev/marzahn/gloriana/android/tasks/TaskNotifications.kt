package dev.marzahn.gloriana.android.tasks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.marzahn.gloriana.android.MainActivity
import dev.marzahn.gloriana.android.R
import dev.marzahn.gloriana.ui.tasks.DrawnNotice
import dev.marzahn.gloriana.ui.tasks.NoticeTap
import kotlinx.serialization.json.Json

private const val CHANNEL_ID = "tasks"

internal const val TASK_NOTIFICATION_ID = 1

internal object NoticeTapExtra {
  private const val NAME = "notice_tap"

  fun put(intent: Intent, tap: NoticeTap): Intent = intent.putExtra(NAME, encoded(tap))

  fun of(intent: Intent): String? = intent.getStringExtra(NAME)

  fun encoded(tap: NoticeTap): String = Json.encodeToString(NoticeTap.serializer(), tap)

  fun decoded(extra: String?): NoticeTap? = extra?.let {
    try {
      Json.decodeFromString(NoticeTap.serializer(), it)
    } catch (_: IllegalArgumentException) {
      null
    }
  }

  fun atLaunch(extra: String?, restored: Boolean, fromHistory: Boolean): NoticeTap? =
    if (restored || fromHistory) null else decoded(extra)
}

internal class TaskNotifications(private val context: Context) {
  private val manager = context.getSystemService(NotificationManager::class.java)
  private val channelName = context.getString(R.string.task_channel_name)

  init {
    manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_LOW))
  }

  fun show(notice: DrawnNotice) {
    manager.notify(TASK_NOTIFICATION_ID, notification(notice))
  }

  fun notification(notice: DrawnNotice): Notification {
    val builder = Notification.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setShowWhen(false)
      .setContentTitle(notice.title)
      .setContentIntent(opening(notice.tap))
    notice.text?.let { builder.setContentText(it).setStyle(Notification.BigTextStyle().bigText(it)) }
    notice.progress?.let { builder.setProgress(it.of, it.done, false) }
    return builder.build()
  }

  private fun opening(tap: NoticeTap): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return PendingIntent.getActivity(
      context,
      0,
      NoticeTapExtra.put(intent, tap),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }
}
