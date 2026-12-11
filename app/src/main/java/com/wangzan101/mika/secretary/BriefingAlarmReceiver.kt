package com.wangzan101.mika.secretary

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.launch

/** Fires scheduled Morning/Evening zero-quota secretary briefings and reschedules the next day. */
class BriefingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? MikaApp ?: return
        val kind = intent.getStringExtra(BriefingManager.EXTRA_KIND) ?: BriefingManager.KIND_AUTO
        val pending = goAsync()
        app.appScope.launch {
            try {
                val (title, body) = app.briefings.generateBriefing(kind, polishWithAi = false)
                app.briefings.postNotification(title, body)
                app.briefings.scheduleAll()
            } finally {
                pending.finish()
            }
        }
    }
}
