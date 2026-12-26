package com.example.expense_tracker_app.capture

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.example.expense_tracker_app.BuildConfig
import com.example.expense_tracker_app.LedgerApp
import com.example.expense_tracker_app.domain.SmsParser
import com.example.expense_tracker_app.domain.startMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Banks send from names such as VM-HDFCBK. A message from a phone number is personal and is never read further. */
private fun fromBusiness(sender: String) = sender.any(Char::isLetter) || BuildConfig.DEBUG

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val payments = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            .groupBy { it.originatingAddress.orEmpty() }
            .filterKeys(::fromBusiness)
            .mapNotNull { (sender, parts) -> SmsParser.parse(sender, parts.joinToString("") { it.messageBody.orEmpty() }, parts.first().timestampMillis) }
        if (payments.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                payments.forEach { (context.applicationContext as LedgerApp).record(it) }
            } finally {
                pending.finish()
            }
        }
    }
}

object SmsInbox {
    fun allowed(context: Context) =
        listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Reads yesterday and today only. Run once, during setup. Returns how many payments were found. */
    suspend fun scan(app: LedgerApp): Int = withContext(Dispatchers.IO) {
        if (!allowed(app)) return@withContext 0
        val since = LocalDate.now().minusDays(1).startMillis()
        val columns = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT)
        val found = app.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, columns, "${Telephony.Sms.DATE} >= ?", arrayOf("$since"), "${Telephony.Sms.DATE} ASC")?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val sender = c.getString(0).orEmpty()
                    if (!fromBusiness(sender)) continue
                    val time = c.getLong(3).takeIf { it > 0 } ?: c.getLong(2)
                    SmsParser.parse(sender, c.getString(1).orEmpty(), time)?.let(::add)
                }
            }
        }.orEmpty()
        found.forEach { app.record(it) }
        found.size
    }
}
