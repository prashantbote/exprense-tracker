package com.example.expense_tracker_app.work

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.expense_tracker_app.LedgerApp
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.R
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.domain.roundRupees
import com.example.expense_tracker_app.domain.safeToSpend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Home screen widget: today's safe amount and a + button. */
class SafeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { refresh(context.applicationContext as LedgerApp) } finally { pending.finish() }
        }
    }

    companion object {
        suspend fun refresh(app: LedgerApp) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, SafeWidget::class.java))
            if (ids.isEmpty()) return
            val ledger = app.currentRepo()?.snapshot()?.takeIf { it.setting(SettingKeys.SETUP_DONE) != null }
            val left = ledger?.safeToSpend()?.leftToday
            val views = RemoteViews(app.packageName, R.layout.widget_safe)
            views.setTextViewText(R.id.widget_amount, left?.let(::roundRupees) ?: "Log in")
            views.setTextViewText(R.id.widget_label, if (left == null) "to see your money" else "Left to spend today")
            views.setOnClickPendingIntent(R.id.widget_root, open(app, 1, Intent.ACTION_MAIN))
            views.setOnClickPendingIntent(R.id.widget_add, open(app, 2, MainActivity.ACTION_ADD))
            manager.updateAppWidget(ids, views)
        }

        private fun open(context: Context, code: Int, action: String) = PendingIntent.getActivity(
            context, code, Intent(context, MainActivity::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
