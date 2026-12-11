package com.wangzan101.mika.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.reminders.ReminderPriority
import com.wangzan101.mika.ui.MainActivity
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * Adaptive Home Screen Widget displaying upcoming Reminders/Alarms alongside today's Habit completion ratio.
 */
class AgendaHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pal = WidgetThemeHelper.palette(context)
        val app = context.applicationContext as? MikaApp
        val todayKey = LocalDate.now().toString()
        val habits = app?.habits?.store?.current()?.habits.orEmpty()
        val doneHabits = habits.count { todayKey in it.completedDays }

        val upcoming = app?.reminders?.store?.list().orEmpty()
            .filter { it.enabled && !it.completed }
            .sortedBy { it.triggerAtMs }
            .take(3)

        val tf = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
        val openRemindersPi = PendingIntent.getActivity(
            context,
            401,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_REMINDERS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openHabitsPi = PendingIntent.getActivity(
            context,
            402,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_HABITS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rowIds = intArrayOf(R.id.w_ag_row_1, R.id.w_ag_row_2, R.id.w_ag_row_3)

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_mika_agenda)
            views.setInt(R.id.w_ag_root, "setBackgroundResource", pal.bgRes)
            views.setInt(R.id.w_ag_habit_badge, "setBackgroundResource", pal.pillRes)

            views.setTextColor(R.id.w_ag_title, pal.ink2)
            views.setTextColor(R.id.w_ag_habit_badge, if (habits.isNotEmpty() && doneHabits == habits.size) pal.ok else pal.accent)
            views.setTextColor(R.id.w_ag_empty, pal.ink2)
            views.setTextViewText(
                R.id.w_ag_habit_badge,
                context.getString(R.string.widget_agenda_habit_badge, doneHabits, habits.size),
            )

            views.setOnClickPendingIntent(R.id.w_ag_title, openRemindersPi)
            views.setOnClickPendingIntent(R.id.w_ag_list, openRemindersPi)
            views.setOnClickPendingIntent(R.id.w_ag_habit_badge, openHabitsPi)

            if (upcoming.isEmpty()) {
                views.setViewVisibility(R.id.w_ag_empty, View.VISIBLE)
                rowIds.forEach { views.setViewVisibility(it, View.GONE) }
            } else {
                views.setViewVisibility(R.id.w_ag_empty, View.GONE)
                for (i in rowIds.indices) {
                    val rid = rowIds[i]
                    val item = upcoming.getOrNull(i)
                    if (item == null) {
                        views.setViewVisibility(rid, View.GONE)
                    } else {
                        val badge = if (item.priority == ReminderPriority.FullScreenAlarm) "!" else "•"
                        val timeStr = tf.format(Date(item.triggerAtMs))
                        views.setViewVisibility(rid, View.VISIBLE)
                        views.setInt(rid, "setBackgroundResource", pal.pillRes)
                        views.setTextColor(rid, if (item.priority == ReminderPriority.FullScreenAlarm) pal.warn else pal.ink)
                        views.setTextViewText(rid, "$badge $timeStr — ${item.title}")
                    }
                }
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
