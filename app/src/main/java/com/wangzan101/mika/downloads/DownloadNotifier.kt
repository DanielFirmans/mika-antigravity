package com.wangzan101.mika.downloads

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.MainActivity

internal object DownloadNotifier {
    private const val CHANNEL_ID = "mika_downloads"
    private const val NOTIF_BASE = 7400

    fun notifyCompleted(context: Context, item: DownloadItem) {
        post(
            context = context,
            notifId = NOTIF_BASE + (item.id.hashCode() and 0x3FF),
            title = tr(R.string.downloads_notif_complete_title),
            text = "${item.fileName} -> ${item.folderLabel}",
        )
    }

    fun notifyFailed(context: Context, item: DownloadItem) {
        post(
            context = context,
            notifId = NOTIF_BASE + (item.id.hashCode() and 0x3FF),
            title = tr(R.string.downloads_notif_failed_title),
            text = "${item.fileName}: ${item.error ?: "Error"}",
        )
    }

    private fun post(context: Context, notifId: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    tr(R.string.downloads_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            4310,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(notifId, notification)
    }
}
