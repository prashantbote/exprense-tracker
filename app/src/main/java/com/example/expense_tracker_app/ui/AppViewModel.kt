package com.example.expense_tracker_app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.expense_tracker_app.LedgerApp
import com.example.expense_tracker_app.capture.Ocr
import com.example.expense_tracker_app.capture.SmsInbox
import com.example.expense_tracker_app.data.Account
import com.example.expense_tracker_app.data.BackupContent
import com.example.expense_tracker_app.data.Emi
import com.example.expense_tracker_app.data.Goal
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.LedgerRepo
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.data.Split
import com.example.expense_tracker_app.data.Transaction
import com.example.expense_tracker_app.data.UndoToken
import com.example.expense_tracker_app.data.User
import com.example.expense_tracker_app.domain.ScreenshotRead
import com.example.expense_tracker_app.work.Jobs
import com.example.expense_tracker_app.work.SafeWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.time.LocalDate

enum class Tab(val label: String, val icon: String) { HOME("Home", "nav_home"), TRANSACTIONS("Transactions", "nav_list"), PLAN("Plan", "nav_plan"), INSIGHTS("Insights", "nav_insights") }

sealed interface Panel {
    data object Add : Panel
    data class FromScreenshot(val read: ScreenshotRead) : Panel
    data class Edit(val tx: Transaction) : Panel
    data class Categories(val tx: Transaction) : Panel
    data object SafeDetails : Panel
    data object Accounts : Panel
    data class EditAccount(val account: Account?) : Panel
    data class EditEmi(val emi: Emi?) : Panel
    data class PayEmi(val emi: Emi) : Panel
    data class EditGoal(val goal: Goal?) : Panel
    data class SetAside(val goal: Goal) : Panel
    data class PaidBack(val split: Split) : Panel
}

data class Note(val text: String, val undo: UndoToken? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as LedgerApp
    val user: StateFlow<User?> = app.users.current

    /** Null while loading or logged out. */
    val ledger: StateFlow<Ledger?> = user.distinctUntilChangedBy { it?.id }.transformLatest { u ->
        emit(null)
        if (u != null) emitAll(withContext(Dispatchers.IO) { app.repo(u).also { it.seed() } }.ledger)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var today by mutableStateOf(LocalDate.now()); private set
    var tab by mutableStateOf(Tab.HOME)
    var settingsOpen by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    /** The transaction filter: null for all, -1 for the ones to check, else an account id. */
    var filter by mutableStateOf<Long?>(null)
    var locked by mutableStateOf(app.users.current.value?.appLock == true)
    var busy by mutableStateOf(false); private set
    val notes = MutableSharedFlow<Note>(extraBufferCapacity = 8)
    private var leftAt = 0L

    private fun repo(): LedgerRepo? = app.currentRepo()

    fun onStart() {
        today = LocalDate.now()
        if (user.value?.appLock == true && leftAt > 0 && System.currentTimeMillis() - leftAt > 60_000) locked = true
    }

    fun onStop() {
        leftAt = System.currentTimeMillis()
        if (user.value?.autoBackup == true) Jobs.backupSoon(app)
    }

    fun say(text: String) { notes.tryEmit(Note(text)) }

    /** Runs a change off the main thread. With [done], shows it with an Undo button. */
    fun act(done: String? = null, block: suspend LedgerRepo.() -> Unit) = run {
        val repo = repo() ?: return@run
        val token = repo.undoable { repo.block() }
        SafeWidget.refresh(app)
        if (done != null) notes.emit(Note(done, token))
    }

    fun undo(token: UndoToken) = run {
        val undone = repo()?.undo(token) ?: false
        SafeWidget.refresh(app)
        if (!undone) say("Something new was recorded since, so this can't be undone.")
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(e.message ?: "That did not work. Try again.")
            }
        }
    }

    /** For slow work with its own result, such as checking a password. */
    fun <T> work(onError: (String) -> Unit = ::say, onDone: (T) -> Unit = {}, block: suspend () -> T) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.Default) { block() } }
            busy = false
            result.onSuccess(onDone).onFailure { onError(it.message ?: "That did not work. Try again.") }
        }
    }

    // ---- Sign up, login, lock ----

    fun signUp(name: String, email: String, password: String, onError: (String) -> Unit) =
        work(onError, ::enter) { app.users.signUp(name, email, password) }

    fun login(email: String, password: String, onError: (String) -> Unit) = work(onError, ::enter) {
        val found = app.users.findByEmail(email)
        // One message for both cases, so the screen does not reveal who has an account here.
        check(found != null && app.users.checkPassword(found, password)) { "The email or password is not right." }
        found
    }

    fun enter(user: User) {
        locked = false
        tab = Tab.HOME; settingsOpen = false; panel = null; filter = null
        app.users.login(user)
    }

    fun logout() {
        settingsOpen = false; panel = null
        app.users.logout()
        viewModelScope.launch { SafeWidget.refresh(app) }
    }

    fun deleteEverything() {
        val gone = user.value ?: return
        settingsOpen = false; panel = null
        app.users.logout()
        work<Unit> {
            // Let the screens stop reading before the database closes.
            delay(300)
            app.deleteUser(gone)
            SafeWidget.refresh(app)
        }
    }

    fun changeUser(change: (User) -> User) { user.value?.let { app.users.update(it.id, change) } }

    // ---- Capture ----

    fun scanInbox(onDone: (Int) -> Unit) = work(onDone = onDone) { SmsInbox.scan(app) }

    fun readScreenshot(uri: Uri) = work({ say("This picture could not be read.") }, { read: ScreenshotRead ->
        when {
            user.value == null -> say("Log in first, then share the screenshot again.")
            read.notFinished -> say("This payment looks failed or pending, so it was not added.")
            else -> panel = Panel.FromScreenshot(read)
        }
    }) { Ocr.read(app, uri) }

    // ---- Backup and export ----

    fun backupTo(uri: Uri) = work({ say("Backup failed: $it") }, { _: Unit -> say("Backup saved. Keep your password safe; the file opens only with it.") }) {
        app.backups.writeTo(uri, user.value!!)
    }

    fun backupNow(onDone: () -> Unit) = work({ say("Backup failed: $it") }, { ok: Boolean -> if (ok) onDone() else say("Backup could not be saved to Downloads.") }) {
        app.backups.writeToDownloads(user.value!!)
    }

    fun restoreAtLogin(uri: Uri, password: String, onError: (String) -> Unit) = work(onError, ::enter) {
        app.backups.restoreAccount(app.backups.read(uri, password), password)
    }

    fun restoreHere(uri: Uri, password: String, onError: (String) -> Unit, onDone: () -> Unit) = work(onError, { c: BackupContent ->
        onDone()
        act("Restored ${c.ledger.transactions.size} transactions") { replaceAll(c.ledger) }
    }) { app.backups.read(uri, password) }

    fun exportCsv(uri: Uri) = work({ say("Export failed: $it") }, { _: Unit -> say("Transactions exported.") }) {
        val data = repo()!!.snapshot()
        // A leading = + - or @ would run as a formula in a spreadsheet.
        fun cell(s: String) = "\"" + (if (s.firstOrNull() in listOf('=', '+', '-', '@')) "'$s" else s).replace("\"", "\"\"") + "\""
        withContext(Dispatchers.IO) {
            OutputStreamWriter(app.contentResolver.openOutputStream(uri, "wt")!!).use { out ->
                out.write("Date,Time,Payee,Amount,Type,Kind,Category,Account,Reference,Source,Note\n")
                data.transactions.forEach { t ->
                    val at = java.time.Instant.ofEpochMilli(t.time).atZone(java.time.ZoneId.systemDefault())
                    out.write(
                        listOf(
                            at.toLocalDate().toString(), at.toLocalTime().withNano(0).toString(), cell(t.payee), java.math.BigDecimal(t.amount).movePointLeft(2).toPlainString(),
                            t.type.name.lowercase(), cell(t.kind.label), cell(data.category(t.categoryId)?.name.orEmpty()), cell(data.account(t.accountId)?.label.orEmpty()),
                            cell(t.reference.orEmpty()), cell(t.source.label), cell(t.note),
                        ).joinToString(",") + "\n",
                    )
                }
            }
        }
    }

    fun finishSetup() {
        act { setSetting(SettingKeys.SETUP_DONE, "1") }
        Jobs.backupSoon(app)
    }
}
