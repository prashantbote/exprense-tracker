package com.example.expense_tracker_app.domain

import com.example.expense_tracker_app.data.Source
import com.example.expense_tracker_app.data.TxType

enum class Hint { NONE, ATM, CARD_BILL, REFUND }

/** A payment read from a message, an app alert or a screenshot, before it is matched to anything saved. */
data class Captured(
    val amount: Long,
    val type: TxType,
    val time: Long,
    val source: Source,
    val payee: String = "",
    val bank: String? = null,
    val last4: String? = null,
    val isCard: Boolean = false,
    val reference: String? = null,
    val availableBalance: Long? = null,
    val hint: Hint = Hint.NONE,
    /** False when a screenshot shows no time, so duplicates are searched over the whole day. */
    val timeKnown: Boolean = true,
    /** Set when the user picked these on the confirm card. */
    val accountId: Long? = null,
    val categoryId: Long? = null,
)

private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

private const val NUM = """(\d[\d,]*(?:\.\d{1,2})?)"""

/** Names with a small word list kept in capitals; everything else in Title Case. */
fun displayName(raw: String): String = raw.trim().split(Regex("\\s+")).joinToString(" ") { w ->
    if (w.any { it.isLowerCase() } && w.any { it.isUpperCase() }) w
    else if (w.uppercase() in setOf("HDFC", "SBI", "ICICI", "LIC", "KFC", "IRCTC", "ATM", "EMI", "BP", "HP")) w.uppercase()
    else w.lowercase().replaceFirstChar { it.uppercase() }
}

object SmsParser {
    private val senderBanks = listOf(
        "SBICRD" to "SBI", "SBI" to "SBI", "HDFC" to "HDFC", "ICICI" to "ICICI", "AXIS" to "Axis", "KOTAK" to "Kotak",
        "PNB" to "PNB", "BOB" to "Bank of Baroda", "CANB" to "Canara", "CNRB" to "Canara", "UNIONB" to "Union Bank", "UBOI" to "Union Bank",
        "IDFC" to "IDFC First", "YESB" to "Yes Bank", "INDUS" to "IndusInd", "FEDB" to "Federal", "FEDER" to "Federal",
        "IDBI" to "IDBI", "AUBANK" to "AU Bank", "AUBL" to "AU Bank", "RBL" to "RBL", "BOI" to "Bank of India",
        "CENTB" to "Central Bank", "CBOI" to "Central Bank", "IOB" to "IOB", "INDBNK" to "Indian Bank", "BANDHN" to "Bandhan",
        "HSBC" to "HSBC", "AIRBNK" to "Airtel Bank",
    )
    private val bodyBanks = listOf(
        rx("""\bHDFC\b""") to "HDFC", rx("""\bICICI\b""") to "ICICI", rx("""\bSBI\b|State Bank of India""") to "SBI", rx("""\bAxis\b""") to "Axis",
        rx("""\bKotak\b""") to "Kotak", rx("""\bPNB\b|Punjab National""") to "PNB", rx("""Bank of Baroda|\bBOB\b""") to "Bank of Baroda",
        rx("""\bCanara\b""") to "Canara", rx("""Union Bank""") to "Union Bank", rx("""\bIDFC\b""") to "IDFC First", rx("""Yes Bank""") to "Yes Bank",
        rx("""IndusInd""") to "IndusInd", rx("""Federal Bank""") to "Federal", rx("""\bIDBI\b""") to "IDBI", rx("""AU (?:Small|Bank)""") to "AU Bank",
        rx("""\bRBL\b""") to "RBL", rx("""Bank of India""") to "Bank of India", rx("""Indian Bank""") to "Indian Bank",
    )

    private val otp = rx("""\bOTP\b|one[- ]time password|verification code|do not share|\bCVV\b""")
    private val notYet = rx(
        """will be (?:auto[- ]?)?(?:debited|deducted|credited|charged)|\bis due\b|\bdue (?:on|date|by)\b|has requested|collect request|requested (?:money|rs|inr|₹)|""" +
            """bill (?:is )?generated|statement (?:is|for|has)|min(?:imum)?\.? (?:amt|amount)|mandate .{0,40}(?:created|registered|set ?up)|\bis pending\b|\bunder process""",
    )
    private val failed = rx("""\bfail(?:ed|ure)\b|\bdeclined\b|unsuccessful|could not be|not (?:been )?(?:processed|completed|successful)|\bcancelled\b""")
    private val promo = rx("""pre-?approved|apply now|\beligible\b|\boffers?\b|cashback up ?to|\bvouchers?\b|\bwin\b|click here|limited period|\bT&C""")
    private val refund = rx("""\brefund(?:ed)?\b|\brevers(?:ed|al)\b|credited back""")

    private val debit = rx("""\bdebited\b|\bspent\b|\bpaid\b|\bsent\b|\bwithdrawn\b|\bdeducted\b|\bpurchase\b|\btransferred\b|\bcharged\b|\bdebit\b""")
    private val credit = rx("""\bcredited\b|\breceived\b|\bdeposited\b|\brefunded\b|\breversed\b|\bcredit alert\b""")

    private val money = rx("""(?:\brs\.?|\binr\.?|₹)\s*$NUM""")
    private val bareMoney = rx("""(?:debited|credited|withdrawn)\s*(?:by|for|with)\s*$NUM""")
    private val balance = rx("""(?:\b(?:avl|avbl|avail|available|aval|clear|total|net|a/c)\.?\s*)?\b(?:bal|balance)\b\.?(?:\s*(?:in|of)\s+[^\n:]{0,30}?)?\s*(?:is|:|-|as on [\d\w\- ]+:?)?\s*(?:rs\.?|inr\.?|₹)?\s*[:.]?\s*$NUM""")
    private val account = rx("""\b(?:a/?c|acct|account)\b\.?(?:\s*(?:no|number|ending|with|in)\b\.?)*\s*[:\-]?\s*[x*.]*\s*(\d{3,18})\b""")
    private val card = rx("""\bcard\b\.?(?:\s*(?:no|number|ending|with|in)\b\.?)*\s*[:\-]?\s*[x*.]*\s*(\d{3,16})\b""")
    private val creditCard = rx("""credit card|av(?:ai)?l(?:able)?\.?\s*(?:credit )?(?:limit|lmt)|\bspent\b[^\n]{0,40}\bcard\b|\bspent\b[\s\S]{0,60}\bcard\b""")
    private val debitCard = rx("""debit card|atm card""")
    private val atm = rx("""\bwithdrawn\b|\bATM\b|cash withdrawal|\bATW\b|\bNWD\b""")
    private val cardBill = rx("""credit card|\bcard (?:bill|payment)\b|\bCRED\b|cred\.?club""")

    private val reference = listOf(
        rx("""UPI/(?:P2[AMP]/|[CD]R/)?(\d{9,18})"""),
        rx("""\b(?:ref(?:erence)?|refno|rrn|utr|upi|imps|neft|txn|transaction)\b(?:\s*(?:ref|no|number|id|txn|transaction)\b)*[\s.:#\-]*([a-z]{0,6}\d{8,22})\b"""),
    )

    private const val NAME = """([A-Za-z0-9][A-Za-z0-9 &'*_.\-]{1,38}?)"""
    private const val END = """(?=\s+on\b|\s+ref|\s+upi|\s*\(|\s*[,;\n]|\.\s|\.$|\.(?-i:[A-Z])|\s+credited|\s+debited|\s+avl|\s+avail|\s+not you|\s+via\b|\s+from\b|\s+dt\b|\s+-|\s*$)"""
    private val vpa = rx("""\b([A-Za-z0-9._\-]{2,40})@[a-z][a-z0-9]+\b""")
    private val slashName = rx("""UPI/(?:P2[AMP]/|[CD]R/)?\d{9,18}/([^/\n]{2,40})""")
    private val creditedName = rx(""";\s*([^;.\n]{2,40}?)\s+credited""")
    private val toName = rx("""\b(?:trf to|transfer to|to|at|towards)\s+(?:vpa\s+)?$NAME$END""")
    private val dateThenName = rx("""\bon\s+\d{1,4}[-/ ][\w]{2,9}[-/ ]\d{2,4}(?:[ :]\d[\d:]*)?\s+(?:on|at)\s+$NAME$END""")
    private val fromName = rx("""\b(?:transfer from|from|by)\s+(?:vpa\s+)?$NAME$END""")
    private val notAName = rx("""^(?:your|the|a/?c|acct|account|block|call|sms|hdfc bank|sbi\b|icici bank|axis bank|kotak bank|bank|rs\b|inr\b|vpa|upi|dispute|report|\d+$)|\ba/?c\b|\bcard\b[\s\S]*\d{3}""")

    /**
     * Returns null for anything that is not a finished payment: OTPs, offers, reminders, failed payments.
     * The caller stores nothing in that case.
     */
    fun parse(sender: String, body: String, time: Long, source: Source = Source.SMS): Captured? {
        val text = body.trim()
        val isRefund = refund.containsMatchIn(text)
        if (otp.containsMatchIn(text) && !money.containsMatchIn(text)) return null
        if (rx("""\bOTP\b (?:is|for)|is (?:your|the) OTP|one[- ]time password|verification code""").containsMatchIn(text)) return null
        if (notYet.containsMatchIn(text)) return null
        if (failed.containsMatchIn(text) && !isRefund) return null

        val senderKey = sender.uppercase()
        val bank = senderBanks.firstOrNull { it.first in senderKey }?.second ?: bodyBanks.firstOrNull { it.first.containsMatchIn(text) }?.second
        val accountDigits = account.find(text)?.groupValues?.get(1)?.takeLast(4)
        val cardDigits = card.find(text)?.groupValues?.get(1)?.takeLast(4)
        if (promo.containsMatchIn(text) && accountDigits == null && cardDigits == null) return null
        if (bank == null && accountDigits == null && cardDigits == null) return null

        val debitAt = debit.find(text)?.range?.first ?: Int.MAX_VALUE
        val creditAt = credit.find(text)?.range?.first ?: Int.MAX_VALUE
        if (debitAt == Int.MAX_VALUE && creditAt == Int.MAX_VALUE) return null
        val type = if (isRefund && creditAt != Int.MAX_VALUE) TxType.CREDIT else if (debitAt < creditAt) TxType.DEBIT else TxType.CREDIT

        val balanceMatch = balance.find(text)
        val amountText = money.findAll(text)
            .firstOrNull { m -> balanceMatch == null || m.range.first !in balanceMatch.range }
            ?.groupValues?.get(1)
            ?: bareMoney.find(text)?.groupValues?.get(1)
        val amount = amountText?.let(::parsePaise)?.takeIf { it > 0 } ?: return null

        val withdrawn = type == TxType.DEBIT && atm.containsMatchIn(text)
        val isCard = !withdrawn && accountDigits == null && !debitCard.containsMatchIn(text) &&
            (creditCard.containsMatchIn(text) || "SBICRD" in senderKey)
        // A debit card's digits are not the account's digits, so they are not used to find the account.
        val last4 = if (isCard) cardDigits else accountDigits

        val payee = findPayee(text, type)
        val hint = when {
            withdrawn -> Hint.ATM
            isRefund && type == TxType.CREDIT -> Hint.REFUND
            isCard && type == TxType.CREDIT -> Hint.CARD_BILL
            type == TxType.DEBIT && !isCard && cardBill.containsMatchIn(payee) -> Hint.CARD_BILL
            type == TxType.DEBIT && !isCard && rx("""(?:towards|for|to)\s+(?:your\s+)?[\w ]{0,20}credit card""").containsMatchIn(text) -> Hint.CARD_BILL
            else -> Hint.NONE
        }
        return Captured(
            amount = amount, type = type, time = time, source = source, payee = payee, bank = bank, last4 = last4, isCard = isCard,
            reference = reference.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }?.uppercase(),
            availableBalance = if (isCard) null else balanceMatch?.groupValues?.get(1)?.let(::parsePaise),
            hint = hint,
        )
    }

    private fun findPayee(text: String, type: TxType): String {
        val patterns = if (type == TxType.DEBIT) listOf(slashName, creditedName, dateThenName, toName) else listOf(slashName, fromName, toName.takeIf { refund.containsMatchIn(text) })
        val name = patterns.filterNotNull().firstNotNullOfOrNull { p ->
            p.findAll(text).map { it.groupValues[1].trim(' ', '.', '-') }.firstOrNull { it.length > 1 && !notAName.containsMatchIn(it) && it.any(Char::isLetter) }
        }
        return displayName(name ?: vpa.find(text)?.groupValues?.get(1)?.replace(Regex("[._-]"), " ") ?: "")
    }
}

object NotificationParser {
    /** Payment apps read directly; bank apps are read with the SMS rules. */
    val payApps = setOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "in.amazon.mShop.android.shopping")
    val bankApps = setOf(
        "com.snapwork.hdfc", "com.hdfcbank.android.now", "com.csam.icici.bank.imobile", "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.idfcfirstbank.optimus",
    )

    private val ignore = rx("""request|remind|reward|cashback|scratch|offer|\bdue\b|fail|pending|declin|will be|\bwin\b|\bwon\b|invite|earn|expir""")
    private const val M = """(?:₹|rs\.?|inr)\s*$NUM"""
    private val debits = listOf(
        rx("""(?:you )?(?:paid|sent)\s+$M\s+(?:to|at)\s+([^\n]{2,50}?)(?=\s+(?:on|from|using|via|successfully)\b|[.!\n]|$)"""),
        rx("""$M\s+(?:paid|sent)\s+(?:successfully\s+)?(?:to|at)\s+([^\n]{2,50}?)(?=\s+(?:on|from|using|via|successfully)\b|[.!\n]|$)"""),
        rx("""payment of\s+$M\s+to\s+([^\n]{2,50}?)\s+(?:is |was )?successful"""),
    )
    private val creditAmountFirst = listOf(
        rx("""(?:received|got)\s+$M\s+from\s+([^\n]{2,50}?)(?=\s+(?:on|in|via)\b|[.!\n]|$)"""),
        rx("""$M\s+(?:received|credited)\s+from\s+([^\n]{2,50}?)(?=\s+(?:on|in|via)\b|[.!\n]|$)"""),
    )
    private val creditNameFirst = rx("""([^\n]{2,50}?)\s+(?:has )?(?:paid|sent)(?: you)?\s+$M""")

    fun parse(pkg: String, title: String, text: String, time: Long): Captured? {
        val all = "$title\n$text"
        if (pkg in bankApps) return SmsParser.parse("", all, time, Source.NOTIFICATION)
        if (pkg !in payApps || ignore.containsMatchIn(all)) return null
        debits.firstNotNullOfOrNull { it.find(all) }?.let { return make(it.groupValues[1], it.groupValues[2], TxType.DEBIT, time) }
        creditAmountFirst.firstNotNullOfOrNull { it.find(all) }?.let { return make(it.groupValues[1], it.groupValues[2], TxType.CREDIT, time) }
        creditNameFirst.find(all)?.takeIf { !it.groupValues[1].trim().equals("you", true) }?.let { return make(it.groupValues[2], it.groupValues[1], TxType.CREDIT, time) }
        return null
    }

    private fun make(amount: String, name: String, type: TxType, time: Long): Captured? =
        parsePaise(amount)?.takeIf { it > 0 }?.let { Captured(it, type, time, Source.NOTIFICATION, displayName(name)) }
}
