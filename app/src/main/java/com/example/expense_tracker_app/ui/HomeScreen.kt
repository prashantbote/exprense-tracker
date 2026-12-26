package com.example.expense_tracker_app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.expense_tracker_app.data.Account
import com.example.expense_tracker_app.data.AccountStatus
import com.example.expense_tracker_app.data.AccountType
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.Transaction
import com.example.expense_tracker_app.data.TxKind
import com.example.expense_tracker_app.data.TxType
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.ownShare
import com.example.expense_tracker_app.domain.roundRupees
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.safeToSpend
import com.example.expense_tracker_app.domain.shortfall
import com.example.expense_tracker_app.domain.toDate
import java.time.LocalDate

/** A scene on top, its words over it, and a cream sheet rising over its foot. Scrolls as one page. */
@Composable
fun ScenicPage(sceneHeight: Int, scene: @Composable () -> Unit, header: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(Cream).verticalScroll(rememberScrollState())) {
        Box {
            scene()
            Column(Modifier.height(units(sceneHeight) + topInset()).fillMaxWidth().padding(top = topInset() + 14.dp, start = 24.dp, end = 14.dp, bottom = 14.dp), content = header)
            Column(
                Modifier.padding(top = units(sceneHeight) + topInset()).fillMaxWidth().background(Cream, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).padding(20.dp, 18.dp, 20.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
            )
        }
    }

fun iconFor(ledger: Ledger, tx: Transaction): Pair<String, Color> = when (tx.kind) {
    TxKind.TRANSFER, TxKind.CARD_PAYMENT -> "swap" to Ice
    TxKind.SAVINGS -> "goal" to Leaf
    TxKind.EMI -> emiIcon(tx.payee)
    TxKind.INCOME, TxKind.REPAYMENT -> "in" to Leaf
    else -> ledger.category(tx.categoryId).let { (it?.icon ?: "person") to tintFor(it?.icon) }
}

fun tintFor(icon: String?) = when (icon) { "bowl", "fun", "cart" -> Peach; "car", "bill", "book" -> Ice; "bag", "home", "health" -> Leaf; else -> Sand }

fun emiIcon(name: String): Pair<String, Color> = when {
    listOf("bike", "car", "vehicle", "scooter").any { name.contains(it, true) } -> "bike" to Peach
    listOf("rent", "home", "house", "flat").any { name.contains(it, true) } -> "home" to Leaf
    else -> "bill" to Ice
}

@Composable
fun TransactionRow(ledger: Ledger, tx: Transaction, withAccount: Boolean, last: Boolean, onClick: () -> Unit) {
    val (icon, tint) = iconFor(ledger, tx)
    val account = ledger.account(tx.accountId)?.label
    val what = when {
        tx.needsCheck -> "Who is this?"
        tx.kind == TxKind.EXPENSE -> ledger.category(tx.categoryId)?.name ?: "Not sorted"
        else -> tx.kind.label
    }
    val share = ledger.ownShare(tx)
    val detail = listOfNotNull(what, account?.takeIf { withAccount }, if (share != tx.amount) "your part of ${rupees(tx.amount)}" else null).joinToString(", ")
    MoneyRow(
        icon, tint, tx.payee.ifBlank { "Payment" }, detail, (if (tx.type == TxType.CREDIT) "+" else "") + rupees(share),
        detailColor = if (tx.needsCheck) More else Muted, detailBold = tx.needsCheck, amountColor = if (tx.type == TxType.CREDIT) Less else Ink, last = last, onClick = onClick,
    )
}

/** A bank found in a message. Asked once; ignoring it is remembered too. */
@Composable
fun NewAccountCard(vm: AppViewModel, account: Account) = SoftCard(Modifier.fillMaxWidth(), Amber, padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
    Heading("New account found: ${account.label}")
    Text("Is this yours? Add it to track its balance.", style = Type.small)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Add it", false, AmberSoft) { vm.panel = Panel.EditAccount(account) }
        Chip("Not mine", false, AmberSoft) { vm.act("${account.label} will be ignored") { saveAccount(account.copy(status = AccountStatus.IGNORED)) } }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, ledger: Ledger) {
    val safe = ledger.safeToSpend(vm.today)
    val over = safe.leftToday < 0
    ScenicPage(
        402,
        { HomeScene(safe.fractionLeft, "Sun over the mountains. It sinks as today's money is spent; ${(safe.fractionLeft * 100).toInt()} percent is left.") },
        {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(vm.today.format("EEEE, d MMMM"), style = Type.bodyMedium); Grow(); SettingsButton { vm.settingsOpen = true }
            }
            Column(Modifier.padding(top = 14.dp).clickable(onClickLabel = "See how this is worked out", role = Role.Button) { vm.panel = Panel.SafeDetails }) {
                Text(if (over) "Over today's amount by" else "Left to spend today", style = Type.heading.copy(fontWeight = Type.bodyMedium.fontWeight))
                BasicText(
                    roundRupees(if (over) -safe.leftToday else safe.leftToday), Modifier.fillMaxWidth(.8f).semantics { heading() },
                    style = Type.hero.copy(color = Ink), maxLines = 1, autoSize = TextAutoSize.StepBased(24.sp, 56.sp),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(end = 10.dp)) {
                Text("${rupees(safe.spentToday)} spent", style = Type.bodyMedium, color = Color.White); Grow()
                Text("${roundRupees(maxOf(0, safe.forToday))} for today", style = Type.bodyMedium, color = Color.White)
            }
        },
    ) {
        val money = ledger.activeAccounts.filter { it.type != AccountType.CARD }
        val next = ledger.emis.filter { it.active }.minByOrNull { it.nextDue }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard(Modifier.weight(1f).fillMaxHeight(), Blue, onClick = { vm.panel = Panel.Accounts }) {
                Text("Balance" + if (money.any { it.estimated }) ", estimated" else "", style = Type.caption, color = Color.White)
                Text(rupees(money.sumOf { it.balance }), style = Type.value, color = Color.White, maxLines = 1)
                Text("in ${money.size} ${if (money.size == 1) "account" else "accounts"}", style = Type.caption, color = Color.White)
            }
            if (next != null) {
                val days = (next.nextDue - vm.today.toEpochDay()).toInt()
                val short = ledger.shortfall(next)
                SoftCard(Modifier.weight(1f).fillMaxHeight(), Amber, onClick = { vm.tab = Tab.PLAN }) {
                    Text(next.lender, style = Type.caption, maxLines = 1)
                    Text(rupees(next.amount), style = Type.value, maxLines = 1)
                    Text(
                        if (short > 0 && days in 0..7) "short by ${rupees(short)}" else when { days < 0 -> "was due ${-days}d ago"; days == 0 -> "due today"; days == 1 -> "due tomorrow"; else -> "due in $days days" },
                        style = Type.caption,
                    )
                }
            } else SoftCard(Modifier.weight(1f).fillMaxHeight(), Amber, onClick = { vm.panel = Panel.EditEmi(null) }) {
                Text("EMIs and bills", style = Type.caption); Text("Add one", style = Type.value); Text("to keep it safe", style = Type.caption)
            }
        }
        ledger.accounts.filter { it.status == AccountStatus.PENDING }.forEach { NewAccountCard(vm, it) }
        val list = ledger.transactions.filter { it.time.toDate() == vm.today }
        SoftCard {
            Heading("Today")
            if (list.isEmpty()) Text("Nothing recorded yet. Tap + to add a payment.", Modifier.padding(vertical = 10.dp), style = Type.small, color = Muted)
            list.forEachIndexed { i, tx -> TransactionRow(ledger, tx, false, i == list.lastIndex) { vm.panel = Panel.Edit(tx) } }
        }
    }
}

fun dayTitle(day: LocalDate, today: LocalDate) = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(if (day.year == today.year) "EEE, d MMMM" else "d MMMM yyyy")
}
