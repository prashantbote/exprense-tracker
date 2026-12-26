package com.example.expense_tracker_app

import com.example.expense_tracker_app.data.*
import com.example.expense_tracker_app.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class BudgetTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun at(d: LocalDate) = d.atMillis(LocalTime.NOON)
    private fun epoch(m: Int, d: Int, y: Int = 2026) = LocalDate.of(y, m, d).toEpochDay()
    private fun spend(id: Long, amount: Long, day: LocalDate = today, kind: TxKind = TxKind.EXPENSE, category: Long? = 1, payee: String = "Swiggy") =
        Transaction(id, 1, amount, if (kind == TxKind.REFUND) TxType.CREDIT else TxType.DEBIT, kind, payee, category, at(day))

    /** The worked example in the plan: ₹42,000 with 10 days to salary. */
    private val plan = Ledger(
        accounts = listOf(Account(1, "HDFC", "1234", balance = 42_000_00), Account(2, "HDFC", "9012", AccountType.CARD, balance = -4_000_00)),
        categories = listOf(Category(1, "Food", "bowl"), Category(2, "Bills", "bill")),
        emis = listOf(
            Emi(1, "Bike loan", 4_500_00, 29, 14, 1, epoch(12, 29)),
            Emi(2, "Rent", 5_000_00, 1, null, 1, epoch(1, 1, 2027)),
            Emi(3, "Phone", 2_500_00, 2, 5, 1, epoch(1, 2, 2027)),
            Emi(4, "After salary", 9_999_00, 7, 5, 1, epoch(1, 7, 2027)),
            Emi(5, "Finished", 9_999_00, 29, 0, 1, epoch(12, 29)),
        ),
        goals = listOf(Goal(1, "Ladakh trip", 60_000_00, epoch(10, 1, 2027))),
        settings = listOf(Setting(SettingKeys.SALARY_DAY, "5")),
    )

    @Test fun workedExample() {
        val s = plan.safeToSpend(today)
        assertEquals(listOf(12_000_00L, 4_000_00L, 6_000_00L, 20_000_00L, 10L, 2_000_00L), listOf(s.emisDue, s.cardDues, s.savings, s.untilSalary, s.daysLeft.toLong(), s.forToday))
    }

    @Test fun fallsAsTheUserSpends() {
        val after = plan.copy(accounts = listOf(plan.accounts[0].copy(balance = 41_360_00), plan.accounts[1]), transactions = listOf(spend(1, 640_00)))
        val s = after.safeToSpend(today)
        assertEquals(2_000_00L, s.forToday)
        assertEquals(1_360_00L, s.leftToday)
        assertEquals(0.68f, s.fractionLeft, 0.001f)
    }

    @Test fun groupPaymentCountsOwnShareOnly() {
        val l = plan.copy(
            transactions = listOf(spend(1, 2_000_00)),
            splits = listOf("A", "B", "C").mapIndexed { i, p -> Split(i + 1L, 1, p, 500_00) },
        )
        assertEquals(500_00L, l.spentOn(today))
        assertEquals(500_00L, l.spendByCategory(YearMonth.from(today)).single().amount)
    }

    @Test fun savingsInCountedAccountStayReserved() {
        val l = plan.copy(goals = listOf(Goal(1, "Trip", 60_000_00, epoch(10, 1, 2027), 18_000_00, 1, today.toEpochDay())))
        val s = l.safeToSpend(today)
        assertEquals(0L, s.savings)
        assertEquals(18_000_00L, s.savedInCounted)
    }

    @Test fun shortfallIsPerAccount() {
        val l = plan.copy(accounts = listOf(plan.accounts[0].copy(balance = 7_000_00), Account(3, "SBI", "5678", balance = 90_000_00)))
        assertEquals(0L, l.shortfall(l.emis[0]))
        assertEquals(2_500_00L, l.shortfall(l.emis[1]))
    }

    @Test fun salaryDates() {
        assertEquals(LocalDate.of(2027, 1, 5), nextSalary(today, 5))
        assertEquals(LocalDate.of(2027, 2, 28), nextSalary(LocalDate.of(2027, 1, 31), 31))
        assertEquals(LocalDate.of(2027, 1, 1), nextSalary(today, 0))
        assertEquals(LocalDate.of(2026, 12, 5), lastSalary(today, 5))
        assertEquals(today, lastSalary(today, 26))
    }

    @Test fun refundLowersCategory() {
        val l = plan.copy(transactions = listOf(spend(1, 500_00), spend(2, 200_00, kind = TxKind.REFUND), spend(3, 4_500_00, kind = TxKind.EMI, category = null)))
        assertEquals(listOf("Bills" to 4_500_00L, "Food" to 300_00L), l.spendByCategory(YearMonth.from(today)).map { it.name to it.amount })
    }

    @Test fun emiGuessNeedsTwoSimilarMonths() {
        val two = listOf(spend(1, 3_000_00, today, payee = "Bajaj Finance"), spend(2, 3_000_00, today.minusDays(30), payee = "Bajaj Finance"))
        assertEquals("Bajaj Finance", plan.copy(transactions = two).emiGuess()?.payee)
        assertNull(plan.copy(transactions = two.take(1)).emiGuess())
        assertNull(plan.copy(transactions = two, settings = listOf(Setting(SettingKeys.NOT_EMI, "BAJAJ FINANCE"))).emiGuess())
    }

    @Test fun moneyText() {
        assertEquals(listOf("₹1,20,500", "₹999", "₹12,345.05", "−₹40"), listOf(12_050_000L, 99_900L, 1_234_505L, -4_000L).map(::rupees))
        assertEquals(listOf(136050L, null, null, null), listOf("1,360.50", "abc", "-5", "1.234").map(::parsePaise))
    }

    @Test fun backupOpensOnlyWithThePassword() {
        val salt = java.util.Base64.getEncoder().encodeToString(ByteArray(16) { 7 })
        val key = Crypto.derive("right one", ByteArray(16) { 7 }, 1000).copyOfRange(32, 64)
        val file = BackupFile.write(BackupContent("A", "a@b.c", 1, plan), key, salt, 1000)
        assertEquals(plan, BackupFile.read(file, "right one").ledger)
        assertThrows(BackupException::class.java) { BackupFile.read(file, "wrong one") }
        assertThrows(BackupException::class.java) { BackupFile.read("hello".toByteArray(), "right one") }
        assertFalse(file.decodeToString().contains("a@b.c"))
    }
}
