package com.wangzan101.mika.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.deepwork.DeepWorkPhase
import com.wangzan101.mika.habits.HabitStore
import com.wangzan101.mika.ui.MainActivity
import java.time.LocalDate
import java.util.Locale

/**
 * Adaptive Home Screen Widget combining 1-tap Deep Work Pomodoro toggle and today's top Habits.
 */
class FocusHabitWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? MikaApp ?: return
        when (intent.action) {
            ACTION_TOGGLE_FOCUS -> {
                app.deepWork.toggleQuickFocus()
                WidgetThemeHelper.refreshFocusHabitWidgets(context)
            }
            ACTION_CHECK_HABIT -> {
                val habitId = intent.getStringExtra(EXTRA_HABIT_ID).orEmpty()
                if (habitId.isNotEmpty()) {
                    val today = LocalDate.now()
                    val todayKey = today.toString()
                    val target = app.habits.store.current().habits.firstOrNull { it.id == habitId }
                    if (target != null) {
                        app.habits.store.setCheckin(habitId, today, done = todayKey !in target.completedDays)
                        WidgetThemeHelper.refreshFocusHabitWidgets(context)
                        WidgetThemeHelper.refreshAgendaWidgets(context)
                    }
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pal = WidgetThemeHelper.palette(context)
        val app = context.applicationContext as? MikaApp
        val lv = app?.deepWork?.live?.value
        val today = LocalDate.now()
        val todayKey = today.toString()
        val habits = app?.habits?.store?.current()?.habits.orEmpty().take(3)

        val mins = (lv?.remainingSeconds ?: 25 * 60) / 60
        val secs = (lv?.remainingSeconds ?: 25 * 60) % 60
        val phaseLabel = when {
            lv == null -> context.getString(R.string.widget_focus_ready)
            lv.running && lv.phase == DeepWorkPhase.Break -> context.getString(R.string.widget_focus_break)
            lv.running -> context.getString(R.string.widget_focus_running)
            else -> context.getString(R.string.widget_focus_ready)
        }
        val timerText = String.format(Locale.US, "%02d:%02d • %s", mins, secs, phaseLabel)
        val btnText = context.getString(if (lv?.running == true) R.string.widget_focus_pause else R.string.widget_focus_start)

        val openFocusPi = PendingIntent.getActivity(
            context,
            201,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_DEEP_WORK, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openHabitsPi = PendingIntent.getActivity(
            context,
            202,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_HABITS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleFocusPi = PendingIntent.getBroadcast(
            context,
            203,
            Intent(context, FocusHabitWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_FOCUS
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rowIds = intArrayOf(R.id.w_fh_habit_1, R.id.w_fh_habit_2, R.id.w_fh_habit_3)

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_mika_focus_habit)
            views.setInt(R.id.w_fh_root, "setBackgroundResource", pal.bgRes)
            views.setInt(R.id.w_fh_focus_btn, "setBackgroundResource", pal.pillRes)

            views.setTextColor(R.id.w_fh_focus_title, pal.ink2)
            views.setTextColor(R.id.w_fh_focus_timer, pal.ink)
            views.setTextColor(R.id.w_fh_focus_btn, if (lv?.running == true) pal.warn else pal.accent)
            views.setTextColor(R.id.w_fh_habit_empty, pal.ink2)

            views.setTextViewText(R.id.w_fh_focus_timer, timerText)
            views.setTextViewText(R.id.w_fh_focus_btn, btnText)

            views.setOnClickPendingIntent(R.id.w_fh_open_focus, openFocusPi)
            views.setOnClickPendingIntent(R.id.w_fh_focus_btn, toggleFocusPi)
            views.setOnClickPendingIntent(R.id.w_fh_habit_empty, openHabitsPi)

            if (habits.isEmpty()) {
                views.setViewVisibility(R.id.w_fh_habit_empty, View.VISIBLE)
                rowIds.forEach { views.setViewVisibility(it, View.GONE) }
            } else {
                views.setViewVisibility(R.id.w_fh_habit_empty, View.GONE)
                for (i in rowIds.indices) {
                    val rid = rowIds[i]
                    val item = habits.getOrNull(i)
                    if (item == null) {
                        views.setViewVisibility(rid, View.GONE)
                    } else {
                        val done = todayKey in item.completedDays
                        val streak = HabitStore.streakOf(item, today)
                        val mark = if (done) "✓" else "○"
                        views.setViewVisibility(rid, View.VISIBLE)
                        views.setInt(rid, "setBackgroundResource", pal.pillRes)
                        views.setTextColor(rid, if (done) pal.ok else pal.ink)
                        views.setTextViewText(rid, "$mark ${item.name} (${streak}d)")
                        val checkPi = PendingIntent.getBroadcast(
                            context,
                            300 + i,
                            Intent(context, FocusHabitWidgetProvider::class.java).apply {
                                action = ACTION_CHECK_HABIT
                                data = Uri.parse("mika://widget/habit/${item.id}")
                                putExtra(EXTRA_HABIT_ID, item.id)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                        views.setOnClickPendingIntent(rid, checkPi)
                    }
                }
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        const val ACTION_TOGGLE_FOCUS = "com.wangzan101.mika.widget.ACTION_TOGGLE_FOCUS"
        const val ACTION_CHECK_HABIT = "com.wangzan101.mika.widget.ACTION_CHECK_HABIT"
        const val EXTRA_HABIT_ID = "habit_id"
    }
}
