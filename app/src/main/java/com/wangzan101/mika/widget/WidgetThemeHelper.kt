package com.wangzan101.mika.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.ThemeMode

data class WidgetPalette(
    @DrawableRes val bgRes: Int,
    @DrawableRes val pillRes: Int,
    @ColorInt val ink: Int,
    @ColorInt val ink2: Int,
    @ColorInt val accent: Int = 0xFF0A7CFF.toInt(),
    @ColorInt val ok: Int = 0xFF1F9D55.toInt(),
    @ColorInt val warn: Int = 0xFFFF9F0A.toInt(),
    @ColorInt val bad: Int = 0xFFE5483D.toInt(),
)

/**
 * Resolves Mika's active [ThemeMode] (AMOLED, Dark, Light, or System) to matching widget
 * drawables and text/accent colors, and broadcasts updates cleanly without throwing when
 * no widgets are pinned.
 */
object WidgetThemeHelper {
    fun palette(context: Context): WidgetPalette {
        val mode = FeatureFlags.get(context).themeMode()
        val sysNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return when (mode) {
            ThemeMode.Amoled -> WidgetPalette(
                bgRes = R.drawable.widget_bg_amoled,
                pillRes = R.drawable.widget_pill_amoled,
                ink = 0xFFF2F2F4.toInt(),
                ink2 = 0xFFA4A5AD.toInt(),
            )
            ThemeMode.Dark -> WidgetPalette(
                bgRes = R.drawable.widget_bg_dark,
                pillRes = R.drawable.widget_pill_dark,
                ink = 0xFFF2F2F4.toInt(),
                ink2 = 0xFFA4A5AD.toInt(),
            )
            ThemeMode.Light -> WidgetPalette(
                bgRes = R.drawable.widget_bg_light,
                pillRes = R.drawable.widget_pill_light,
                ink = 0xFF1C1C1E.toInt(),
                ink2 = 0xFF5F6068.toInt(),
            )
            ThemeMode.System -> if (sysNight) {
                WidgetPalette(
                    bgRes = R.drawable.widget_bg_dark,
                    pillRes = R.drawable.widget_pill_dark,
                    ink = 0xFFF2F2F4.toInt(),
                    ink2 = 0xFFA4A5AD.toInt(),
                )
            } else {
                WidgetPalette(
                    bgRes = R.drawable.widget_bg_light,
                    pillRes = R.drawable.widget_pill_light,
                    ink = 0xFF1C1C1E.toInt(),
                    ink2 = 0xFF5F6068.toInt(),
                )
            }
        }
    }

    fun refreshFinanceWidgets(context: Context) {
        triggerUpdate(context, FinanceHomeWidgetProvider::class.java)
    }

    fun refreshFocusHabitWidgets(context: Context) {
        triggerUpdate(context, FocusHabitWidgetProvider::class.java)
    }

    fun refreshAgendaWidgets(context: Context) {
        triggerUpdate(context, AgendaHomeWidgetProvider::class.java)
    }

    fun refreshAllWidgets(context: Context) {
        refreshFinanceWidgets(context)
        refreshFocusHabitWidgets(context)
        refreshAgendaWidgets(context)
    }

    private fun triggerUpdate(context: Context, providerClass: Class<*>) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, providerClass))
            if (ids.isEmpty()) return
            val intent = Intent(context, providerClass).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
