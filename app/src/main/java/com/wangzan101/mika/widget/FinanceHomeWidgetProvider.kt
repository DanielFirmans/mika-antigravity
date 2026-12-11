package com.wangzan101.mika.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.ui.MainActivity
import java.util.Calendar

/**
 * Adaptive Home Screen Widget displaying Left-to-Spend, Cash Balance, Monthly Spend,
 * and an instant privacy eye toggle.
 */
class FinanceHomeWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_HIDE_BALANCE) {
            val app = context.applicationContext as? MikaApp ?: return
            app.finance.store.setHideBalances(!app.finance.state.value.hideBalances)
            WidgetThemeHelper.refreshFinanceWidgets(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pal = WidgetThemeHelper.palette(context)
        val app = context.applicationContext as? MikaApp
        val st = app?.finance?.state?.value
        val ov = app?.finance?.let { fin ->
            val cal = Calendar.getInstance()
            fin.computeOverview(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }

        val hide = st?.hideBalances == true
        val leftStr: String
        val cashStr: String
        val spentStr: String
        val leftPositive: Boolean
        if (ov != null) {
            leftPositive = ov.leftToSpendBase >= 0.0
            fun fmt(v: Double): String = if (ov.baseCurrency == "IDR") {
                "Rp ${CurrencyCatalog.formatCompactIdr(v)}"
            } else {
                CurrencyCatalog.format(v, ov.baseCurrency)
            }
            leftStr = if (hide) "••••" else fmt(ov.leftToSpendBase)
            cashStr = context.getString(R.string.widget_finance_cash_fmt, if (hide) "••••" else fmt(ov.totalCashBalanceBase))
            spentStr = context.getString(R.string.widget_finance_spent_fmt, if (hide) "••••" else fmt(ov.spentThisMonthBase))
        } else {
            leftPositive = true
            leftStr = if (hide) "••••" else "Rp 0"
            cashStr = context.getString(R.string.widget_finance_cash_fmt, "0")
            spentStr = context.getString(R.string.widget_finance_spent_fmt, "0")
        }

        val openFinancePi = PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_FINANCE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleHidePi = PendingIntent.getBroadcast(
            context,
            102,
            Intent(context, FinanceHomeWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_HIDE_BALANCE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_mika_finance)
            views.setInt(R.id.w_fin_root, "setBackgroundResource", pal.bgRes)
            views.setInt(R.id.w_fin_eye_btn, "setBackgroundResource", pal.pillRes)
            views.setInt(R.id.w_fin_cash, "setBackgroundResource", pal.pillRes)
            views.setInt(R.id.w_fin_spent, "setBackgroundResource", pal.pillRes)

            views.setTextColor(R.id.w_fin_title, pal.ink2)
            views.setTextColor(R.id.w_fin_left_label, pal.ink2)
            views.setTextColor(R.id.w_fin_balance, if (leftPositive) pal.ink else pal.bad)
            views.setTextColor(R.id.w_fin_eye_btn, pal.ink)
            views.setTextColor(R.id.w_fin_cash, pal.ink)
            views.setTextColor(R.id.w_fin_spent, pal.ink)

            views.setTextViewText(R.id.w_fin_balance, leftStr)
            views.setTextViewText(R.id.w_fin_cash, cashStr)
            views.setTextViewText(R.id.w_fin_spent, spentStr)
            views.setTextViewText(
                R.id.w_fin_eye_btn,
                context.getString(if (hide) R.string.widget_finance_show else R.string.widget_finance_hide),
            )

            views.setOnClickPendingIntent(R.id.w_fin_main_container, openFinancePi)
            views.setOnClickPendingIntent(R.id.w_fin_eye_btn, toggleHidePi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        const val ACTION_TOGGLE_HIDE_BALANCE = "com.wangzan101.mika.widget.ACTION_TOGGLE_HIDE_BALANCE"
    }
}
