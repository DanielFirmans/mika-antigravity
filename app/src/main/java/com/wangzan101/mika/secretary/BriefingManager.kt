package com.wangzan101.mika.secretary

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import com.wangzan101.mika.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Generates zero-quota Morning & Evening Secretary Briefings from Android Calendar (if permitted),
 * Obsidian unchecked tasks, and focus mode context; schedules daily notifications safely via
 * `AlarmManager.setAndAllowWhileIdle`; and supports optional AI polishing on tap.
 */
class BriefingManager(private val app: MikaApp) {
    val settings = BriefingSettings(File(app.filesDir, "settings"))

    fun scheduleAll() {
        val cfg = settings.current()
        scheduleOne(KIND_MORNING, cfg.morningEnabled, cfg.morningHour, cfg.morningMinute, REQ_MORNING)
        scheduleOne(KIND_EVENING, cfg.eveningEnabled, cfg.eveningHour, cfg.eveningMinute, REQ_EVENING)
    }

    private fun scheduleOne(kind: String, enabled: Boolean, hour: Int, minute: Int, reqCode: Int) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(app, BriefingAlarmReceiver::class.java).apply {
            putExtra(EXTRA_KIND, kind)
        }
        val pi = PendingIntent.getBroadcast(
            app,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!enabled) {
            am.cancel(pi)
            return
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    suspend fun generateBriefing(kind: String = KIND_AUTO, polishWithAi: Boolean = false): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val resolvedKind = if (kind == KIND_AUTO) {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                if (hour < 15) KIND_MORNING else KIND_EVENING
            } else kind

            val todayStr = ObsidianMarkdown.formatDate(System.currentTimeMillis())
            val title = if (resolvedKind == KIND_MORNING) {
                tr(R.string.briefing_morning_title, todayStr)
            } else {
                tr(R.string.briefing_evening_title, todayStr)
            }

            val events = readTodayCalendarEvents()
            val todos = runCatching { app.obsidian.readUncheckedTasks(12) }.getOrDefault(emptyList())
            val focus = app.focusProfiles.active()

            val rawBody = buildString {
                if (focus != null) {
                    append(tr(R.string.briefing_focus_line, focus.name)).append("\n\n")
                }
                append(tr(R.string.briefing_calendar_heading)).append('\n')
                if (events.isEmpty()) {
                    append("- ").append(tr(R.string.briefing_calendar_none)).append('\n')
                } else {
                    events.forEach { append("- ").append(it).append('\n') }
                }
                append('\n')
                append(tr(R.string.briefing_tasks_heading)).append('\n')
                if (todos.isEmpty()) {
                    append("- ").append(tr(R.string.briefing_tasks_none)).append('\n')
                } else {
                    todos.forEach { append("- ").append(it).append('\n') }
                }
            }.trim()

            val finalBody = if (polishWithAi) {
                polishBriefing(title, rawBody) ?: rawBody
            } else rawBody

            settings.saveLastBriefing(title, finalBody)
            title to finalBody
        }

    fun postNotification(title: String, body: String) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) {
            return
        }
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                app.getString(R.string.briefing_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(channel)
        }
        val openIntent = Intent(app, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_BRIEFING, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            app, 4210, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val preview = body.lineSequence().take(4).joinToString("\n")
        val notif = Notification.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    private suspend fun polishBriefing(title: String, raw: String): String? = runCatching {
        val model = ProviderStore.get(app).modelFor(ModelRole.Main) ?: return@runCatching null
        val sys = "You are a warm, concise personal secretary. Rewrite this daily briefing clearly in clean bullet points without inventing facts."
        val reply = model.complete(sys, listOf(Message(Role.User, listOf(Part.Text("$title\n\n$raw")), Author.User)), emptyList())
        reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }.trim().ifBlank { null }
    }.getOrNull()

    private fun readTodayCalendarEvents(): List<String> {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val out = ArrayList<String>()
        val startCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        val endCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }
        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        android.content.ContentUris.appendId(uriBuilder, startCal.timeInMillis)
        android.content.ContentUris.appendId(uriBuilder, endCal.timeInMillis)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        runCatching {
            app.contentResolver.query(
                uriBuilder.build(),
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext() && out.size < 10) {
                    val eventTitle = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    val begin = cursor.getLong(1)
                    val allDay = cursor.getInt(2) == 1
                    val prefix = if (allDay) tr(R.string.briefing_all_day) else timeFmt.format(Date(begin))
                    out += "$prefix — $eventTitle"
                }
            }
        }
        return out
    }

    companion object {
        const val KIND_MORNING = "morning"
        const val KIND_EVENING = "evening"
        const val KIND_AUTO = "auto"
        const val EXTRA_KIND = "briefing_kind"
        private const val REQ_MORNING = 4211
        private const val REQ_EVENING = 4212
        private const val CHANNEL_ID = "mika_briefings"
        private const val NOTIF_ID = 4210
    }
}
