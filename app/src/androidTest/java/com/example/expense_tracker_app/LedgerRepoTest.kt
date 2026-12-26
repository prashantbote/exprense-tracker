package com.example.expense_tracker_app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.expense_tracker_app.data.*
import com.example.expense_tracker_app.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class LedgerRepoTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepo
    private var hdfc = 0L
    private var sbi = 0L
    private var now = 0L
    private val minute = 60_000L

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        repo = LedgerRepo(db)
        repo.seed()
        hdfc = repo.saveAccount(Account(bank = "HDFC", last4 = "1234", balance = 42_000_00))
        sbi = repo.saveAccount(Account(bank = "SBI", last4 = "5678", balance = 10_000_00))
        now = System.currentTimeMillis() + minute
    }

    @After fun tearDown() = db.close()

    private fun sms(body: String, at: Long = now, sender: String = "VM-HDFCBK") = runBlocking { repo.record(SmsParser.parse(sender, body, at)!!) }
    private fun data() = runBlocking { repo.snapshot() }
    private fun balance(id: Long) = data().account(id)!!.balance

    @Test fun smsUpdatesBalanceAndCategory() {
        sms("Rs.340.00 debited from HDFC Bank A/c XX1234 on 26-12-26 to SWIGGY. UPI Ref 612345678901")
        val t = data().transactions.single()
        assertEquals("Food", data().category(t.categoryId)?.name)
        assertFalse(t.needsCheck)
        assertEquals(41_660_00L, balance(hdfc))
        assertTrue(data().account(hdfc)!!.estimated)
    }

    @Test fun samePaymentFromThreeSourcesIsCountedOnce() = runBlocking {
        repo.record(NotificationParser.parse("com.phonepe.app", "Paid", "You paid ₹120 to Ramesh K", now)!!)
        sms("Sent Rs.120.00\nFrom HDFC Bank A/C *1234\nTo RAMESH K\nOn 26/12/26\nRef 612345678902", now + minute)
        repo.record(Captured(120_00, TxType.DEBIT, now, Source.SCREENSHOT, "Ramesh K", reference = "612345678902", timeKnown = false, accountId = hdfc))
        assertEquals(1, data().transactions.size)
        assertEquals("612345678902", data().transactions.single().reference)
        assertEquals(41_880_00L, balance(hdfc))
    }

    @Test fun guessedAccountIsCorrectedByBankMessage() = runBlocking {
        repo.record(NotificationParser.parse("com.phonepe.app", "Paid", "You paid ₹180 to Uber", now)!!)
        assertEquals(41_820_00L, balance(hdfc))
        sms("Dear UPI user A/C X5678 debited by 180.0 on date 26Dec26 trf to UBER INDIA Refno 612345678903 -SBI", now + minute, "JD-SBIUPI")
        assertEquals(listOf(1L, 42_000_00L, 9_820_00L), listOf(data().transactions.size.toLong(), balance(hdfc), balance(sbi)))
    }

    @Test fun twoRealPaymentsStaySeparate() {
        sms("Rs.20.00 debited from HDFC Bank A/c XX1234 to CHAI POINT. UPI Ref 612345678911")
        sms("Rs.20.00 debited from HDFC Bank A/c XX1234 to CHAI POINT. UPI Ref 612345678912", now + minute)
        assertEquals(2, data().transactions.size)
    }

    @Test fun ownTransferIsNotSpending() {
        sms("Rs.5000.00 debited from HDFC Bank A/c XX1234 to PRASHANT. UPI Ref 612345678920")
        sms("Dear SBI User, your A/c X5678-credited by Rs.5000 on 26Dec26 transfer from PRASHANT Ref No 612345678920 -SBI", now + minute, "BZ-SBIUPI")
        assertEquals(setOf(TxKind.TRANSFER), data().transactions.map { it.kind }.toSet())
        assertEquals(listOf(37_000_00L, 15_000_00L), listOf(balance(hdfc), balance(sbi)))
        assertEquals(0L, data().spentOn(LocalDate.now()))
        runBlocking { repo.delete(data().transactions.first()) }
        assertEquals(listOf(0L, 42_000_00L, 10_000_00L), listOf(data().transactions.size.toLong(), balance(hdfc), balance(sbi)))
    }

    @Test fun cardPurchaseThenBill() = runBlocking {
        val card = repo.saveAccount(Account(bank = "HDFC", last4 = "9012", type = AccountType.CARD))
        now = System.currentTimeMillis() + minute
        sms("Spent Rs.2700 On HDFC Bank Card 9012 At AMAZON On 2026-12-26:13:05:11.Not You?")
        assertEquals(2_700_00L, data().account(card)!!.dues)
        sms("Rs.2700.00 debited from HDFC Bank A/c XX1234 to HDFC CREDIT CARD. UPI Ref 612345678930", now + minute)
        sms("Payment of Rs.2700.00 received towards your HDFC Bank Credit Card ending 9012 on 27-12-26", now + 60 * minute)
        assertEquals(0L, data().account(card)!!.dues)
        assertEquals(39_300_00L, balance(hdfc))
        assertEquals(1, data().transactions.count { it.kind == TxKind.EXPENSE })
        assertEquals(2, data().transactions.count { it.kind == TxKind.CARD_PAYMENT })
    }

    @Test fun atmMovesMoneyToCash() {
        sms("Rs.2000 withdrawn from A/c XX1234 at ATM ANDHERI on 26-12-26.")
        val cash = data().accounts.single { it.type == AccountType.CASH }
        assertEquals(listOf(40_000_00L, 2_000_00L), listOf(balance(hdfc), cash.balance))
        assertEquals(0L, data().spentOn(LocalDate.now()))
    }

    @Test fun emiIsMarkedPaidAndDeleteBringsItBack() = runBlocking {
        val due = LocalDate.now().toEpochDay()
        repo.saveEmi(Emi(lender = "Bike loan", amount = 4_500_00, dueDay = LocalDate.now().dayOfMonth, monthsLeft = 14, accountId = hdfc, nextDue = due))
        sms("Rs.4500.00 debited from HDFC Bank A/c XX1234 on 29-12-26 towards BAJAJ FINANCE. Avl bal: Rs.37,400.00")
        assertEquals(13, data().emis.single().monthsLeft)
        assertEquals(37_400_00L, balance(hdfc))
        assertFalse(data().account(hdfc)!!.estimated)
        repo.delete(data().transactions.single())
        assertEquals(14 to due, data().emis.single().let { it.monthsLeft to it.nextDue })
        // The bank already confirmed this balance, so deleting the row does not change it.
        assertEquals(37_400_00L, balance(hdfc))
    }

    @Test fun refundLinksToPayment() {
        sms("Rs.340.00 debited from HDFC Bank A/c XX1234 on 26-12-26 to SWIGGY. UPI Ref 612345678901")
        sms("Refund of Rs.340.00 from SWIGGY credited to HDFC Bank A/c XX1234 on 27-12-26", now + 5 * minute)
        val refund = data().transactions.single { it.kind == TxKind.REFUND }
        assertEquals(data().transactions.single { it.kind == TxKind.EXPENSE }.id, refund.linkedId)
        assertEquals(42_000_00L, balance(hdfc))
    }

    @Test fun payeeIsAskedOnce() = runBlocking {
        sms("Rs.120.00 debited from HDFC Bank A/c XX1234 to RAMESH K. UPI Ref 612345678941")
        sms("Rs.80.00 debited from HDFC Bank A/c XX1234 to RAMESH K. UPI Ref 612345678942", now + minute)
        assertEquals(2, data().transactions.count { it.needsCheck })
        repo.answer(data().transactions.first(), data().categories.first { it.name == "Friend" }.id, "Ramesh bhai")
        sms("Rs.60.00 debited from HDFC Bank A/c XX1234 to RAMESH K. UPI Ref 612345678943", now + 2 * minute)
        assertEquals(0, data().transactions.count { it.needsCheck })
        assertEquals(setOf("Ramesh bhai"), data().transactions.map { it.payee }.toSet())
    }

    @Test fun friendPaysBack() = runBlocking {
        val food = data().categories.first { it.name == "Food" }.id
        repo.addSpend(Transaction(accountId = hdfc, amount = 2_000_00, type = TxType.DEBIT, kind = TxKind.EXPENSE, payee = "Dinner", categoryId = food, time = now), listOf(SplitInput("Anita", 500_00), SplitInput("Ravi", 500_00)))
        assertEquals(1_000_00L, data().spentOn(LocalDate.now()))
        sms("Rs.500.00 credited to HDFC Bank A/c XX1234 on 26-12-26 from ANITA DESAI UPI 612345678950", now + minute)
        assertEquals(TxKind.REPAYMENT, data().transactions.first { it.type == TxType.CREDIT }.kind)
        assertEquals(listOf("Ravi"), data().splits.filter { !it.paidBack }.map { it.person })
        assertEquals(40_500_00L, balance(hdfc))
    }

    @Test fun unknownAccountWaitsForTheUser() = runBlocking {
        sms("INR 340.00 debited\nA/c no. XX4321\n26-12-26, 13:05:11\nUPI/P2M/612345678905/BLINKIT\nAxis Bank", sender = "AX-AXISBK")
        val found = data().accounts.single { it.status == AccountStatus.PENDING }
        assertEquals("Axis 4321", found.label)
        repo.saveAccount(found.copy(status = AccountStatus.IGNORED))
        assertNull(sms("INR 99.00 debited\nA/c no. XX4321\n26-12-26, 14:05:11\nUPI/P2M/612345678906/BLINKIT\nAxis Bank", now + minute, "AX-AXISBK"))
        assertEquals(1, data().transactions.size)
    }

    @Test fun olderPaymentDoesNotChangeConfirmedBalance() {
        sms("Rs.340.00 debited from HDFC Bank A/c XX1234 on 26-12-26 to SWIGGY. UPI Ref 612345678901", now - 60 * minute)
        assertEquals(42_000_00L, balance(hdfc))
    }

    @Test fun savingsAndUndo() = runBlocking {
        val goalDate = LocalDate.now().plusMonths(10).toEpochDay()
        repo.saveGoal(Goal(name = "Trip", target = 60_000_00, date = goalDate))
        val token = repo.undoable { repo.setAside(data().goals.single(), hdfc, 6_000_00) }
        assertEquals(listOf(6_000_00L, 36_000_00L), listOf(data().goals.single().saved, balance(hdfc)))
        assertTrue(repo.undo(token))
        assertEquals(listOf(0L, 42_000_00L), listOf(data().goals.single().saved, balance(hdfc)))
        sms("Rs.1.00 debited from HDFC Bank A/c XX1234 to SWIGGY. UPI Ref 612345678999")
        assertFalse(repo.undo(token))
        assertEquals(1, data().transactions.size)
    }

    @Test fun editingAmountMovesBalance() = runBlocking {
        sms("Rs.340.00 debited from HDFC Bank A/c XX1234 on 26-12-26 to SWIGGY. UPI Ref 612345678901")
        repo.edit(data().transactions.single().copy(amount = 300_00, accountId = sbi), null)
        assertEquals(listOf(42_000_00L, 9_700_00L), listOf(balance(hdfc), balance(sbi)))
    }
}
