package com.wangzan101.mika.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.reminders.ui.ReminderAlarmActivity
import com.wangzan101.mika.ui.MainActivity

/**
 * Posts standard reminder push notifications or persistent full-screen ("bandel") lock-screen alarms.
 */
object ReminderNotifier {
    private const val CHANNEL_STANDARD = "mika_reminders_v1"
    private const val CHANNEL_ALARM = "mika_reminders_alarm_v1"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_STANDARD) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STANDARD,
                    tr(R.string.reminders_channel_standard),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = tr(R.string.reminders_channel_standard_desc)
                    enableVibration(true)
                },
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALARM) == null) {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALARM,
                    tr(R.string.reminders_channel_alarm),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = tr(R.string.reminders_channel_alarm_desc)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                    enableVibration(true)
                    setSound(alarmUri, attrs)
                },
            )
        }
    }

    fun dispatch(context: Context, item: ReminderItem) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val idHash = notificationId(item.id)

        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_REMINDERS, true)
        val openPi = PendingIntent.getActivity(
            context,
            idHash + 1,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val completePi = PendingIntent.getBroadcast(
            context,
            idHash + 2,
            Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderManager.ACTION_COMPLETE
                putExtra(ReminderManager.EXTRA_REMINDER_ID, item.id)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val snoozePi = PendingIntent.getBroadcast(
            context,
            idHash + 3,
            Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderManager.ACTION_SNOOZE
                putExtra(ReminderManager.EXTRA_REMINDER_ID, item.id)
                putExtra(ReminderManager.EXTRA_SNOOZE_MINUTES, 10)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val body = item.note.ifBlank { tr(R.string.reminders_notif_default_body) }

        if (item.priority == ReminderPriority.FullScreenAlarm) {
            val alarmIntent = ReminderAlarmActivity.intent(context, item.id, item.title, item.note)
            val fullScreenPi = PendingIntent.getActivity(
                context,
                idHash + 4,
                alarmIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (nm.areNotificationsEnabled()) {
                val builder = Notification.Builder(context, CHANNEL_ALARM)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(item.title)
                    .setContentText(body)
                    .setStyle(Notification.BigTextStyle().bigText(body))
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setContentIntent(fullScreenPi)
                    .setFullScreenIntent(fullScreenPi, true)
                    .addAction(Notification.Action.Builder(null, tr(R.string.reminders_action_done), completePi).build())
                    .addAction(Notification.Action.Builder(null, tr(R.string.reminders_action_snooze), snoozePi).build())
                runCatching { nm.notify(idHash, builder.build()) }
            }
            // Fallback launch for unlocked screen states where system prefers direct activity presentation.
            runCatching { context.startActivity(alarmIntent) }
        } else {
            if (!nm.areNotificationsEnabled()) return
            val builder = Notification.Builder(context, CHANNEL_STANDARD)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(item.title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .addAction(Notification.Action.Builder(null, tr(R.string.reminders_action_done), completePi).build())
                .addAction(Notification.Action.Builder(null, tr(R.string.reminders_action_snooze), snoozePi).build())
            runCatching { nm.notify(idHash, builder.build()) }
        }
    }

    fun cancel(context: Context, id: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(id))
    }

    private fun notificationId(id: String): Int = 0x5200_0000 xor (id.hashCode() and 0x00FF_FFFF)
}
