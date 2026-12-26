package com.example.expense_tracker_app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.Transaction
import com.example.expense_tracker_app.data.TxKind
import com.example.expense_tracker_app.domain.digits
import com.example.expense_tracker_app.domain.ownShare
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.toDate

private fun matches(ledger: Ledger, tx: Transaction, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim()
    val number = q.replace(",", "").replace("₹", "")
    return tx.payee.contains(q, true) || tx.note.contains(q, true) || ledger.category(tx.categoryId)?.name?.contains(q, true) == true ||
        (number.isNotEmpty() && number.all { it.isDigit() || it == '.' } && digits(tx.amount).replace(",", "").startsWith(number)) || tx.reference?.contains(q, true) == true
}

@Composable
fun TransactionsScreen(vm: AppViewModel, ledger: Ledger) {
    var query by rememberSaveable { mutableStateOf("") }
    val toCheck = ledger.transactions.filter { it.needsCheck }
    val filter = vm.filter.takeIf { it != -1L || toCheck.isNotEmpty() }
    val days = remember(ledger, query, filter) {
        ledger.transactions.filter { (filter == null || (if (filter == -1L) it.needsCheck else it.accountId == filter)) && matches(ledger, it, query) }.groupBy { it.time.toDate() }.toList()
    }
    Box(Modifier.fillMaxSize()) {
        HillsScene(Modifier.fillMaxSize())
        Column(Modifier.statusBarsPadding().padding(top = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 14.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Transactions", Modifier.semantics { heading() }, style = Type.screen); Grow(); SettingsButton { vm.settingsOpen = true }
            }
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(48.dp).background(Color.White, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Glyph("search", size = 20.dp, tint = Muted)
                BasicTextField(
                    query, { query = it }, Modifier.weight(1f).semantics { contentDescription = "Search a name or amount" }, textStyle = Type.body.copy(color = Ink), singleLine = true, cursorBrush = SolidColor(Blue),
                    decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search a name or amount", style = Type.body, color = Muted); inner() } },
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("All", filter == null) { vm.filter = null }
                if (toCheck.isNotEmpty()) Chip("${toCheck.size} to check", filter == -1L) { vm.filter = -1L }
                ledger.activeAccounts.forEach { a -> Chip(if (ledger.activeAccounts.count { it.bank == a.bank } > 1) a.label else a.bank, filter == a.id) { vm.filter = a.id } }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 14.dp, 20.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                toCheck.firstOrNull()?.takeIf { query.isBlank() }?.let { tx -> item("question") { QuestionCard(vm, ledger, tx) } }
                if (days.isEmpty()) item("empty") {
                    SoftCard(Modifier.fillMaxWidth()) {
                        Heading(if (ledger.transactions.isEmpty()) "No transactions yet" else "Nothing matches")
                        Text(if (ledger.transactions.isEmpty()) "Payments appear here as they are recorded. Tap + to add one yourself." else "Try another name, amount or account.", style = Type.small, color = Muted)
                    }
                }
                items(days, key = { it.first.toEpochDay() }) { (day, list) ->
                    SoftCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Heading(dayTitle(day, vm.today)); Grow()
                            Text(rupees(list.filter { it.kind == TxKind.EXPENSE || it.kind == TxKind.EMI }.sumOf(ledger::ownShare)), style = Type.small, color = Muted)
                        }
                        list.forEachIndexed { i, tx -> TransactionRow(ledger, tx, true, i == list.lastIndex) { vm.panel = Panel.Edit(tx) } }
                    }
                }
            }
        }
    }
}

/** Asked once per payee. The answer settles past and future payments to the same name. */
@Composable
private fun QuestionCard(vm: AppViewModel, ledger: Ledger, tx: Transaction) = SoftCard(Modifier.fillMaxWidth(), Amber, PaddingValues(16.dp, 14.dp, 16.dp, 16.dp)) {
    Heading(if (tx.payee.isBlank()) "What was ${rupees(tx.amount)} for?" else "Who is ${tx.payee}?")
    val day = tx.time.toDate()
    val from = ledger.account(tx.accountId)?.let { " from ${it.label}" }.orEmpty()
    Text("You paid ${rupees(tx.amount)} ${dayTitle(day, vm.today).let { if (it == "Today" || it == "Yesterday") it.lowercase() else "on $it" }}$from", style = Type.small)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Friend", "Food", "Home").forEach { name ->
            val category = ledger.categories.firstOrNull { it.name == name } ?: return@forEach
            Answer(name, Modifier.weight(1f)) { vm.act("${tx.payee.ifBlank { "Payment" }} saved as $name") { answer(tx, category.id) } }
        }
        Answer("Other", Modifier.weight(1f)) { vm.panel = Panel.Categories(tx) }
    }
}

@Composable
private fun Answer(text: String, modifier: Modifier, onClick: () -> Unit) = androidx.compose.material3.Button(
    onClick, modifier.height(44.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp),
    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = AmberSoft, contentColor = Ink),
) { Text(text, style = Type.smallMedium, maxLines = 1) }
