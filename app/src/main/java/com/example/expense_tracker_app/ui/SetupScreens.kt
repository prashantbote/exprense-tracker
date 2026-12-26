package com.example.expense_tracker_app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.capture.PaymentAlerts
import com.example.expense_tracker_app.data.AccountStatus
import com.example.expense_tracker_app.data.AccountType
import com.example.expense_tracker_app.data.BackupManager
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.data.User
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.rupees
import java.time.LocalDate

@Composable
private fun Step(number: Int, title: String, line: String, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().background(Cream).verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(20.dp, 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    Text("Step $number of 4", style = Type.caption, color = Muted)
    Text(title, Modifier.semantics { heading() }, style = Type.title)
    Text(line, style = Type.body)
    content()
}

@Composable
fun SalaryChips(vm: AppViewModel, ledger: Ledger) {
    val chosen = ledger.setting(SettingKeys.SALARY_DAY)?.toIntOrNull()
    val date = if (chosen != null && chosen > 0) vm.today.withDayOfMonth(1).let { it.withDayOfMonth(minOf(chosen, it.lengthOfMonth())) } else vm.today
    Chips {
        DateChip(date, on = chosen != null && chosen > 0, label = if (chosen != null && chosen > 0) "Day $chosen of the month" else "Choose the day", off = Line) { d -> vm.act { setSetting(SettingKeys.SALARY_DAY, d.dayOfMonth.toString()) } }
        Chip("No fixed date", chosen == 0, Line) { vm.act { setSetting(SettingKeys.SALARY_DAY, "0") } }
    }
    if (chosen == 0) Text("Money is shared out up to the end of each month instead.", style = Type.caption, color = Muted)
}

@Composable
fun SetupScreens(vm: AppViewModel, activity: MainActivity, ledger: Ledger, user: User) {
    var step by rememberSaveable { mutableIntStateOf(if (ledger.activeAccounts.isEmpty()) 1 else 2) }
    val sms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) vm.scanInbox { n -> step = 2; if (n > 0) vm.say("Found $n ${if (n == 1) "payment" else "payments"} from yesterday and today") } else step = 2
    }
    val alerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.finishSetup() }
    when (step) {
        1 -> Step(1, "Let the app do the noting", "It can read bank messages so payments are recorded by themselves.") {
            SoftCard {
                Heading("What it reads")
                Text("Payment messages from banks. It looks at yesterday and today once, then at new ones as they arrive.", style = Type.small)
                Heading("What it ignores", Modifier.padding(top = 10.dp))
                Text("OTPs, offers and personal messages. They are never saved.", style = Type.small)
                Heading("Where it goes", Modifier.padding(top = 10.dp))
                Text("Nowhere. The app has no internet access, so messages stay on this phone.", style = Type.small)
            }
            PrimaryButton(if (vm.busy) "Looking for payments…" else "Allow SMS access", Modifier.fillMaxWidth(), !vm.busy) { sms.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }
            QuietButton("Skip, I will add payments myself", Modifier.fillMaxWidth()) { step = 2 }
        }

        2 -> Step(2, "Your accounts", "Enter each balance once. The app keeps it up to date from there.") {
            ledger.accounts.filter { it.status == AccountStatus.PENDING }.forEach { NewAccountCard(vm, it) }
            val list = ledger.activeAccounts
            if (list.isNotEmpty()) SoftCard {
                list.forEachIndexed { i, a -> MoneyRow(if (a.type == AccountType.BANK) "bank" else "bag", Ice, a.label, a.type.label, rupees(if (a.type == AccountType.CARD) a.dues else a.balance), last = i == list.lastIndex) { vm.panel = Panel.EditAccount(a) } }
            }
            QuietButton("Add ${if (list.isEmpty()) "an" else "another"} account, card or cash", Modifier.fillMaxWidth()) { vm.panel = Panel.EditAccount(null) }
            PrimaryButton("Continue", Modifier.fillMaxWidth(), list.isNotEmpty()) { step = 3 }
            if (list.isEmpty()) Text("Add at least one account to continue.", style = Type.caption, color = Muted)
        }

        3 -> Step(3, "What is coming up", "These are kept aside before the app tells you what is safe to spend.") {
            SoftCard(Modifier.fillMaxWidth()) { Heading("Salary date", Modifier.padding(bottom = 8.dp)); SalaryChips(vm, ledger) }
            SoftCard(Modifier.fillMaxWidth()) {
                Heading("EMIs and monthly bills")
                ledger.emis.forEachIndexed { i, e -> val (icon, tint) = emiIcon(e.lender); MoneyRow(icon, tint, e.lender, LocalDate.ofEpochDay(e.nextDue).format("d MMM"), rupees(e.amount), last = i == ledger.emis.lastIndex) { vm.panel = Panel.EditEmi(e) } }
                QuietButton("Add EMI or bill") { vm.panel = Panel.EditEmi(null) }
            }
            SoftCard(Modifier.fillMaxWidth()) {
                Heading("Savings goal")
                ledger.goals.forEachIndexed { i, g -> MoneyRow("goal", Leaf, g.name, "by ${LocalDate.ofEpochDay(g.date).format("MMM yyyy")}", rupees(g.target), last = i == ledger.goals.lastIndex) { vm.panel = Panel.EditGoal(g) } }
                if (ledger.goals.isEmpty()) QuietButton("Add a goal") { vm.panel = Panel.EditGoal(null) }
            }
            PrimaryButton("Continue", Modifier.fillMaxWidth()) { step = 4 }
            QuietButton("Back", Modifier.fillMaxWidth()) { step = 2 }
        }

        else -> Step(4, "Keep it safe", "You can change these at any time in Settings.") {
            SoftCard { ProtectionSwitches(vm, activity, user) }
            SoftCard {
                Heading("If you remove the app")
                Text("Android asks whether to keep the app's data. Tick “Keep app data”, or use the backup file from Downloads with your password.", style = Type.small)
            }
            PrimaryButton("See my safe amount", Modifier.fillMaxWidth()) {
                if (Build.VERSION.SDK_INT >= 33) alerts.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.finishSetup()
            }
            QuietButton("Back", Modifier.fillMaxWidth()) { step = 3 }
        }
    }
}

@Composable
fun ProtectionSwitches(vm: AppViewModel, activity: MainActivity, user: User) {
    val phoneLock = remember { activity.canUsePhoneLock() }
    SwitchRow("App lock", if (phoneLock) "Ask for fingerprint, screen lock or password to open." else "Ask for your password to open.", user.appLock) { on ->
        if (!on && phoneLock) activity.askPhoneLock("Turn off app lock") { vm.changeUser { it.copy(appLock = false) } } else vm.changeUser { it.copy(appLock = on) }
    }
    SwitchRow(
        "Automatic backup", if (BackupManager.canAutoBackup) "Saves a locked file in Downloads whenever you leave the app. It stays if the app is removed." else "Needs Android 10 or newer. Use “Save backup file” in Settings.",
        user.autoBackup && BackupManager.canAutoBackup, BackupManager.canAutoBackup,
    ) { on -> vm.changeUser { it.copy(autoBackup = on) } }
}

/** Turning this on happens in Android's own settings page. */
@Composable
fun PaymentAlertsRow(activity: MainActivity) {
    var on by remember { mutableStateOf(PaymentAlerts.allowed(activity)) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { on = PaymentAlerts.allowed(activity) }
    LinkRow("Payment app alerts", if (on) "On. Reads GPay, PhonePe, Paytm and bank app alerts only." else "Off. Turn on to catch small UPI payments that banks no longer text about.") {
        open.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}
