package com.example.expense_tracker_app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class BackupException(message: String) : Exception(message)

@Serializable
private data class Envelope(val format: String, val version: Int, val salt: String, val iterations: Int, val data: String)

@Serializable
data class BackupContent(val name: String, val email: String, val created: Long, val ledger: Ledger)

/** A single file, locked with the user's own password, that can be opened on any phone. */
object BackupFile {
    private const val FORMAT = "expense-tracker-backup"
    private val json = Json { ignoreUnknownKeys = true }

    /** [backupKey] is derived from the password with [salt], so a backup can run while the app is closed. */
    fun write(content: BackupContent, backupKey: ByteArray, salt: String, iterations: Int): ByteArray {
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.encodeToString(content).encodeToByteArray()) } }.toByteArray()
        val data = Crypto.encrypt(Crypto.aesKey(backupKey), zipped)
        return json.encodeToString(Envelope(FORMAT, 1, salt, iterations, Base64.getEncoder().encodeToString(data))).encodeToByteArray()
    }

    fun read(bytes: ByteArray, password: String): BackupContent {
        val envelope = runCatching { json.decodeFromString<Envelope>(bytes.decodeToString()) }.getOrNull()
        if (envelope == null || envelope.format != FORMAT) throw BackupException("This is not an Expense Tracker backup file.")
        if (envelope.version > 1) throw BackupException("This backup is from a newer version of the app. Update the app first.")
        if (envelope.iterations !in 1..5_000_000) throw BackupException("This backup file is damaged.")
        val key = Crypto.derive(password, Base64.getDecoder().decode(envelope.salt), envelope.iterations).copyOfRange(32, 64)
        val zipped = runCatching { Crypto.decrypt(Crypto.aesKey(key), Base64.getDecoder().decode(envelope.data)) }
            .getOrElse { throw BackupException("That password does not open this backup.") }
        return runCatching {
            json.decodeFromString<BackupContent>(GZIPInputStream(ByteArrayInputStream(zipped)).use { it.readBytes() }.decodeToString())
        }.getOrElse { throw BackupException("This backup file is damaged.") }
    }
}
