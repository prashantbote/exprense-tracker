package com.example.expense_tracker_app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.capture.SmsInbox
import com.example.expense_tracker_app.data.AccountType
import com.example.expense_tracker_app.data.BackupManager
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.data.User
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.toDate

private enum class Ask { PASSWORD, RESTORE, UNINSTALL, DELETE }

@Composable
fun SettingsScreen(vm: AppViewModel, activity: MainActivity, ledger: Ledger, user: User) {
    BackHandler { vm.settingsOpen = false }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var file by remember { mutableStateOf<Uri?>(null) }
    var smsOn by remember { mutableStateOf(SmsInbox.allowed(activity)) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { it?.let(vm::backupTo) }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(vm::exportCsv) }
    val pickBackup = rememberLauncherForActivityResult(OpenBackup()) { if (it != null) { file = it; ask = Ask.RESTORE } }
    val sms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        smsOn = SmsInbox.allowed(activity)
        // Android stops showing the question after two refusals; its settings page is the only way left.
        if (!smsOn && granted.isNotEmpty() && !activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS)) {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))
        }
    }

    Column(
        Modifier.fillMaxSize().background(Cream).statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp, 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.settingsOpen = false }) { Glyph("back", "Back") }
            Text("Settings", Modifier.semantics { heading() }, style = Type.screen)
        }
        SoftCard(Modifier.fillMaxWidth(), Blue) {
            Text(user.name, style = Type.heading, color = androidx.compose.ui.graphics.Color.White)
            Text(user.email, style = Type.small, color = androidx.compose.ui.graphics.Color.White)
        }
        SoftCard {
            Heading("Money")
            LinkRow("Accounts and balances", "${ledger.activeAccounts.size} tracked") { vm.panel = Panel.Accounts }
            Text("Salary date", Modifier.padding(top = 12.dp, bottom = 6.dp), style = Type.bodyMedium)
            SalaryChips(vm, ledger)
            val banks = ledger.activeAccounts.filter { it.type != AccountType.CASH }
            if (banks.size > 1) {
                Text("Usual account for UPI payments", Modifier.padding(top = 14.dp, bottom = 6.dp), style = Type.bodyMedium)
                AccountChips(banks, ledger.setting(SettingKeys.DEFAULT_ACCOUNT)?.toLongOrNull() ?: banks.first().id, off = Line) { id -> vm.act { setSetting(SettingKeys.DEFAULT_ACCOUNT, "$id") } }
                Text("Used when an alert or screenshot does not name the account.", Modifier.padding(top = 6.dp, bottom = 6.dp), style = Type.caption, color = Muted)
            }
        }
        SoftCard {
            Heading("Recording payments")
            LinkRow("Bank messages", if (smsOn) "On. New payment messages are recorded." else "Off. Tap to allow SMS access.") {
                if (smsOn) activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))) else sms.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
            }
            PaymentAlertsRow(activity)
            Text("Screenshots: share a GPay, PhonePe or Paytm success screen to this app.", Modifier.padding(vertical = 10.dp), style = Type.caption, color = Muted)
        }
        SoftCard {
            Heading("Protection and backup")
            ProtectionSwitches(vm, activity, user)
            Text(if (user.lastBackup == 0L) "No backup yet." else "Last backup: ${user.lastBackup.toDate().format("d MMMM yyyy")}", style = Type.caption, color = Muted)
            LinkRow("Save backup file", "Choose a place, such as Drive or a memory card") { saveBackup.launch(vm.app.backups.fileName()) }
            LinkRow("Restore from a backup file", "Replaces what is in the app now") { pickBackup.launch(arrayOf("*/*")) }
            LinkRow("Back up and uninstall", "Saves your data first, then removes the app", last = true) { ask = Ask.UNINSTALL }
        }
        SoftCard {
            Heading("Your data")
            LinkRow("Export transactions", "A CSV file for Excel or Sheets. It is not locked.") { saveCsv.launch("transactions-${vm.today}.csv") }
            LinkRow("Change password") { ask = Ask.PASSWORD }
            LinkRow("Log out", "New payments are not recorded while you are logged out") { vm.logout() }
            LinkRow("Delete everything", color = More, last = true) { ask = Ask.DELETE }
        }
        Text("This app has no internet access. Everything stays on your phone.", style = Type.caption, color = Muted)
    }

    when (ask) {
        null -> Unit
        Ask.PASSWORD -> PasswordSheet(vm, user) { ask = null }
        Ask.RESTORE -> RestoreSheet(vm, file!!) { ask = null }
        Ask.UNINSTALL -> Confirm(
            "Back up and uninstall?",
            if (BackupManager.canAutoBackup) "A locked backup is saved in Downloads/Expense Tracker. To come back, install the app, tap “Restore from a backup file” and enter your password."
            else "First use “Save backup file” to keep a copy, then uninstall.",
            "Continue", { ask = null },
        ) {
            val uninstall = { activity.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${activity.packageName}"))) }
            if (BackupManager.canAutoBackup) vm.backupNow(uninstall) else uninstall()
        }
        Ask.DELETE -> DeleteSheet(vm, user) { ask = null }
    }
}

@Composable
private fun PasswordSheet(vm: AppViewModel, user: User, close: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet("Change password", close) {
        Field("Current password", old, { old = it; error = null }, password = true)
        Field("New password", new, { new = it; error = null }, password = true)
        Field("New password again", again, { again = it; error = null }, password = true)
        Text("New backups use the new password. Older files still need the old one.", style = Type.caption, color = Muted)
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Save", Modifier.fillMaxWidth(), !vm.busy) {
            error = when { new.length < MIN_PASSWORD -> "Use at least $MIN_PASSWORD characters."; new != again -> "The two passwords are not the same."; else -> null }
            if (error == null) vm.work({ error = it }, { _: Unit -> close(); vm.say("Password changed") }) {
                check(vm.app.users.checkPassword(user, old)) { "The current password is not right." }
                vm.app.users.setPassword(user, new)
            }
        }
    }
}

@Composable
private fun RestoreSheet(vm: AppViewModel, file: Uri, close: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet("Restore backup", close) {
        Text("Everything in the app now is replaced by what is in the file.", style = Type.small)
        Field("Password used for that backup", password, { password = it; error = null }, password = true, error = error)
        PrimaryButton(if (vm.busy) "Opening…" else "Replace and restore", Modifier.fillMaxWidth(), !vm.busy && password.isNotEmpty()) { vm.restoreHere(file, password, { error = it }, close) }
    }
}

@Composable
private fun DeleteSheet(vm: AppViewModel, user: User, close: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet("Delete everything?", close) {
        Text("Your account and all money data are removed from this app for good. Backup files in Downloads are not touched; delete those yourself if you want them gone.", style = Type.small)
        Field("Password", password, { password = it; error = null }, password = true, error = error)
        PrimaryButton("Delete everything", Modifier.fillMaxWidth(), !vm.busy && password.isNotEmpty()) {
            vm.work({ error = it }, { _: Unit -> close(); vm.deleteEverything() }) { check(vm.app.users.checkPassword(user, password)) { "The password is not right." } }
        }
    }
}
