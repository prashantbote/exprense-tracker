package com.example.expense_tracker_app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.data.Emi
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.domain.day
import com.example.expense_tracker_app.domain.dueBeforeSalary
import com.example.expense_tracker_app.domain.dueThisCycle
import com.example.expense_tracker_app.domain.emiGuess
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.shortfall
import com.example.expense_tracker_app.domain.toDate
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun PlanScreen(vm: AppViewModel, ledger: Ledger) {
    var picked by rememberSaveable { mutableLongStateOf(0L) }
    val goal = ledger.goals.firstOrNull { it.id == picked } ?: ledger.goals.firstOrNull()
    val progress = if (goal == null || goal.target == 0L) 0f else (goal.saved.toFloat() / goal.target).coerceIn(0f, 1f)
    ScenicPage(
        340,
        { PlanScene(progress, if (goal == null) "A trail up a mountain" else "Trail up a mountain, ${(progress * 100).toInt()} percent climbed towards ${goal.name}") },
        {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Savings goal", style = Type.bodyMedium); Grow(); SettingsButton { vm.settingsOpen = true }
            }
            Text(goal?.name ?: "Where to next?", Modifier.padding(top = 8.dp).fillMaxWidth(.65f).semantics { heading() }, style = Type.title, maxLines = 2)
            Text(if (goal == null) "Set a goal and climb\na little each month." else "${rupees(goal.saved)} saved\nof ${rupees(goal.target)}", style = Type.body)
        },
    ) {
        if (ledger.goals.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ledger.goals.forEach { g -> Chip(g.name, g.id == goal?.id) { picked = g.id } }
        }
        if (goal != null) {
            val due = goal.dueThisCycle(vm.today, ledger.salaryDay)
            SoftCard(color = Blue, padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(when { goal.saved >= goal.target -> "Goal reached"; due == 0L -> "This month is done"; else -> "Set aside this month" }, style = Type.small, color = Color.White)
                        Text(if (due > 0) rupees(due) else "by ${LocalDate.ofEpochDay(goal.date).format("MMM yyyy")}", style = Type.value, color = Color.White)
                    }
                    if (due > 0) AmberButton("Mark as done") { vm.panel = Panel.SetAside(goal) }
                }
            }
            Row { QuietButton("Edit goal") { vm.panel = Panel.EditGoal(goal) }; Grow(); QuietButton("Add another goal") { vm.panel = Panel.EditGoal(null) } }
        } else SoftCard(color = Blue, padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("The app works out the monthly amount and keeps it out of safe to spend.", Modifier.weight(1f).padding(end = 12.dp), style = Type.small, color = Color.White)
                AmberButton("Add goal") { vm.panel = Panel.EditGoal(null) }
            }
        }

        ledger.emiGuess()?.let { guess ->
            SoftCard(color = Amber, padding = PaddingValues(16.dp)) {
                Heading("Is ${guess.payee} an EMI?")
                Text("You paid about ${rupees(guess.amount)} two months in a row.", style = Type.small)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Yes, track it", false, AmberSoft) {
                        val next = YearMonth.from(vm.today).day(guess.day).let { if (it > vm.today) it else YearMonth.from(vm.today).plusMonths(1).day(guess.day) }
                        vm.panel = Panel.EditEmi(Emi(lender = guess.payee, amount = guess.amount, dueDay = guess.day, monthsLeft = 12, accountId = guess.accountId, nextDue = next.toEpochDay()))
                    }
                    Chip("No", false, AmberSoft) { vm.act("Won't ask about ${guess.payee} again") { notAnEmi(guess.payee) } }
                }
            }
        }

        val soon = ledger.dueBeforeSalary(vm.today)
        val later = ledger.emis.filter { it.active && it !in soon }
        SoftCard(padding = PaddingValues(16.dp, 14.dp, 16.dp, 4.dp)) {
            Row {
                Heading(if (ledger.salaryDay == 0) "Due this month" else "Due before salary"); Grow()
                Text(rupees(soon.sumOf { it.amount }), style = Type.heading)
            }
            if (soon.isEmpty()) Text("Nothing is due.", Modifier.padding(vertical = 8.dp), style = Type.small, color = Muted)
            soon.forEachIndexed { i, emi -> EmiRow(vm, ledger, emi, i == soon.lastIndex) }
            QuietButton("Add EMI or bill") { vm.panel = Panel.EditEmi(null) }
        }
        if (later.isNotEmpty()) SoftCard {
            Heading("Later")
            later.forEachIndexed { i, emi -> EmiRow(vm, ledger, emi, i == later.lastIndex) }
        }

        val owed = ledger.splits.filter { !it.paidBack }
        if (owed.isNotEmpty()) SoftCard {
            Row { Heading("Friends owe you"); Grow(); Text(rupees(owed.sumOf { it.share }), style = Type.heading) }
            owed.forEachIndexed { i, s ->
                val tx = ledger.transactions.firstOrNull { it.id == s.transactionId }
                MoneyRow("person", Sand, s.person, listOfNotNull(tx?.payee?.ifBlank { null }, tx?.time?.toDate()?.format("d MMM")).joinToString(", "), rupees(s.share), last = i == owed.lastIndex) { vm.panel = Panel.PaidBack(s) }
            }
        }
    }
}

@Composable
private fun EmiRow(vm: AppViewModel, ledger: Ledger, emi: Emi, last: Boolean) {
    val (icon, tint) = emiIcon(emi.lender)
    val short = ledger.shortfall(emi)
    val account = ledger.account(emi.accountId)?.label
    val late = emi.nextDue < vm.today.toEpochDay()
    val detail = when {
        late -> "Was due ${LocalDate.ofEpochDay(emi.nextDue).format("d MMM")}. Tap if paid"
        short > 0 -> "${LocalDate.ofEpochDay(emi.nextDue).format("d MMM")}, $account short by ${rupees(short)}"
        emi.monthsLeft != null -> "${LocalDate.ofEpochDay(emi.nextDue).format("d MMM")}, ${emi.monthsLeft} ${if (emi.monthsLeft == 1) "month" else "months"} left"
        else -> LocalDate.ofEpochDay(emi.nextDue).format("d MMM") + if (account != null) ", from $account" else ""
    }
    MoneyRow(icon, tint, emi.lender, detail, rupees(emi.amount), detailColor = if (short > 0 || late) More else Muted, detailBold = short > 0 || late, last = last) { vm.panel = Panel.PayEmi(emi) }
}
