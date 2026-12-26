package com.example.expense_tracker_app.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.expense_tracker_app.LedgerApp
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.R
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.shortfall
import com.example.expense_tracker_app.domain.spentOn
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object Jobs {
    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork(
            "nightly", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NightlyWorker>(1, TimeUnit.DAYS).setInitialDelay(until(LocalTime.of(21, 0))).build(),
        )
        work.enqueueUniquePeriodicWork(
            "morning", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MorningWorker>(1, TimeUnit.DAYS).setInitialDelay(until(LocalTime.of(8, 0))).build(),
        )
    }

    /** Called when the user leaves the app, so the file outside the app is never far behind. */
    fun backupSoon(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
        "backup", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(Duration.ofSeconds(5)).build(),
    )

    private fun until(time: LocalTime): Duration {
        val now = LocalDateTime.now()
        val today = now.toLocalDate().atTime(time)
        return Duration.between(now, if (today > now) today else today.plusDays(1))
    }

    fun nightlyText(ledger: Ledger, today: LocalDate): String? {
        val spent = ledger.spentOn(today)
        val check = ledger.transactions.count { it.needsCheck }
        if (spent == 0L && check == 0) return null
        return "${rupees(spent)} spent today" + if (check > 0) ", $check ${if (check == 1) "needs" else "need"} checking" else ""
    }

    fun notify(context: Context, id: Int, channel: String, title: String, text: String, open: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java).setAction(open)
        val tap = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        NotificationManagerCompat.from(context).notify(
            id,
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.blue))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build(),
        )
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LedgerApp
        val user = app.users.current.value ?: return Result.success()
        if (user.autoBackup && app.currentRepo()?.snapshot()?.setting(SettingKeys.SETUP_DONE) != null) app.backups.writeToDownloads(user)
        return Result.success()
    }
}

/** The one routine notification of the day. */
class NightlyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LedgerApp
        val ledger = app.currentRepo()?.snapshot() ?: return Result.success()
        Jobs.nightlyText(ledger, LocalDate.now())?.let {
            Jobs.notify(app, 1, LedgerApp.CHANNEL_DAILY, it, "Tap to review and add any cash you spent.", MainActivity.ACTION_REVIEW)
        }
        Jobs.backupSoon(app)
        SafeWidget.refresh(app)
        return Result.success()
    }
}

/** Reminds three days before each EMI, once, and says by how much its account is short. */
class MorningWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LedgerApp
        SafeWidget.refresh(app)
        val repo = app.currentRepo() ?: return Result.success()
        val ledger = repo.snapshot()
        val today = LocalDate.now().toEpochDay()
        val sent = ledger.setting(SettingKeys.LAST_EMI_WARNING).orEmpty().split(' ').filter { it.isNotBlank() }
        val due = ledger.emis.filter { it.active && it.nextDue - today in 0..3 && "${it.id}:${it.nextDue}" !in sent }
        due.forEach { emi ->
            val short = ledger.shortfall(emi)
            val account = ledger.account(emi.accountId)?.label
            val text = when {
                short > 0 -> "$account is short by ${rupees(short)}. Add money before then."
                account != null -> "$account has enough for it."
                else -> "Keep this amount ready."
            }
            val day = LocalDate.ofEpochDay(emi.nextDue).format("d MMM")
            Jobs.notify(app, 100 + emi.id.toInt(), LedgerApp.CHANNEL_EMI, "${emi.lender}: ${rupees(emi.amount)} due $day", text, MainActivity.ACTION_PLAN)
        }
        if (due.isNotEmpty()) repo.setSetting(SettingKeys.LAST_EMI_WARNING, (sent.takeLast(40) + due.map { "${it.id}:${it.nextDue}" }).joinToString(" "))
        return Result.success()
    }
}
