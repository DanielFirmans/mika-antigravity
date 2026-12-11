package com.wangzan101.mika.reminders

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.ui.MainActivity
import java.io.File

/**
 * Coordinates persistent reminders, zero-quota exact/alarm-clock scheduling via [AlarmManager],
 * notifications, full-screen alarms, and OEM lock-screen/full-screen permission helpers.
 */
class ReminderManager(private val app: MikaApp) {
    val store = ReminderStore(File(app.filesDir, "reminders-v1.json"))

    fun create(
        title: String,
        note: String = "",
        triggerAtMs: Long,
        priority: ReminderPriority = ReminderPriority.Notification,
        repeat: ReminderRepeat = ReminderRepeat.Once,
    ): ReminderItem {
        val item = store.create(title, note, triggerAtMs, priority, repeat)
        scheduleOne(item)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return item
    }

    fun update(id: String, transform: (ReminderItem) -> ReminderItem): ReminderItem? {
        val updated = store.update(id, transform) ?: return null
        if (updated.enabled && !updated.completed) scheduleOne(updated) else cancelAlarm(id)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return updated
    }

    fun setEnabled(id: String, enabled: Boolean): ReminderItem? {
        val updated = store.setEnabled(id, enabled) ?: return null
        if (updated.enabled) scheduleOne(updated) else cancelAlarm(id)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return updated
    }

    fun markCompleted(id: String): ReminderItem? {
        ReminderNotifier.cancel(app, id)
        val updated = store.markCompleted(id) ?: return null
        if (updated.enabled && !updated.completed) scheduleOne(updated) else cancelAlarm(id)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return updated
    }

    fun snooze(id: String, minutes: Int = 10): ReminderItem? {
        ReminderNotifier.cancel(app, id)
        val updated = store.snooze(id, minutes) ?: return null
        scheduleOne(updated)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return updated
    }

    fun delete(id: String): Boolean {
        ReminderNotifier.cancel(app, id)
        cancelAlarm(id)
        val removed = store.delete(id)
        if (removed) com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        return removed
    }

    fun handleFired(id: String) {
        val (fired, next) = store.onTriggered(id) ?: return
        if (next != null) {
            scheduleOne(next)
        }
        ReminderNotifier.dispatch(app, fired)
    }

    fun triggerTestAlarm(title: String, note: String) {
        val preview = ReminderItem(
            id = "test-preview-alarm",
            title = title,
            note = note,
            triggerAtMs = System.currentTimeMillis(),
            priority = ReminderPriority.FullScreenAlarm,
        )
        ReminderNotifier.dispatch(app, preview)
    }

    fun rescheduleAll() {
        val now = System.currentTimeMillis()
        for (item in store.list()) {
            if (item.enabled && !item.completed) {
                val at = ReminderScheduleMath.nextOccurrenceAfter(item, now - 1)
                if (at != null) {
                    val synced = if (at != item.triggerAtMs) {
                        store.update(item.id) { it.copy(triggerAtMs = at) } ?: item
                    } else item
                    scheduleOne(synced)
                }
            } else {
                cancelAlarm(item.id)
            }
        }
    }

    private fun scheduleOne(item: ReminderItem) {
        if (!item.enabled || item.completed) {
            cancelAlarm(item.id)
            return
        }
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pending = firePendingIntent(app, item.id)
        am.cancel(pending)

        val now = System.currentTimeMillis()
        val at = ReminderScheduleMath.nextOccurrenceAfter(item, now - 1) ?: return
        val exact = canScheduleExactAlarms(app)

        runCatching {
            if (item.priority == ReminderPriority.FullScreenAlarm && exact) {
                val showIntent = PendingIntent.getActivity(
                    app,
                    item.id.hashCode(),
                    Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(MainActivity.EXTRA_OPEN_REMINDERS, true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent), pending)
            } else if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    private fun cancelAlarm(id: String) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(firePendingIntent(app, id))
    }

    companion object {
        internal const val ACTION_FIRE = "com.wangzan101.mika.reminders.ACTION_FIRE"
        internal const val ACTION_COMPLETE = "com.wangzan101.mika.reminders.ACTION_COMPLETE"
        internal const val ACTION_SNOOZE = "com.wangzan101.mika.reminders.ACTION_SNOOZE"
        internal const val EXTRA_REMINDER_ID = "reminder_id"
        internal const val EXTRA_SNOOZE_MINUTES = "snooze_minutes"

        fun firePendingIntent(context: Context, id: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                Intent(context, ReminderReceiver::class.java).apply {
                    action = ACTION_FIRE
                    putExtra(EXTRA_REMINDER_ID, id)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        fun canScheduleExactAlarms(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

        fun canUseFullScreenIntent(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true

        fun areNotificationsEnabled(context: Context): Boolean =
            context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false

        fun exactAlarmSettingsIntent(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            } else {
                appDetailsSettingsIntent(context)
            }

        fun fullScreenIntentSettingsIntent(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
            } else {
                appDetailsSettingsIntent(context)
            }

        fun appDetailsSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

        fun rearm(context: Context) {
            (context.applicationContext as? MikaApp)?.reminders?.rescheduleAll()
        }
    }
}
