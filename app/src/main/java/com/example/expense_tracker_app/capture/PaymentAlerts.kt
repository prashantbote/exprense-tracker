package com.example.expense_tracker_app.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.expense_tracker_app.LedgerApp
import com.example.expense_tracker_app.domain.NotificationParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Reads alerts from payment and bank apps only. Every other app's notification is dropped by package name. */
class PaymentAlerts : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in NotificationParser.payApps && sbn.packageName !in NotificationParser.bankApps) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val payment = NotificationParser.parse(sbn.packageName, title, text, sbn.postTime) ?: return
        scope.launch { (application as LedgerApp).record(payment) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun allowed(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        fun component(context: Context) = ComponentName(context, PaymentAlerts::class.java)
    }
}
