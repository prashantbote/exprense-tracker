package com.example.expense_tracker_app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.expense_tracker_app.data.AppDatabase
import com.example.expense_tracker_app.data.BackupManager
import com.example.expense_tracker_app.data.LedgerRepo
import com.example.expense_tracker_app.data.User
import com.example.expense_tracker_app.data.UserStore
import com.example.expense_tracker_app.domain.Captured
import com.example.expense_tracker_app.work.Jobs
import com.example.expense_tracker_app.work.SafeWidget

class LedgerApp : Application() {
    val users by lazy { UserStore(this) }
    val backups by lazy { BackupManager(this) }
    private val open = mutableMapOf<String, Pair<AppDatabase, LedgerRepo>>()

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_DAILY, "Nightly summary", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(CHANNEL_EMI, "EMI and bill reminders", NotificationManager.IMPORTANCE_HIGH))
        Jobs.schedule(this)
    }

    @Synchronized
    fun repo(user: User): LedgerRepo = open.getOrPut(user.id) {
        val db = AppDatabase.open(this, user.id, users.dbKey(user))
        db to LedgerRepo(db)
    }.second

    /** The logged-in user's data, or null when nobody is logged in. */
    fun currentRepo(): LedgerRepo? = users.current.value?.let(::repo)

    suspend fun record(payment: Captured): Long? {
        val id = currentRepo()?.record(payment)
        SafeWidget.refresh(this)
        return id
    }

    @Synchronized
    fun deleteUser(user: User) {
        open.remove(user.id)?.first?.close()
        deleteDatabase(AppDatabase.fileName(user.id))
        users.remove(user)
    }

    companion object {
        const val CHANNEL_DAILY = "daily"
        const val CHANNEL_EMI = "emi"
    }
}
