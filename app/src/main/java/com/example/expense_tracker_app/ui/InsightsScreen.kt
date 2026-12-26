package com.example.expense_tracker_app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.roundRupees
import com.example.expense_tracker_app.domain.rupees
import com.example.expense_tracker_app.domain.spendByCategory
import com.example.expense_tracker_app.domain.toDate
import java.time.YearMonth
import kotlin.math.abs

@Composable
fun InsightsScreen(vm: AppViewModel, ledger: Ledger) {
    var back by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(vm.today).minusMonths(back.toLong())
    val current = back == 0
    val name = month.atDay(1).format(if (month.year == vm.today.year) "MMMM" else "MMMM yyyy")
    val before = month.minusMonths(1)
    val beforeName = before.atDay(1).format("MMMM")
    // This month is compared with the same days of last month, so a half-finished month is judged fairly.
    val upTo = if (current && vm.today.dayOfMonth < month.lengthOfMonth()) vm.today.dayOfMonth else 31
    val now = ledger.spendByCategory(month)
    val then = ledger.spendByCategory(before, upTo)
    val total = now.sumOf { it.amount }
    val change = total - then.sumOf { it.amount }
    val shown = now.filter { it.amount > 0 }
    val trees = if (shown.size <= 5) shown.map { Tree(it.name, roundRupees(it.amount), it.amount) } else {
        shown.take(4).map { Tree(it.name, roundRupees(it.amount), it.amount) } + shown.drop(4).sumOf { it.amount }.let { Tree("Rest", roundRupees(it), it) }
    }
    val firstMonth = ledger.transactions.lastOrNull()?.let { YearMonth.from(it.time.toDate()) } ?: month
    ScenicPage(
        388,
        { InsightsScene(trees, "$name spending by category: " + shown.joinToString { "${it.name} ${rupees(it.amount)}" }) },
        {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (current) "$name so far" else name, style = Type.bodyMedium)
                if (month > firstMonth) IconButton({ back++ }) { Glyph("back", "Month before", 18.dp) }
                if (!current) IconButton({ back-- }) { Glyph("forward", "Month after", 18.dp) }
                Grow(); SettingsButton { vm.settingsOpen = true }
            }
            Text(roundRupees(total), Modifier.padding(top = 4.dp).semantics { heading() }, style = Type.big, maxLines = 1)
            if (then.isNotEmpty()) Text(
                when { change == 0L -> "Same as $beforeName"; else -> "${rupees(abs(change))} ${if (change < 0) "less" else "more"} than ${if (upTo < 31) "this point in $beforeName" else beforeName}" },
                style = Type.body,
            )
        },
    ) {
        if (shown.isEmpty()) SoftCard(Modifier.fillMaxWidth()) {
            Heading("A clear view so far"); Text("Trees grow here as spending is recorded.", style = Type.small, color = Muted)
        }
        val changes = (now + then).map { it.name }.distinct().map { n -> n to ((now.firstOrNull { it.name == n }?.amount ?: 0) - (then.firstOrNull { it.name == n }?.amount ?: 0)) }.filter { it.second != 0L }.sortedByDescending { it.second }
        if (then.isNotEmpty() && changes.isNotEmpty()) SoftCard(padding = PaddingValues(18.dp, 14.dp, 18.dp, 6.dp)) {
            Heading("Compared with $beforeName")
            changes.forEach { (category, diff) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                    val color = if (diff > 0) More else Less
                    Text(category, style = Type.body); Grow()
                    Glyph(if (diff > 0) "up" else "down", size = 16.dp, tint = color, stroke = 2.6f)
                    Text("${rupees(abs(diff))} ${if (diff > 0) "more" else "less"}", Modifier.padding(start = 8.dp), style = Type.bodyBold, color = color)
                }
            }
        }
        shown.firstOrNull()?.let { top ->
            SoftCard(Modifier.fillMaxWidth(), Amber, PaddingValues(18.dp, 14.dp)) {
                Text("${top.name} is your biggest spend", style = Type.bodyBold)
                Text("${top.amount * 100 / shown.sumOf { it.amount }}% of ${if (current) "this month" else name}", style = Type.small)
            }
        }
        if (shown.isNotEmpty()) SoftCard {
            Heading("All categories")
            shown.forEachIndexed { i, c ->
                val category = ledger.category(c.categoryId)
                MoneyRow(category?.icon ?: "person", tintFor(category?.icon), c.name, "${c.amount * 100 / shown.sumOf { it.amount }}%", rupees(c.amount), last = i == shown.lastIndex)
            }
        }
    }
}
