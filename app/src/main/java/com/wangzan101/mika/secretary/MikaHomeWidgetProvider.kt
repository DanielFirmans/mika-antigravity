package com.wangzan101.mika.secretary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.MainActivity

/** 4x1 Home Screen quick-action widget: Ask Mika, Quick Capture, Meeting Recorder, and Briefing. */
class MikaHomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_mika_home)
            views.setOnClickPendingIntent(R.id.widget_btn_ask, pendingAction(context, 4301, MainActivity.EXTRA_QUICK_ASK))
            views.setOnClickPendingIntent(R.id.widget_btn_capture, pendingAction(context, 4302, MainActivity.EXTRA_QUICK_CAPTURE))
            views.setOnClickPendingIntent(R.id.widget_btn_meeting, pendingAction(context, 4303, MainActivity.EXTRA_OPEN_MEETING))
            views.setOnClickPendingIntent(R.id.widget_btn_briefing, pendingAction(context, 4304, MainActivity.EXTRA_OPEN_BRIEFING))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun pendingAction(context: Context, requestCode: Int, extraKey: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(extraKey, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
