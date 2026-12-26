package com.example.expense_tracker_app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.data.Account
import com.example.expense_tracker_app.data.AccountStatus
import com.example.expense_tracker_app.data.AccountType
import com.example.expense_tracker_app.data.Emi
import com.example.expense_tracker_app.data.Goal
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.data.Source
import com.example.expense_tracker_app.data.Split
import com.example.expense_tracker_app.data.SplitInput
import com.example.expense_tracker_app.data.Transaction
import com.example.expense_tracker_app.data.TxKind
import com.example.expense_tracker_app.data.TxType
import com.example.expense_tracker_app.domain.Captured
import com.example.expense_tracker_app.domain.Categorizer
import com.example.expense_tracker_app.domain.ScreenshotRead
import com.example.expense_tracker_app.domain.atMillis
import com.example.expense_tracker_app.domain.dueThisCycle
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.monthly
import com.example.expense_tracker_app.domain.nextSalary
import com.example.expense_tracker_app.domain.paiseToInput
import com.example.expense_tracker_app.domain.parsePaise
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.safeToSpend
import com.example.expense_tracker_app.domain.shortfall
import com.example.expense_tracker_app.domain.toDate
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun Panels(vm: AppViewModel, ledger: Ledger) {
    val close = { vm.panel = null }
    when (val p = vm.panel) {
        null -> Unit
        Panel.Add -> EntrySheet(vm, ledger, null, null)
        is Panel.FromScreenshot -> key(p.read) { EntrySheet(vm, ledger, null, p.read) }
        is Panel.Edit -> ledger.transactions.firstOrNull { it.id == p.tx.id }?.let { key(it.id) { EntrySheet(vm, ledger, it, null) } }
        is Panel.Categories -> CategorySheet(vm, ledger, p.tx)
        Panel.SafeDetails -> SafeSheet(vm, ledger)
        Panel.Accounts -> AccountsSheet(vm, ledger)
        is Panel.EditAccount -> AccountSheet(vm, p.account, close)
        is Panel.EditEmi -> EmiSheet(vm, ledger, p.emi, close)
        is Panel.PayEmi -> PayEmiSheet(vm, ledger, p.emi, close)
        is Panel.EditGoal -> GoalSheet(vm, ledger, p.goal, close)
        is Panel.SetAside -> SetAsideSheet(vm, ledger, p.goal, close)
        is Panel.PaidBack -> PaidBackSheet(vm, ledger, p.split, close)
    }
}

@Composable
private fun Label(text: String) = Text(text, style = Type.smallMedium, color = Muted)

private fun Ledger.mainAccount(): Account? =
    activeAccounts.firstOrNull { it.id == setting(SettingKeys.DEFAULT_ACCOUNT)?.toLongOrNull() } ?: activeAccounts.firstOrNull()

@Composable
fun AccountChips(accounts: List<Account>, selected: Long?, none: String? = null, off: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.White, onPick: (Long?) -> Unit) = Chips {
    accounts.forEach { a -> Chip(a.label, selected == a.id, off) { onPick(a.id) } }
    if (none != null) Chip(none, selected == null, off) { onPick(null) }
}

@Composable
private fun CategoryChips(vm: AppViewModel, ledger: Ledger, selected: Long?, onPick: (Long) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Chips {
        ledger.categories.forEach { c -> Chip(c.name, c.id == selected, icon = c.icon) { onPick(c.id) } }
        Chip("New", false, icon = "add") { adding = true }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field("New category", name, { name = it.take(20) }, Modifier.weight(1f), capitalize = KeyboardCapitalization.Words)
            QuietButton("Add", enabled = name.isNotBlank()) { vm.act { addCategory(name) }; adding = false }
        }
    }
}

private enum class Mode(val label: String) { SPENT("Spent"), RECEIVED("Received"), MOVED("Moved") }

private class Person(name: String, share: String, edited: Boolean) {
    var name by mutableStateOf(name)
    var share by mutableStateOf(share)
    var edited by mutableStateOf(edited)
}

/** One form for adding, checking a screenshot and editing. */
@Composable
private fun EntrySheet(vm: AppViewModel, ledger: Ledger, tx: Transaction?, read: ScreenshotRead?) {
    val editing = tx != null
    val accounts = ledger.activeAccounts + ledger.accounts.filter { it.id == tx?.accountId && it.status != AccountStatus.ACTIVE }
    var mode by remember { mutableStateOf(if (tx?.type == TxType.CREDIT || read?.incoming == true) Mode.RECEIVED else Mode.SPENT) }
    var kind by remember { mutableStateOf(tx?.kind ?: if (mode == Mode.RECEIVED) TxKind.INCOME else TxKind.EXPENSE) }
    var amount by remember { mutableStateOf((tx?.amount ?: read?.amount)?.let(::paiseToInput).orEmpty()) }
    var payee by remember { mutableStateOf(tx?.payee ?: read?.payee.orEmpty()) }
    var category by remember { mutableStateOf(tx?.categoryId) }
    var account by remember { mutableStateOf(if (tx != null) tx.accountId else (read?.last4?.let { l -> accounts.firstOrNull { it.last4.endsWith(l) } } ?: ledger.mainAccount())?.id) }
    var to by remember { mutableStateOf(accounts.firstOrNull { it.id != account }?.id) }
    val startDate = (tx?.time ?: read?.time)?.toDate() ?: vm.today
    var date by remember { mutableStateOf(startDate) }
    var note by remember { mutableStateOf(tx?.note.orEmpty()) }
    val people = remember { mutableStateListOf<Person>().apply { if (tx != null) addAll(ledger.splits.filter { it.transactionId == tx.id }.map { Person(it.person, paiseToInput(it.share), true) }) } }
    var error by remember { mutableStateOf<String?>(null) }
    val paired = tx?.linkedId != null && tx.kind in listOf(TxKind.TRANSFER, TxKind.CARD_PAYMENT, TxKind.SAVINGS)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) { vm.panel = null; vm.readScreenshot(uri) } }

    fun guessed(name: String): Long? {
        ledger.payees.firstOrNull { it.displayName.equals(name.trim(), true) || it.smsName.equals(name.trim(), true) }?.categoryId?.let { return it }
        return Categorizer.guess(name)?.let { g -> ledger.categories.firstOrNull { it.name == g }?.id }
    }
    // Equal parts for everyone who was not given an amount by hand. The user's own part is one of them.
    fun shareOut() {
        val total = parsePaise(amount) ?: return
        val rest = total - people.filter { it.edited }.sumOf { parsePaise(it.share) ?: 0 }
        val open = people.filter { !it.edited }
        if (rest > 0) open.forEach { it.share = paiseToInput(rest / (open.size + 1)) }
    }

    fun save() {
        val paise = parsePaise(amount)?.takeIf { it > 0 }
        val splits = people.filter { it.name.isNotBlank() }.map { SplitInput(it.name.trim(), parsePaise(it.share) ?: 0) }
        error = when {
            paise == null -> "Enter an amount."
            accounts.isEmpty() -> "Add an account first."
            !editing && mode == Mode.MOVED && (account == null || to == null || account == to) -> "Choose two different accounts."
            kind == TxKind.EXPENSE && splits.any { it.share <= 0 } -> "Give each friend a share."
            kind == TxKind.EXPENSE && splits.sumOf { it.share } > paise -> "The shares add up to more than the payment."
            else -> null
        }
        if (error != null || paise == null) return
        val time = when {
            tx != null && date == startDate -> tx.time
            read?.time != null && date == startDate -> read.time
            date == vm.today -> System.currentTimeMillis()
            else -> date.atMillis(LocalTime.NOON)
        }
        val other = ledger.categories.firstOrNull { it.name == "Other" }?.id
        val finalSplits = if (kind == TxKind.EXPENSE) splits else emptyList()
        vm.panel = null
        when {
            tx != null -> {
                val new = tx.copy(amount = paise, payee = payee, kind = kind, categoryId = if (kind == TxKind.EXPENSE || kind == TxKind.REFUND || kind == TxKind.EMI) category else null, accountId = account, time = time, note = note)
                vm.act("Changes saved") { edit(new, finalSplits) }
            }
            mode == Mode.MOVED -> vm.act("Recorded as moved, not spent") { addTransfer(account!!, to!!, paise, time) }
            read != null -> {
                val c = Captured(
                    paise, if (mode == Mode.SPENT) TxType.DEBIT else TxType.CREDIT, time, Source.SCREENSHOT, payee.trim(),
                    reference = read.reference, timeKnown = read.time != null, accountId = account, categoryId = category,
                )
                vm.act("Payment saved") {
                    val id = record(c)
                    if (id != null && finalSplits.isNotEmpty()) snapshot().transactions.firstOrNull { it.id == id }?.let { edit(it, finalSplits) }
                }
            }
            else -> {
                val type = if (mode == Mode.SPENT) TxType.DEBIT else TxType.CREDIT
                val picked = if (kind == TxKind.EXPENSE) category ?: guessed(payee) ?: other else if (kind == TxKind.REFUND) category else null
                val name = payee.ifBlank { if (mode == Mode.RECEIVED) kind.label else ledger.category(picked)?.name.orEmpty() }
                vm.act("Saved") { addSpend(Transaction(accountId = account, amount = paise, type = type, kind = kind, payee = name, categoryId = picked, time = time, note = note), finalSplits) }
            }
        }
    }

    Sheet(if (editing) "Edit payment" else if (read != null) "Is this right?" else "Add a payment", { vm.panel = null }) {
        if (read != null) Text("Read from your screenshot. Check it before saving; payments already recorded are not counted twice.", style = Type.small, color = Muted)
        if (!editing) Chips {
            Mode.entries.filter { it != Mode.MOVED || (read == null && accounts.size > 1) }.forEach { m ->
                Chip(m.label, mode == m) { mode = m; kind = if (m == Mode.RECEIVED) TxKind.INCOME else TxKind.EXPENSE; error = null }
            }
        }
        if (!editing && read == null && mode == Mode.SPENT) {
            val usual = remember(ledger) {
                ledger.transactions.filter { it.kind == TxKind.EXPENSE && it.payee.isNotBlank() && it.categoryId != null }
                    .groupBy { it.payee to it.amount }.values.sortedByDescending { it.size }.take(5).map { it.first() }
            }
            if (usual.isNotEmpty()) {
                Label("Your usual")
                Chips { usual.forEach { u -> Chip("${u.payee} ${rupees(u.amount)}", payee == u.payee && parsePaise(amount) == u.amount) { payee = u.payee; amount = paiseToInput(u.amount); category = u.categoryId; if (accounts.any { it.id == u.accountId }) account = u.accountId } } }
            }
        }
        AmountField("Amount", amount, { amount = it; error = null; shareOut() })
        if (mode != Mode.MOVED && !paired) {
            Field(if (mode == Mode.SPENT) "Paid to" else "From", payee, { payee = it; if (!editing) category = guessed(it) ?: category }, capitalize = KeyboardCapitalization.Words)
            val known = remember(payee, ledger) { if (payee.isBlank()) emptyList() else ledger.payees.map { it.displayName }.distinct().filter { it.contains(payee, true) && !it.equals(payee, true) }.take(3) }
            if (known.isNotEmpty()) Chips { known.forEach { k -> Chip(k, false) { payee = k; category = guessed(k) ?: category } } }
        }
        if (editing || mode == Mode.RECEIVED) {
            Label("This is")
            val kinds = when {
                mode == Mode.SPENT && editing -> listOf(TxKind.EXPENSE, TxKind.TRANSFER, TxKind.CARD_PAYMENT, TxKind.EMI, TxKind.SAVINGS)
                editing -> listOf(TxKind.INCOME, TxKind.REFUND, TxKind.REPAYMENT, TxKind.TRANSFER, TxKind.CARD_PAYMENT, TxKind.SAVINGS)
                else -> listOf(TxKind.INCOME, TxKind.REFUND)
            }
            Chips { kinds.filter { it != TxKind.SAVINGS || kind == it || mode == Mode.SPENT }.forEach { k -> Chip(k.label, kind == k) { kind = k } } }
        }
        if (mode != Mode.MOVED && (kind == TxKind.EXPENSE || kind == TxKind.REFUND)) { Label("Category"); CategoryChips(vm, ledger, category) { category = it } }
        if (!paired) {
            Label(if (mode == Mode.MOVED) "From" else if (mode == Mode.SPENT) "Paid from" else "Received in")
            AccountChips(accounts, account) { account = it }
        }
        if (mode == Mode.MOVED) { Label("To"); AccountChips(accounts, to) { to = it } }
        Label("When")
        Chips {
            Chip("Today", date == vm.today) { date = vm.today }
            Chip("Yesterday", date == vm.today.minusDays(1)) { date = vm.today.minusDays(1) }
            val known = date == vm.today || date == vm.today.minusDays(1)
            DateChip(date, on = !known, label = if (known) "Other day" else date.format("d MMM yyyy")) { if (it <= vm.today) date = it else error = "Choose today or an earlier day." }
        }
        if (mode == Mode.SPENT && kind == TxKind.EXPENSE) {
            people.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Friend", p.name, { p.name = it }, Modifier.weight(1f), capitalize = KeyboardCapitalization.Words)
                    AmountField("Share", p.share, { p.share = it; p.edited = true; shareOut() }, Modifier.width(120.dp))
                    IconButton({ people.remove(p); shareOut() }) { Glyph("close", "Remove friend", 18.dp) }
                }
            }
            val mine = (parsePaise(amount) ?: 0) - people.sumOf { parsePaise(it.share) ?: 0 }
            if (people.isNotEmpty()) Text("Your part is ${rupees(mine)}. Only this counts as your spending.", style = Type.small, color = Muted)
            QuietButton(if (people.isEmpty()) "Split with friends" else "Add another friend") { people.add(Person("", "", false)); shareOut() }
        }
        if (editing) {
            Field("Note", note, { note = it }, capitalize = KeyboardCapitalization.Sentences)
            Text(tx.source.label + (tx.reference?.let { ", reference $it" } ?: ""), style = Type.caption, color = Muted)
        }
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Save", Modifier.fillMaxWidth(), onClick = ::save)
        if (editing) QuietButton("Delete payment", Modifier.fillMaxWidth(), More) { vm.panel = null; vm.act("Payment deleted") { delete(tx) } }
        else if (read == null) QuietButton("Read a payment screenshot instead", Modifier.fillMaxWidth()) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

@Composable
private fun CategorySheet(vm: AppViewModel, ledger: Ledger, tx: Transaction) {
    var name by remember { mutableStateOf(tx.payee) }
    Sheet(if (tx.payee.isBlank()) "What was it for?" else "Who is ${tx.payee}?", { vm.panel = null }) {
        Text("Your answer is remembered for every payment to this name.", style = Type.small, color = Muted)
        Field("Name to show", name, { name = it }, capitalize = KeyboardCapitalization.Words)
        Label("Category")
        CategoryChips(vm, ledger, null) { id -> vm.panel = null; vm.act("Saved as ${ledger.category(id)?.name}") { answer(tx, id, name) } }
    }
}

@Composable
private fun SafeSheet(vm: AppViewModel, ledger: Ledger) = Sheet("Safe to spend", { vm.panel = null }) {
    val s = ledger.safeToSpend(vm.today)
    val salary = nextSalary(vm.today, ledger.salaryDay)
    @Composable fun Line(text: String, amount: Long, bold: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(text, Modifier.weight(1f), style = if (bold) Type.bodyBold else Type.body); Text(rupees(amount), style = if (bold) Type.bodyBold else Type.body)
    }
    SoftCard {
        Line("Balance in counted accounts", s.balance)
        Line("EMIs and bills due before ${salary.format("d MMM")}", -s.emisDue)
        Line("Unpaid credit card dues", -s.cardDues)
        Line("Savings still to set aside", -s.savings)
        if (s.savedInCounted > 0) Line("Already saved for goals", -s.savedInCounted)
        HorizontalDivider(color = com.example.expense_tracker_app.ui.Line)
        Line("Safe until ${salary.format("d MMM")}", s.untilSalary, true)
        Line("Spent today, added back", s.spentToday)
        Line("Shared over ${s.daysLeft} ${if (s.daysLeft == 1) "day" else "days"}", s.forToday, true)
        Line("Left today", s.leftToday, true)
    }
    Text(if (s.untilSalary < 0) "Your dues are more than your balance. Hold off on extra spending until ${salary.format("d MMM")}." else "What you don't spend today is shared over the days that remain.", style = Type.small, color = Muted)
}

@Composable
private fun AccountsSheet(vm: AppViewModel, ledger: Ledger) = Sheet("Your accounts", { vm.panel = null }) {
    ledger.accounts.filter { it.status == AccountStatus.PENDING }.forEach { NewAccountCard(vm, it) }
    val list = ledger.activeAccounts
    if (list.isNotEmpty()) SoftCard {
        list.forEachIndexed { i, a ->
            val icon = when (a.type) { AccountType.BANK -> "bank"; AccountType.CARD -> "bill"; else -> "bag" }
            val state = when { a.type == AccountType.CARD -> "To pay"; a.estimated -> "Estimated"; else -> "Confirmed ${a.balanceTime.toDate().format("d MMM")}" }
            MoneyRow(icon, if (a.type == AccountType.CARD) Peach else Ice, a.label, state + if (a.counted) "" else ", not in safe to spend", rupees(if (a.type == AccountType.CARD) a.dues else a.balance), last = i == list.lastIndex) { vm.panel = Panel.EditAccount(a) }
        }
    }
    PrimaryButton("Add account", Modifier.fillMaxWidth()) { vm.panel = Panel.EditAccount(null) }
}

@Composable
private fun AccountSheet(vm: AppViewModel, old: Account?, close: () -> Unit) {
    val pending = old?.status == AccountStatus.PENDING
    var type by remember { mutableStateOf(old?.type ?: AccountType.BANK) }
    var bank by remember { mutableStateOf(old?.bank.orEmpty()) }
    var last4 by remember { mutableStateOf(old?.last4.orEmpty()) }
    var balance by remember { mutableStateOf(if (old == null || pending) "" else paiseToInput(if (old.type == AccountType.CARD) old.dues else maxOf(0, old.balance))) }
    val startBalance = remember { balance }
    var counted by remember { mutableStateOf(old?.counted != false || pending) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    Sheet(if (old == null) "Add account" else old.label, close) {
        Chips { AccountType.entries.forEach { t -> Chip(t.label, type == t) { type = t; if (t == AccountType.CASH && bank.isBlank()) bank = "Cash" } } }
        Field(if (type == AccountType.CASH) "Name" else "Bank or app name", bank, { bank = it; error = null }, capitalize = KeyboardCapitalization.Words, hint = if (type == AccountType.CASH) null else "Such as HDFC, SBI or Paytm")
        if (type == AccountType.BANK || type == AccountType.CARD) Field("Last 4 digits", last4, { v -> last4 = v.filter(Char::isDigit).take(4) }, keyboard = KeyboardType.Number, hint = "Matches bank messages to this account. Never enter the full number.")
        AmountField(if (type == AccountType.CARD) "Amount you owe now" else "Balance now", balance, { balance = it; error = null })
        SwitchRow("Count in safe to spend", "Turn off for money you don't want to touch, such as an emergency fund.", counted) { counted = it }
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Save", Modifier.fillMaxWidth()) {
            val paise = parsePaise(balance)
            error = when { bank.isBlank() -> "Enter a name."; paise == null -> "Enter the amount. Use 0 if it is empty."; else -> null }
            if (error == null && paise != null) {
                val signed = if (balance == startBalance && old != null && !pending && type == old.type) old.balance else if (type == AccountType.CARD) -paise else paise
                close()
                vm.act("${bank.trim()} saved") { saveAccount((old ?: Account(bank = "")).copy(bank = bank.trim(), last4 = last4, type = type, balance = signed, counted = counted, status = AccountStatus.ACTIVE)) }
            }
        }
        if (old != null) QuietButton("Stop tracking this account", Modifier.fillMaxWidth(), More) { removing = true }
    }
    if (removing && old != null) Confirm("Stop tracking ${old.label}?", "Its balance leaves your totals and new messages about it are ignored. Past payments stay in the list.", "Stop tracking", { removing = false }) {
        close(); vm.act("${old.label} is no longer tracked") { saveAccount(old.copy(status = AccountStatus.IGNORED)) }
    }
}

@Composable
private fun EmiSheet(vm: AppViewModel, ledger: Ledger, old: Emi?, close: () -> Unit) {
    var lender by remember { mutableStateOf(old?.lender.orEmpty()) }
    var amount by remember { mutableStateOf(old?.amount?.let(::paiseToInput).orEmpty()) }
    var due by remember { mutableStateOf(old?.nextDue?.let(LocalDate::ofEpochDay)) }
    var ends by remember { mutableStateOf(old == null || old.monthsLeft != null) }
    var months by remember { mutableStateOf(old?.monthsLeft?.toString().orEmpty()) }
    var account by remember { mutableStateOf(if (old != null) old.accountId else ledger.mainAccount()?.id) }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet(if (old == null || old.id == 0L) "Add EMI or bill" else "Edit ${old.lender}", close) {
        Chips { Chip("EMI", ends) { ends = true }; Chip("Monthly bill", !ends) { ends = false } }
        Field("Name", lender, { lender = it; error = null }, capitalize = KeyboardCapitalization.Sentences, hint = if (ends) "Such as Bike loan EMI" else "Such as Rent")
        AmountField("Amount each month", amount, { amount = it; error = null })
        Label("Next due date")
        DateChip(due ?: vm.today, on = due != null, label = due?.format("d MMM yyyy") ?: "Choose date") { due = it; error = null }
        if (ends) Field("Months left", months, { v -> months = v.filter(Char::isDigit).take(3); error = null }, keyboard = KeyboardType.Number)
        Label("Paid from")
        AccountChips(ledger.activeAccounts, account, "Not sure") { account = it }
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Save", Modifier.fillMaxWidth()) {
            val paise = parsePaise(amount)?.takeIf { it > 0 }
            val left = months.toIntOrNull()
            val date = due
            error = when { lender.isBlank() -> "Enter a name."; paise == null -> "Enter the amount."; date == null -> "Choose the next due date."; ends && (left == null || left < 1) -> "Enter how many months are left."; else -> null }
            if (error == null && paise != null && date != null) {
                close()
                val day = if (old != null && date.toEpochDay() == old.nextDue) old.dueDay else date.dayOfMonth
                vm.act("${lender.trim()} saved") { saveEmi(Emi(old?.id ?: 0, lender.trim(), paise, day, if (ends) left else null, account, date.toEpochDay())) }
            }
        }
    }
}

@Composable
private fun PayEmiSheet(vm: AppViewModel, ledger: Ledger, emi: Emi, close: () -> Unit) {
    var account by remember { mutableStateOf(emi.accountId ?: ledger.mainAccount()?.id) }
    Sheet(emi.lender, close) {
        val short = ledger.shortfall(emi)
        Text("${rupees(emi.amount)} due ${LocalDate.ofEpochDay(emi.nextDue).format("d MMMM")}" + (emi.monthsLeft?.let { ", $it months left" } ?: ", every month"), style = Type.body)
        if (short > 0) SoftCard(Modifier.fillMaxWidth(), Amber) { Text("${ledger.account(emi.accountId)?.label} is short by ${rupees(short)}. Add money before the due date.", style = Type.smallMedium) }
        Text("It is marked paid by itself when the bank message arrives. Without messages, mark it here.", style = Type.small, color = Muted)
        Label("Paid from")
        AccountChips(ledger.activeAccounts, account) { account = it }
        PrimaryButton("Mark as paid", Modifier.fillMaxWidth()) { close(); vm.act("${emi.lender} marked as paid") { payEmi(emi, account) } }
        Row { QuietButton("Edit") { vm.panel = Panel.EditEmi(emi) }; Grow(); QuietButton("Remove", color = More) { close(); vm.act("${emi.lender} removed") { deleteEmi(emi) } } }
    }
}

@Composable
private fun GoalSheet(vm: AppViewModel, ledger: Ledger, old: Goal?, close: () -> Unit) {
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var target by remember { mutableStateOf(old?.target?.let(::paiseToInput).orEmpty()) }
    var saved by remember { mutableStateOf(old?.saved?.let(::paiseToInput) ?: "0") }
    var date by remember { mutableStateOf(old?.date?.let(LocalDate::ofEpochDay) ?: vm.today.plusMonths(10)) }
    var account by remember { mutableStateOf(old?.accountId) }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet(if (old == null) "New savings goal" else "Edit goal", close) {
        Field("What is it for?", name, { name = it; error = null }, capitalize = KeyboardCapitalization.Sentences, hint = "Such as Ladakh trip")
        AmountField("How much do you need?", target, { target = it; error = null })
        AmountField("Saved so far", saved, { saved = it; error = null })
        Label("By when")
        DateChip(date) { date = it; error = null }
        Label("Where the savings are kept")
        AccountChips(ledger.activeAccounts.filter { it.type != AccountType.CARD }, account, "Somewhere else") { account = it }
        val goal = Goal(old?.id ?: 0, name.trim(), parsePaise(target) ?: 0, date.toEpochDay(), parsePaise(saved) ?: 0, account, old?.lastSetAside)
        if (goal.target > goal.saved && date > vm.today) SoftCard(Modifier.fillMaxWidth(), Blue) {
            Text("Set aside each month", style = Type.small, color = androidx.compose.ui.graphics.Color.White)
            Text(rupees(goal.monthly(vm.today)), style = Type.value, color = androidx.compose.ui.graphics.Color.White)
        }
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Save", Modifier.fillMaxWidth()) {
            error = when { goal.name.isBlank() -> "Give the goal a name."; goal.target <= 0 -> "Enter how much you need."; date <= vm.today -> "Choose a date in the future."; else -> null }
            if (error == null) { close(); vm.act("${goal.name} saved") { saveGoal(goal) } }
        }
        if (old != null) QuietButton("Remove goal", Modifier.fillMaxWidth(), More) { close(); vm.act("${old.name} removed") { deleteGoal(old) } }
    }
}

@Composable
private fun SetAsideSheet(vm: AppViewModel, ledger: Ledger, goal: Goal, close: () -> Unit) {
    var amount by remember { mutableStateOf(paiseToInput(goal.dueThisCycle(vm.today, ledger.salaryDay))) }
    var from by remember { mutableStateOf(ledger.mainAccount()?.id) }
    var error by remember { mutableStateOf<String?>(null) }
    Sheet("Set aside for ${goal.name}", close) {
        Text("This app never moves money. Make the transfer in your bank app, then record it here.", style = Type.small, color = Muted)
        AmountField("Amount", amount, { amount = it; error = null })
        Label("Moved from")
        AccountChips(ledger.activeAccounts.filter { it.type != AccountType.CARD }, from) { from = it }
        if (from != null && from == goal.accountId) Text("It stays in this account and is kept out of safe to spend.", style = Type.small, color = Muted)
        error?.let { Text(it, style = Type.small, color = More) }
        PrimaryButton("Mark as done", Modifier.fillMaxWidth()) {
            val paise = parsePaise(amount)?.takeIf { it > 0 }
            if (paise == null) error = "Enter an amount." else { close(); vm.act("${rupees(paise)} set aside") { setAside(goal, from, paise) } }
        }
    }
}

@Composable
private fun PaidBackSheet(vm: AppViewModel, ledger: Ledger, split: Split, close: () -> Unit) {
    var account by remember { mutableStateOf(ledger.mainAccount()?.id) }
    Sheet("${split.person} owes you ${rupees(split.share)}", close) {
        Text("Money paid back lowers what you are owed. It is not counted as income.", style = Type.small, color = Muted)
        Label("Received in")
        AccountChips(ledger.activeAccounts.filter { it.type != AccountType.CARD }, account) { account = it }
        PrimaryButton("Mark as paid back", Modifier.fillMaxWidth()) { close(); vm.act("${split.person} paid you back") { paidBack(split, account) } }
    }
}
