package com.example.expense_tracker_app

import com.example.expense_tracker_app.data.Source
import com.example.expense_tracker_app.data.TxType
import com.example.expense_tracker_app.domain.Captured
import com.example.expense_tracker_app.domain.Categorizer
import com.example.expense_tracker_app.domain.Hint
import com.example.expense_tracker_app.domain.NotificationParser
import com.example.expense_tracker_app.domain.ScreenshotParser
import com.example.expense_tracker_app.domain.SmsParser
import com.example.expense_tracker_app.domain.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ParserTest {
    private fun sms(sender: String, body: String) = SmsParser.parse(sender, body, 0)
    private fun check(c: Captured?, amount: Long, type: TxType, bank: String?, last4: String?, payee: String, ref: String?) {
        assertEquals(listOf(amount, type, bank, last4, payee, ref), listOf(c?.amount, c?.type, c?.bank, c?.last4, c?.payee, c?.reference))
    }

    @Test fun sampleFromPlan() = check(
        sms("VM-HDFCBK", "Rs.340.00 debited from HDFC Bank A/c XX1234 on 26-12-26 to SWIGGY. UPI Ref 612345678901"),
        34000, TxType.DEBIT, "HDFC", "1234", "Swiggy", "612345678901",
    )

    @Test fun hdfcSent() = check(
        sms("AD-HDFCBK-S", "Sent Rs.120.00\nFrom HDFC Bank A/C *1234\nTo RAMESH K\nOn 26/12/26\nRef 612345678902\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808"),
        12000, TxType.DEBIT, "HDFC", "1234", "Ramesh K", "612345678902",
    )

    @Test fun sbiWithoutRupeeSign() = check(
        sms("JD-SBIUPI-S", "Dear UPI user A/C X5678 debited by 180.0 on date 26Dec26 trf to UBER INDIA Refno 612345678903. If not u? call 1800111109. -SBI"),
        18000, TxType.DEBIT, "SBI", "5678", "Uber India", "612345678903",
    )

    @Test fun iciciDebitNamesTheOtherSide() = check(
        sms("VK-ICICIT", "ICICI Bank Acct XX123 debited for Rs 240.00 on 26-Dec-26; ZOMATO credited. UPI:612345678904. Call 18002662 for dispute."),
        24000, TxType.DEBIT, "ICICI", "123", "Zomato", "612345678904",
    )

    @Test fun axisSlashFormat() = check(
        sms("AX-AXISBK", "INR 340.00 debited\nA/c no. XX4321\n26-12-26, 13:05:11\nUPI/P2M/612345678905/BLINKIT\nNot you? SMS BLOCKUPI Cust ID to 919951860002\nAxis Bank"),
        34000, TxType.DEBIT, "Axis", "4321", "Blinkit", "612345678905",
    )

    @Test fun credits() {
        check(
            sms("VM-HDFCBK", "Credit Alert!\nRs.500.00 credited to HDFC Bank A/c XX1234 on 26-12-26 from VPA ramesh.k@okhdfcbank (UPI 612345678906)"),
            50000, TxType.CREDIT, "HDFC", "1234", "Ramesh K", "612345678906",
        )
        check(
            sms("BZ-SBIUPI", "Dear SBI User, your A/c X5678-credited by Rs.750 on 26Dec26 transfer from ANITA DESAI Ref No 612345678907 -SBI"),
            75000, TxType.CREDIT, "SBI", "5678", "Anita Desai", "612345678907",
        )
    }

    @Test fun availableBalanceIsNotTheAmount() {
        val c = sms("VM-HDFCBK", "Rs.4500.00 debited from HDFC Bank A/c XX1234 on 29-12-26 towards BAJAJ FINANCE. Avl bal: Rs.36,860.50")!!
        assertEquals(450000L, c.amount)
        assertEquals(3686050L, c.availableBalance)
        val salary = sms("VM-HDFCBK", "Update! INR 65,000.00 deposited in HDFC Bank A/c XX1234 on 05-JAN-27 for SALARY.Avl bal INR 1,06,360.00.")!!
        assertEquals(listOf(6500000L, TxType.CREDIT, 10636000L), listOf(salary.amount, salary.type, salary.availableBalance))
    }

    @Test fun cards() {
        val c = sms("VM-HDFCBK", "Spent Rs.2700 On HDFC Bank Card 9012 At AMAZON On 2026-12-26:13:05:11.Not You?")!!
        assertTrue(c.isCard)
        check(c, 270000, TxType.DEBIT, "HDFC", "9012", "Amazon", null)
        val i = sms("VM-ICICIT", "INR 799.00 spent using ICICI Bank Card XX3003 on 26-Dec-26 on NETFLIX. Avl Limit: INR 1,20,000.00.")!!
        assertEquals(listOf(true, "Netflix", null), listOf(i.isCard, i.payee, i.availableBalance))
        val bill = sms("VM-HDFCBK", "Payment of Rs.4000.00 received towards your HDFC Bank Credit Card ending 9012 on 27-12-26")!!
        assertEquals(listOf(Hint.CARD_BILL, TxType.CREDIT, "9012"), listOf(bill.hint, bill.type, bill.last4))
    }

    @Test fun atmAndRefund() {
        assertEquals(Hint.ATM, sms("VM-HDFCBK", "Rs.2000 withdrawn from A/c XX1234 at ATM ANDHERI on 26-12-26. Avl bal Rs.39,360")!!.hint)
        val r = sms("VM-HDFCBK", "Refund of Rs.340.00 from SWIGGY credited to HDFC Bank A/c XX1234 on 27-12-26")!!
        assertEquals(listOf(Hint.REFUND, TxType.CREDIT, "Swiggy"), listOf(r.hint, r.type, r.payee))
        val f = sms("VM-HDFCBK", "UPI txn of Rs.90.00 failed. Amount has been reversed to A/c XX1234")!!
        assertEquals(TxType.CREDIT, f.type)
    }

    @Test fun ignored() {
        listOf(
            "123456 is your OTP for payment of Rs.340 at SWIGGY on HDFC Bank Card 9012. Do not share it.",
            "Pre-approved personal loan of Rs.5,00,000 from HDFC Bank! Apply now.",
            "Rs.4500 will be debited from HDFC Bank A/c XX1234 on 29-12-26 for BAJAJ mandate",
            "Your UPI payment of Rs.340 from HDFC Bank A/c XX1234 to SWIGGY has failed.",
            "RAMESH has requested Rs.500 from you on UPI. HDFC Bank",
            "Your HDFC Bank Credit Card XX9012 statement is ready. Total due Rs.4000, min amount Rs.200",
            "Hi, lunch at 1? I paid 200 yesterday",
        ).forEach { assertNull(it, sms("VM-HDFCBK".takeIf { _ -> !it.startsWith("Hi") } ?: "FRIEND", it)) }
    }

    @Test fun notifications() {
        fun n(title: String, text: String, pkg: String = "com.phonepe.app") = NotificationParser.parse(pkg, title, text, 0)
        assertEquals(listOf(12000L, TxType.DEBIT, "Ramesh K"), n("Payment successful", "You paid ₹120 to Ramesh K").let { listOf(it?.amount, it?.type, it?.payee) })
        assertEquals(listOf(50000L, TxType.CREDIT, "Anita Desai"), n("Anita Desai paid you ₹500", "Tap to view").let { listOf(it?.amount, it?.type, it?.payee) })
        assertEquals(listOf(5000L, TxType.CREDIT, "Ravi"), n("Money received", "Received ₹50 from Ravi").let { listOf(it?.amount, it?.type, it?.payee) })
        assertNull(n("Ramesh requested ₹500", "Pay now"))
        assertNull(n("You won ₹20 cashback", "Scratch card"))
        assertNull(n("Chat", "You paid ₹120 to Ramesh", "com.whatsapp"))
    }

    @Test fun gpayScreenshot() {
        val s = ScreenshotParser.parse("To Ramesh K\n+91 98765 43210\n₹120\nCompleted\n26 Dec 2026, 1:05 pm\nHDFC Bank 1234\nUPI transaction ID\n612345678902\nTo: RAMESH K")
        assertEquals(listOf(12000L, "Ramesh K", "612345678902", "1234", false, false), listOf(s.amount, s.payee, s.reference, s.last4, s.incoming, s.notFinished))
        assertEquals(LocalDate.of(2026, 12, 26), s.time!!.toDate())
    }

    @Test fun phonePeScreenshot() {
        val s = ScreenshotParser.parse("Transaction Successful\n01:05 pm on 26 Dec 2026\nPaid to\nSharma Medical\n₹1,250\nDebited from\nXXXXXX5678\nUTR: 612345678909")
        assertEquals(listOf(125000L, "Sharma Medical", "612345678909", "5678"), listOf(s.amount, s.payee, s.reference, s.last4))
        assertTrue(ScreenshotParser.parse("Payment Failed\n₹1,250").notFinished)
    }

    @Test fun categories() {
        assertEquals(
            listOf("Food", "Travel", "Groceries", "Health", "Travel", "Food", null),
            listOf("Swiggy", "Uber India", "BigBasket", "Sharma Medical", "HP Petrol Pump", "Chai with team", "Ramesh K").map(Categorizer::guess),
        )
    }

    @Test fun sourceIsKept() = assertEquals(Source.SMS, sms("VM-HDFCBK", "Rs.1 debited from A/c XX1234 to X Y. UPI Ref 612345678901")!!.source)
}
