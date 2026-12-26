package com.example.expense_tracker_app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

@Serializable
data class User(
    val id: String,
    val name: String,
    val email: String,
    val salt: String,
    val iterations: Int,
    val passwordCheck: String,
    /** Database key and backup key, both wrapped by [DeviceKey]. */
    val wrappedDbKey: String,
    val wrappedBackupKey: String,
    val appLock: Boolean = false,
    val autoBackup: Boolean = true,
    val lastBackup: Long = 0,
    val backupUri: String? = null,
)

/** Sign-up, login and session. Accounts live on this phone only; there is no server. */
class UserStore(context: Context) {
    private val prefs = context.getSharedPreferences("users", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _current = MutableStateFlow(prefs.getString("current", null)?.let(::find))
    val current: StateFlow<User?> = _current

    val hasUsers: Boolean get() = all().isNotEmpty()

    private fun all(): List<User> = prefs.getString("list", null)?.let { json.decodeFromString<List<User>>(it) } ?: emptyList()
    private fun find(id: String) = all().firstOrNull { it.id == id }
    fun findByEmail(email: String) = all().firstOrNull { it.email == clean(email) }

    @Synchronized
    private fun save(user: User) {
        val users = all().filter { it.id != user.id } + user
        prefs.edit(commit = true) { putString("list", json.encodeToString(users)) }
        if (_current.value?.id == user.id) _current.value = user
    }

    fun signUp(name: String, email: String, password: String): User {
        check(findByEmail(email) == null) { "This email already has an account on this phone. Log in instead." }
        val id = UUID.randomUUID().toString()
        val user = withPassword(
            User(id, name.trim(), clean(email), "", 0, "", b64(DeviceKey.wrap(Crypto.randomBytes(32))), ""),
            password,
        )
        save(user)
        return user
    }

    fun checkPassword(user: User, password: String): Boolean {
        val derived = Crypto.derive(password, unb64(user.salt), user.iterations)
        return MessageDigest.isEqual(derived.copyOf(32), unb64(user.passwordCheck))
    }

    fun setPassword(user: User, password: String) = save(withPassword(user, password))

    private fun withPassword(user: User, password: String): User {
        val salt = Crypto.randomBytes(16)
        val derived = Crypto.derive(password, salt)
        return user.copy(
            salt = b64(salt),
            iterations = Crypto.ITERATIONS,
            passwordCheck = b64(derived.copyOf(32)),
            wrappedBackupKey = b64(DeviceKey.wrap(derived.copyOfRange(32, 64))),
        )
    }

    fun login(user: User) {
        prefs.edit(commit = true) { putString("current", user.id) }
        _current.value = find(user.id)
    }

    fun logout() {
        prefs.edit(commit = true) { remove("current") }
        _current.value = null
    }

    @Synchronized
    fun update(id: String, change: (User) -> User) {
        find(id)?.let { save(change(it)) }
    }

    @Synchronized
    fun remove(user: User) {
        val users = all().filter { it.id != user.id }
        prefs.edit(commit = true) { putString("list", json.encodeToString(users)) }
        if (_current.value?.id == user.id) logout()
    }

    fun dbKey(user: User) = DeviceKey.unwrap(unb64(user.wrappedDbKey))
    fun backupKey(user: User) = DeviceKey.unwrap(unb64(user.wrappedBackupKey))

    companion object {
        private fun clean(email: String) = email.trim().lowercase()
        private fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
        private fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
    }
}
