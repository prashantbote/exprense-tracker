package com.example.expense_tracker_app.data

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.expense_tracker_app.LedgerApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Writes the locked backup file outside the app's own storage, so it is still there after an uninstall.
 * Restoring asks for the file and the password it was made with.
 */
class BackupManager(private val app: LedgerApp) {
    private val lock = Mutex()

    private suspend fun bytes(user: User): ByteArray {
        val content = BackupContent(user.name, user.email, System.currentTimeMillis(), app.repo(user).snapshot())
        return BackupFile.write(content, app.users.backupKey(user), user.salt, user.iterations)
    }

    fun fileName() = "expense-tracker-${LocalDate.now()}.etbackup"

    suspend fun writeTo(uri: Uri, user: User) = withContext(Dispatchers.IO) {
        val data = bytes(user)
        app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) }
        app.users.update(user.id) { it.copy(lastBackup = System.currentTimeMillis()) }
    }

    /** Saves to Downloads/Expense Tracker. The old file goes only after the new one is complete. */
    suspend fun writeToDownloads(user: User): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!canAutoBackup) return@withContext false
            val data = bytes(user)
            val resolver = app.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName())
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Expense Tracker")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
            try {
                resolver.openOutputStream(uri)!!.use { it.write(data) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            val old = app.users.findByEmail(user.email)?.backupUri
            app.users.update(user.id) { it.copy(lastBackup = System.currentTimeMillis(), backupUri = uri.toString()) }
            if (old != null) runCatching { resolver.delete(Uri.parse(old), null, null) }
            true
        }
    }

    suspend fun read(uri: Uri, password: String): BackupContent = withContext(Dispatchers.IO) {
        val data = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw BackupException("The file could not be opened.")
        BackupFile.read(data, password)
    }

    /** Sets the account up again on a phone that does not have it. */
    suspend fun restoreAccount(content: BackupContent, password: String): User = withContext(Dispatchers.IO) {
        if (app.users.findByEmail(content.email) != null) {
            throw BackupException("${content.email} is already on this phone. Log in, then restore from Settings.")
        }
        val user = app.users.signUp(content.name, content.email, password)
        app.repo(user).replaceAll(content.ledger)
        user
    }

    companion object {
        val canAutoBackup get() = Build.VERSION.SDK_INT >= 29
    }
}
