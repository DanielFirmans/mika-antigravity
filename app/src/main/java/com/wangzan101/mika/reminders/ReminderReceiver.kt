package com.wangzan101.mika.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wangzan101.mika.MikaApp

/** Handles exact alarm delivery plus notification Done/Snooze actions at zero AI quota. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? MikaApp ?: return
        val id = intent.getStringExtra(ReminderManager.EXTRA_REMINDER_ID) ?: return
        when (intent.action) {
            ReminderManager.ACTION_FIRE -> app.reminders.handleFired(id)
            ReminderManager.ACTION_COMPLETE -> app.reminders.markCompleted(id)
            ReminderManager.ACTION_SNOOZE -> {
                val minutes = intent.getIntExtra(ReminderManager.EXTRA_SNOOZE_MINUTES, 10)
                app.reminders.snooze(id, minutes)
            }
        }
    }
}
