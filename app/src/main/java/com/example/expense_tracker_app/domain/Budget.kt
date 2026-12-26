package com.example.expense_tracker_app.domain

import com.example.expense_tracker_app.data.Account
import com.example.expense_tracker_app.data.AccountType
import com.example.expense_tracker_app.data.Emi
import com.example.expense_tracker_app.data.Goal
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import com.example.expense_tracker_app.data.Transaction
import com.example.expense_tracker_app.data.TxKind
import com.example.expense_tracker_app.data.TxType
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Safe to spend = balance − EMIs and bills due before salary − unpaid card dues − savings still to set aside.
 * The day's amount is that total plus what was already spent today, shared over the days left.
 */
data class SafeToSpend(
    val balance: Long,
    val emisDue: Long,
    val cardDues: Long,
    val savings: Long,
    /** Money already saved for a goal that sits in a counted account. */
    val savedInCounted: Long,
    val spentToday: Long,
    val daysLeft: Int,
) {
    val untilSalary: Long get() = balance - emisDue - cardDues - savings - savedInCounted
    val forToday: Long get() = Math.floorDiv(untilSalary + spentToday, daysLeft.toLong())
    val leftToday: Long get() = forToday - spentToday
    val fractionLeft: Float get() = if (forToday <= 0) 0f else (leftToday.toFloat() / forToday).coerceIn(0f, 1f)
}

/** The next salary date after today. With no fixed date, the first of next month. */
fun nextSalary(today: LocalDate, salaryDay: Int): LocalDate {
    val day = if (salaryDay == 0) 1 else salaryDay
    val thisMonth = YearMonth.from(today).day(day)
    return if (thisMonth > today) thisMonth else YearMonth.from(today).plusMonths(1).day(day)
}

fun lastSalary(today: LocalDate, salaryDay: Int): LocalDate {
    val day = if (salaryDay == 0) 1 else salaryDay
    val thisMonth = YearMonth.from(today).day(day)
    return if (thisMonth <= today) thisMonth else YearMonth.from(today).minusMonths(1).day(day)
}

/** What to put away each month, in whole rupees rounded up, to reach the goal in time. */
fun Goal.monthly(today: LocalDate): Long {
    val left = target - saved
    if (left <= 0) return 0
    val months = ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.from(LocalDate.ofEpochDay(date))).coerceAtLeast(1)
    val perMonth = (left + months * 100 - 1) / (months * 100) * 100
    return minOf(perMonth, left)
}

fun Goal.dueThisCycle(today: LocalDate, salaryDay: Int): Long {
    val done = lastSetAside != null && lastSetAside >= lastSalary(today, salaryDay).toEpochDay()
    return if (done) 0 else monthly(today)
}

fun Ledger.dueBeforeSalary(today: LocalDate): List<Emi> {
    val salary = nextSalary(today, salaryDay).toEpochDay()
    return emis.filter { it.active && it.nextDue < salary }.sortedBy { it.nextDue }
}

/** The user's own part of a payment, after friends' shares are taken out. */
fun Ledger.ownShare(tx: Transaction): Long = tx.amount - splits.filter { it.transactionId == tx.id }.sumOf { it.share }

/** Spending on a day: own shares of real expenses. Transfers, EMIs, savings and card bills are not in it. */
fun Ledger.spentOn(day: LocalDate): Long =
    transactions.filter { it.kind == TxKind.EXPENSE && it.type == TxType.DEBIT && it.time.toDate() == day }.sumOf(::ownShare)

fun Ledger.safeToSpend(today: LocalDate = LocalDate.now()): SafeToSpend {
    val counted = activeAccounts.filter { it.counted }
    val countedIds = counted.map { it.id }.toSet()
    // Only spending that lowered a counted balance today is added back, so the day's amount stays put as money goes out.
    val spent = transactions
        .filter { it.kind == TxKind.EXPENSE && it.type == TxType.DEBIT && it.accountId in countedIds && it.time.toDate() == today }
        .sumOf(::ownShare)
    return SafeToSpend(
        balance = counted.filter { it.type != AccountType.CARD }.sumOf { it.balance },
        emisDue = dueBeforeSalary(today).sumOf { it.amount },
        cardDues = counted.sumOf { it.dues },
        savings = goals.sumOf { it.dueThisCycle(today, salaryDay) },
        savedInCounted = goals.filter { it.accountId in countedIds }.sumOf { it.saved },
        spentToday = spent,
        daysLeft = ChronoUnit.DAYS.between(today, nextSalary(today, salaryDay)).toInt().coerceAtLeast(1),
    )
}

/** How much the EMI's own account falls short by, counting earlier dues from the same account. Zero when it is fine. */
fun Ledger.shortfall(emi: Emi): Long {
    val account: Account = account(emi.accountId) ?: return 0
    if (account.type == AccountType.CARD) return 0
    val needed = emis.filter { it.active && it.accountId == emi.accountId && (it.nextDue < emi.nextDue || it.id == emi.id) }.sumOf { it.amount }
    return maxOf(0, needed - account.balance)
}

data class CategorySpend(val categoryId: Long?, val name: String, val amount: Long)

/** Spending by category in a month. Refunds lower their category, EMIs count as Bills. */
fun Ledger.spendByCategory(month: YearMonth, upToDay: Int = 31): List<CategorySpend> {
    val bills = categories.firstOrNull { it.name == "Bills" }?.id
    return transactions
        .filter { tx -> tx.time.toDate().let { YearMonth.from(it) == month && it.dayOfMonth <= upToDay } }
        .mapNotNull { tx ->
            when (tx.kind) {
                TxKind.EXPENSE -> tx.categoryId to ownShare(tx)
                TxKind.EMI -> (tx.categoryId ?: bills) to tx.amount
                TxKind.REFUND -> tx.categoryId to -tx.amount
                else -> null
            }
        }
        .groupBy({ it.first }, { it.second })
        .map { (id, amounts) -> CategorySpend(id, category(id)?.name ?: "Not sorted", amounts.sum()) }
        .filter { it.amount != 0L }
        .sortedByDescending { it.amount }
}

data class EmiGuess(val payee: String, val amount: Long, val day: Int, val accountId: Long?)

/** Two similar debits to the same payee about a month apart look like an EMI. Asked once per payee. */
fun Ledger.emiGuess(): EmiGuess? {
    val skip = setting(SettingKeys.NOT_EMI).orEmpty().split('\n').toSet()
    return transactions
        .filter { it.type == TxType.DEBIT && it.kind == TxKind.EXPENSE && it.amount >= 50_000 && it.payee.isNotBlank() }
        .groupBy { it.payee.uppercase() }
        .filterKeys { key -> key !in skip && emis.none { it.lender.uppercase() == key } }
        .firstNotNullOfOrNull { (_, list) ->
            list.sortedByDescending { it.time }.zipWithNext().firstOrNull { (new, old) ->
                val days = ChronoUnit.DAYS.between(old.time.toDate(), new.time.toDate())
                days in 26..35 && abs(new.amount - old.amount) * 50 <= new.amount
            }?.first
        }
        ?.let { EmiGuess(it.payee, it.amount, it.time.toDate().dayOfMonth, it.accountId) }
}
