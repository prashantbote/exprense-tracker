package com.example.expense_tracker_app.data

import androidx.room.withTransaction
import com.example.expense_tracker_app.domain.Captured
import com.example.expense_tracker_app.domain.Categorizer
import com.example.expense_tracker_app.domain.Hint
import com.example.expense_tracker_app.domain.displayName
import com.example.expense_tracker_app.domain.monthly
import com.example.expense_tracker_app.domain.toDate
import com.example.expense_tracker_app.domain.day
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE

data class SplitInput(val person: String, val share: Long)

/** The ledger before and after one action. Undo only goes back if nothing else was recorded since. */
class UndoToken(val before: Ledger, val after: Ledger)

/**
 * All changes to one user's money go through here, one at a time, each in a single database transaction.
 *
 * Balance rule: a transaction changes its account's balance only if it is newer than the last time that
 * balance was confirmed. Anything older is already part of the confirmed figure.
 */
class LedgerRepo(private val db: AppDatabase) {
    private val dao = db.dao()
    private val lock = Mutex()

    val ledger: Flow<Ledger> = dao.changes().conflate().map { dao.ledger() }

    suspend fun snapshot(): Ledger = dao.ledger()

    private suspend fun <T> change(block: suspend () -> T): T = lock.withLock { db.withTransaction { block() } }

    suspend fun undoable(block: suspend () -> Unit): UndoToken {
        val before = dao.ledger()
        block()
        return UndoToken(before, dao.ledger())
    }

    suspend fun undo(token: UndoToken): Boolean = change {
        if (dao.ledger() != token.after) return@change false
        dao.replaceAll(token.before)
        true
    }

    suspend fun replaceAll(ledger: Ledger) = change { dao.replaceAll(ledger) }

    suspend fun seed() = change {
        if (dao.categories().isEmpty()) dao.insertCategories(defaultCategories.map { (name, icon) -> Category(name = name, icon = icon) })
    }

    suspend fun setSetting(key: String, value: String) = change { dao.put(Setting(key, value)) }

    // ---- Accounts ----

    suspend fun saveAccount(account: Account): Long = change {
        if (account.id == 0L) dao.insert(account.copy(balanceTime = System.currentTimeMillis())) else {
            val old = dao.account(account.id)
            // Typing a balance confirms it; other edits leave its state alone.
            val confirmed = old?.balance != account.balance || old.status != account.status
            dao.update(if (confirmed) account.copy(balanceTime = System.currentTimeMillis(), estimated = false) else account)
            account.id
        }
    }

    suspend fun addCategory(name: String): Long = change {
        dao.categories().firstOrNull { it.name.equals(name.trim(), true) }?.id ?: dao.insert(Category(name = name.trim(), icon = "dots"))
    }

    private suspend fun shift(tx: Transaction, sign: Int) {
        val account = tx.accountId?.let { dao.account(it) } ?: return
        if (tx.time <= account.balanceTime) return
        dao.update(account.copy(balance = account.balance + sign * tx.signed, estimated = account.estimated || account.type == AccountType.BANK))
    }

    private suspend fun insert(tx: Transaction): Long {
        val id = dao.insert(tx)
        shift(tx, +1)
        return id
    }

    // ---- Manual entry ----

    suspend fun addSpend(tx: Transaction, splits: List<SplitInput> = emptyList()): Long = change {
        val clean = tx.copy(payee = tx.payee.trim())
        val id = insert(clean)
        splits.forEach { dao.insert(Split(transactionId = id, person = it.person, share = it.share)) }
        if (clean.payee.isNotBlank() && clean.kind == TxKind.EXPENSE) remember(clean.payee, clean.payee, clean.categoryId)
        id
    }

    suspend fun addTransfer(from: Long, to: Long, amount: Long, time: Long) = change { insertTransfer(from, to, amount, time, Source.MANUAL) }

    private suspend fun insertTransfer(from: Long, to: Long, amount: Long, time: Long, source: Source, payee: String? = null, reference: String? = null, kind: TxKind? = null): Long {
        val a = dao.account(from)!!
        val b = dao.account(to)!!
        val k = kind ?: if (b.type == AccountType.CARD) TxKind.CARD_PAYMENT else TxKind.TRANSFER
        val out = insert(Transaction(accountId = from, amount = amount, type = TxType.DEBIT, kind = k, payee = payee ?: "To ${b.label}", time = time, reference = reference, source = source))
        val into = insert(Transaction(accountId = to, amount = amount, type = TxType.CREDIT, kind = k, payee = payee ?: "From ${a.label}", time = time, source = source, linkedId = out))
        dao.update(dao.transaction(out)!!.copy(linkedId = into))
        return out
    }

    // ---- Automatic capture ----

    /** Saves a captured payment, or merges it with one that is already there. Returns its id, or null if it was ignored. */
    suspend fun record(c: Captured): Long? = change {
        val found = findAccount(c)
        val account = found?.first
        if (account?.status == AccountStatus.IGNORED) return@change null
        findDuplicate(c, account, guessed = found?.second ?: true)?.let { return@change merge(it, c, account, found?.second ?: true) }

        val payee = dao.payee(c.payee.uppercase())
        val name = payee?.displayName ?: c.payee
        val base = Transaction(
            accountId = account?.id, amount = c.amount, type = c.type, kind = TxKind.EXPENSE, payee = name,
            time = c.time, reference = c.reference, source = c.source,
        )
        val id = if (c.type == TxType.DEBIT) recordDebit(c, base, account, payee) else recordCredit(c, base, account)
        if (c.availableBalance != null && account != null) confirmBalance(account.id, c.availableBalance, c.time)
        id
    }

    private suspend fun recordDebit(c: Captured, base: Transaction, account: Account?, payee: Payee?): Long {
        if (c.hint == Hint.ATM && account != null) {
            val cash = dao.accounts().firstOrNull { it.type == AccountType.CASH && it.status == AccountStatus.ACTIVE }?.id
                ?: dao.insert(Account(bank = "Cash", type = AccountType.CASH, balanceTime = c.time - 1))
            return insertTransfer(account.id, cash, c.amount, c.time, c.source, "Cash withdrawal", c.reference)
        }
        matchEmi(c, account)?.let { emi ->
            val bills = dao.categories().firstOrNull { it.name == "Bills" }?.id
            val id = insert(base.copy(kind = TxKind.EMI, emiId = emi.id, categoryId = bills))
            advance(emi)
            return id
        }
        val other = findOtherSide(c, account)
        if (other != null) return insertPaired(base, account!!, other)
        if (c.hint == Hint.CARD_BILL) return insert(base.copy(kind = TxKind.CARD_PAYMENT))

        val today = c.time.toDate()
        val goal = dao.goals().firstOrNull { g ->
            g.saved < g.target && g.monthly(today) == c.amount && g.name.split(' ').any { it.length > 3 && base.payee.contains(it, true) }
        }
        if (goal != null) {
            dao.update(goal.copy(saved = goal.saved + c.amount, lastSetAside = today.toEpochDay()))
            return insert(base.copy(kind = TxKind.SAVINGS, goalId = goal.id))
        }
        val category = c.categoryId ?: payee?.categoryId ?: guessCategory(c.payee)
        val id = insert(base.copy(categoryId = category, needsCheck = category == null))
        if (c.categoryId != null && c.payee.isNotBlank()) remember(c.payee, base.payee, c.categoryId)
        return id
    }

    private suspend fun recordCredit(c: Captured, base: Transaction, account: Account?): Long {
        if (c.hint == Hint.REFUND) {
            val original = dao.transactions().firstOrNull {
                it.kind == TxKind.EXPENSE && it.amount >= c.amount && c.time - it.time in 0..60 * DAY &&
                    (it.payee.equals(base.payee, true) || (base.payee.isBlank() && it.amount == c.amount && it.accountId == account?.id))
            }
            return insert(base.copy(kind = TxKind.REFUND, categoryId = original?.categoryId, linkedId = original?.id, payee = base.payee.ifBlank { original?.payee ?: "Refund" }))
        }
        findOtherSide(c, account)?.let { return insertPaired(base, account!!, it) }
        if (account?.type == AccountType.CARD || c.hint == Hint.CARD_BILL) return insert(base.copy(kind = TxKind.CARD_PAYMENT, payee = base.payee.ifBlank { "Card payment" }))
        val firstName = base.payee.substringBefore(' ')
        val owed = if (firstName.length < 3) null else dao.splits().firstOrNull {
            !it.paidBack && it.share == c.amount && it.person.substringBefore(' ').equals(firstName, true)
        }
        if (owed != null) {
            val id = insert(base.copy(kind = TxKind.REPAYMENT))
            dao.update(owed.copy(paidBack = true, repaymentId = id))
            return id
        }
        return insert(base.copy(kind = TxKind.INCOME, payee = base.payee.ifBlank { "Money received" }))
    }

    /** The account, and whether it was only guessed. */
    private suspend fun findAccount(c: Captured): Pair<Account, Boolean>? {
        val all = dao.accounts()
        c.accountId?.let { id -> return all.firstOrNull { it.id == id }?.let { it to false } }
        fun sameBank(a: Account) = c.bank == null || a.bank.contains(c.bank, true) || c.bank.contains(a.bank, true)
        fun sameType(a: Account) = (a.type == AccountType.CARD) == c.isCard
        val last4 = c.last4
        if (last4 != null) {
            all.firstOrNull { it.last4.isNotBlank() && sameBank(it) && (it.last4.endsWith(last4) || last4.endsWith(it.last4)) && (sameType(it) || c.source != Source.SMS) }?.let { return it to false }
            if (c.bank != null) {
                // The user typed the account in without its digits; learn them now.
                all.firstOrNull { it.last4.isBlank() && it.type != AccountType.CASH && sameBank(it) && sameType(it) }?.let {
                    val learned = it.copy(last4 = last4)
                    dao.update(learned)
                    return learned to false
                }
                val found = Account(
                    bank = c.bank, last4 = last4, type = if (c.isCard) AccountType.CARD else AccountType.BANK,
                    estimated = true, counted = false, status = AccountStatus.PENDING,
                )
                return found.copy(id = dao.insert(found)) to false
            }
        }
        if (c.bank != null) all.filter { sameBank(it) && sameType(it) && it.status == AccountStatus.ACTIVE }.singleOrNull()?.let { return it to false }
        val default = dao.setting(SettingKeys.DEFAULT_ACCOUNT)?.toLongOrNull()
        val active = all.filter { it.status == AccountStatus.ACTIVE }
        return (active.firstOrNull { it.id == default } ?: active.firstOrNull { it.type == AccountType.BANK })?.let { it to true }
    }

    private suspend fun findDuplicate(c: Captured, account: Account?, guessed: Boolean): Transaction? {
        fun accountFits(t: Transaction) = guessed || account == null || t.accountId == null || t.accountId == account.id ||
            t.source == Source.NOTIFICATION || t.source == Source.SCREENSHOT
        if (c.reference != null) dao.byReference(c.reference).firstOrNull { it.type == c.type && accountFits(it) }?.let { return it }
        val from: Long
        val to: Long
        if (c.timeKnown) { from = c.time - 10 * MINUTE; to = c.time + 10 * MINUTE } else { from = c.time - DAY; to = c.time + 10 * MINUTE }
        return dao.between(from, to).filter {
            it.amount == c.amount && it.type == c.type && accountFits(it) &&
                (it.reference == null || c.reference == null) &&
                // Two real payments can look alike, so the same source counts as a repeat only at the same moment.
                (it.source != c.source || abs(it.time - c.time) <= 5_000)
        }.minByOrNull { abs(it.time - c.time) }
    }

    /** Keeps the user's own words, and fills the gaps from the new source. Bank messages decide the account. */
    private suspend fun merge(old: Transaction, c: Captured, account: Account?, guessed: Boolean): Long {
        var tx = old
        if (tx.reference == null) tx = tx.copy(reference = c.reference)
        if (account != null && account.id != tx.accountId && (tx.accountId == null || (!guessed && tx.source != Source.MANUAL))) {
            shift(tx, -1)
            tx = tx.copy(accountId = account.id)
            shift(tx, +1)
        }
        val known = dao.payee(c.payee.uppercase())
        if (tx.payee.isBlank() && c.payee.isNotBlank()) tx = tx.copy(payee = known?.displayName ?: c.payee)
        if (tx.kind == TxKind.EXPENSE && (tx.categoryId == null || c.categoryId != null)) {
            val category = c.categoryId ?: known?.categoryId ?: guessCategory(c.payee)
            if (category != null) tx = tx.copy(categoryId = category, needsCheck = false)
        }
        dao.update(tx)
        if (c.availableBalance != null && account != null) confirmBalance(account.id, c.availableBalance, c.time)
        return tx.id
    }

    private suspend fun confirmBalance(accountId: Long, balance: Long, time: Long) {
        val account = dao.account(accountId) ?: return
        if (time >= account.balanceTime) dao.update(account.copy(balance = balance, balanceTime = time, estimated = false))
    }

    /** The opposite movement of the same amount in another of the user's accounts. */
    private suspend fun findOtherSide(c: Captured, account: Account?): Transaction? {
        if (account == null) return null
        val accounts = dao.accounts().associateBy { it.id }
        val card = account.type == AccountType.CARD
        val window = if (card || c.hint == Hint.CARD_BILL) 3 * DAY else 30 * MINUTE
        return dao.between(c.time - window, c.time + window).filter { t ->
            val other = accounts[t.accountId] ?: return@filter false
            t.amount == c.amount && t.type != c.type && t.accountId != account.id && t.linkedId == null &&
                t.source != Source.MANUAL && other.status != AccountStatus.IGNORED &&
                (t.kind == TxKind.EXPENSE || t.kind == TxKind.INCOME || t.kind == TxKind.CARD_PAYMENT) &&
                // Both sides of one UPI transfer carry the same reference number.
                (t.reference == null || c.reference == null || t.reference == c.reference || card) &&
                (card || other.type != AccountType.CARD || c.hint == Hint.CARD_BILL)
        }.minByOrNull { abs(it.time - c.time) }
    }

    private suspend fun insertPaired(base: Transaction, account: Account, other: Transaction): Long {
        val otherAccount = dao.account(other.accountId!!)!!
        val kind = if (account.type == AccountType.CARD || otherAccount.type == AccountType.CARD) TxKind.CARD_PAYMENT else TxKind.TRANSFER
        fun title(tx: Transaction, across: Account) = (if (tx.type == TxType.DEBIT) "To " else "From ") + across.label
        val id = insert(base.copy(kind = kind, linkedId = other.id, payee = title(base, otherAccount)))
        dao.update(other.copy(kind = kind, linkedId = id, categoryId = null, needsCheck = false, payee = title(other, account)))
        val into = if (base.type == TxType.CREDIT) account else otherAccount
        val day = base.time.toDate()
        dao.goals().firstOrNull { it.accountId == into.id && it.monthly(day) == base.amount }?.let {
            dao.update(it.copy(saved = it.saved + base.amount, lastSetAside = day.toEpochDay()))
            val debitId = if (base.type == TxType.DEBIT) id else other.id
            dao.update(dao.transaction(debitId)!!.copy(goalId = it.id))
        }
        return id
    }

    private suspend fun guessCategory(payee: String): Long? =
        Categorizer.guess(payee)?.let { name -> dao.categories().firstOrNull { it.name == name }?.id }

    // ---- Payees ----

    private suspend fun remember(rawName: String, display: String, categoryId: Long?) {
        val key = rawName.trim().uppercase()
        val known = dao.payee(key)
        dao.upsert(Payee(known?.id ?: 0, key, display, categoryId ?: known?.categoryId))
    }

    /** One answer settles every unanswered payment to that payee, now and later. */
    suspend fun answer(tx: Transaction, categoryId: Long, newName: String = tx.payee) = change {
        applyAnswer(tx.payee, newName.trim(), categoryId)
        dao.transaction(tx.id)?.let { dao.update(it.copy(categoryId = categoryId, needsCheck = false, payee = newName.trim())) }
    }

    private suspend fun applyAnswer(oldName: String, newName: String, categoryId: Long?) {
        if (oldName.isBlank() || newName.isBlank()) return
        val rows = dao.payees().filter { it.displayName.equals(oldName, true) }
        if (rows.isEmpty()) remember(oldName, newName, categoryId)
        rows.forEach { dao.upsert(it.copy(displayName = newName, categoryId = categoryId ?: it.categoryId)) }
        dao.byPayee(oldName).forEach { t ->
            dao.update(t.copy(payee = newName, categoryId = if (t.needsCheck) categoryId else t.categoryId, needsCheck = t.needsCheck && categoryId == null))
        }
    }

    // ---- Edit and delete ----

    suspend fun edit(new: Transaction, splits: List<SplitInput>?) = change {
        val old = dao.transaction(new.id) ?: return@change
        var tx = new.copy(payee = new.payee.trim(), needsCheck = new.kind == TxKind.EXPENSE && new.categoryId == null)
        if (old.kind != new.kind) {
            unwind(old)
            tx = tx.copy(linkedId = null, emiId = null, goalId = null)
        }
        val partner = tx.linkedId?.let { dao.transaction(it) }?.takeIf { it.linkedId == tx.id }
        if (partner != null) {
            shift(partner, -1)
            val moved = partner.copy(amount = tx.amount, time = tx.time)
            dao.update(moved)
            shift(moved, +1)
        }
        if (tx.goalId != null && tx.amount != old.amount) dao.goal(tx.goalId)?.let { dao.update(it.copy(saved = maxOf(0, it.saved + tx.amount - old.amount))) }
        shift(old, -1)
        dao.update(tx)
        shift(tx, +1)
        if (tx.kind == TxKind.EXPENSE && (tx.payee != old.payee || tx.categoryId != old.categoryId)) applyAnswer(old.payee.ifBlank { tx.payee }, tx.payee, tx.categoryId)
        if (splits != null) {
            val had = dao.splitsFor(tx.id)
            dao.deleteSplits(tx.id)
            splits.forEach { s ->
                val same = had.firstOrNull { it.person == s.person && it.share == s.share }
                dao.insert(Split(transactionId = tx.id, person = s.person, share = s.share, paidBack = same?.paidBack ?: false, repaymentId = same?.repaymentId))
            }
        }
    }

    suspend fun delete(tx: Transaction) = change {
        val old = dao.transaction(tx.id) ?: return@change
        val partner = old.linkedId?.let { dao.transaction(it) }?.takeIf { it.linkedId == old.id }
        unwind(old, deletePartner = true)
        if (partner == null) dao.linkedTo(old.id).forEach { dao.update(it.copy(linkedId = null)) }
        shift(old, -1)
        dao.deleteSplits(old.id)
        dao.delete(old)
    }

    /** Reverses what a transaction did beyond its own row: paired side, EMI month, savings, paid-back share. */
    private suspend fun unwind(tx: Transaction, deletePartner: Boolean = false) {
        val partner = tx.linkedId?.let { dao.transaction(it) }?.takeIf { it.linkedId == tx.id }
        if (partner != null) {
            val cash = partner.accountId?.let { dao.account(it) }?.type == AccountType.CASH
            if (deletePartner || cash) {
                shift(partner, -1)
                dao.delete(partner)
            } else {
                dao.update(partner.copy(linkedId = null, kind = if (partner.type == TxType.DEBIT) TxKind.EXPENSE else TxKind.INCOME, needsCheck = partner.type == TxType.DEBIT))
            }
        }
        listOfNotNull(tx, partner).forEach { t ->
            t.goalId?.let { dao.goal(it) }?.let { dao.update(it.copy(saved = maxOf(0, it.saved - t.amount), lastSetAside = null)) }
        }
        tx.emiId?.let { dao.emi(it) }?.let { emi ->
            val due = LocalDate.ofEpochDay(emi.nextDue)
            dao.update(emi.copy(monthsLeft = emi.monthsLeft?.plus(1), nextDue = YearMonth.from(due).minusMonths(1).day(emi.dueDay).toEpochDay()))
        }
        dao.repaidBy(tx.id).forEach { dao.update(it.copy(paidBack = false, repaymentId = null)) }
    }

    // ---- EMIs ----

    suspend fun saveEmi(emi: Emi) = change { if (emi.id == 0L) dao.insert(emi) else dao.update(emi) }
    suspend fun deleteEmi(emi: Emi) = change { dao.delete(emi) }

    private suspend fun advance(emi: Emi) {
        val due = LocalDate.ofEpochDay(emi.nextDue)
        dao.update(emi.copy(monthsLeft = emi.monthsLeft?.minus(1), nextDue = YearMonth.from(due).plusMonths(1).day(emi.dueDay).toEpochDay()))
    }

    private suspend fun matchEmi(c: Captured, account: Account?): Emi? {
        val day = c.time.toDate().toEpochDay()
        return dao.emis().firstOrNull {
            it.active && it.amount == c.amount && (it.accountId == null || it.accountId == account?.id) && day - it.nextDue in -5..10
        }
    }

    suspend fun payEmi(emi: Emi, accountId: Long?) = change {
        val bills = dao.categories().firstOrNull { it.name == "Bills" }?.id
        insert(Transaction(accountId = accountId, amount = emi.amount, type = TxType.DEBIT, kind = TxKind.EMI, payee = emi.lender, categoryId = bills, time = System.currentTimeMillis(), emiId = emi.id))
        advance(emi)
    }

    suspend fun notAnEmi(payee: String) = change {
        dao.put(Setting(SettingKeys.NOT_EMI, (dao.setting(SettingKeys.NOT_EMI).orEmpty() + "\n" + payee.uppercase()).trim()))
    }

    // ---- Goals ----

    suspend fun saveGoal(goal: Goal) = change { if (goal.id == 0L) dao.insert(goal) else dao.update(goal) }
    suspend fun deleteGoal(goal: Goal) = change { dao.delete(goal) }

    /** Marks this month's savings as moved. The app never moves money; it records what the user did in their bank app. */
    suspend fun setAside(goal: Goal, from: Long?, amount: Long) = change {
        val now = System.currentTimeMillis()
        dao.update(goal.copy(saved = goal.saved + amount, lastSetAside = now.toDate().toEpochDay()))
        if (from == null || from == goal.accountId) return@change
        if (goal.accountId != null) {
            val out = insertTransfer(from, goal.accountId, amount, now, Source.MANUAL, goal.name, kind = TxKind.SAVINGS)
            dao.update(dao.transaction(out)!!.copy(goalId = goal.id))
        } else {
            insert(Transaction(accountId = from, amount = amount, type = TxType.DEBIT, kind = TxKind.SAVINGS, payee = goal.name, time = now, goalId = goal.id))
        }
    }

    // ---- Splits ----

    suspend fun paidBack(split: Split, accountId: Long?) = change {
        val id = insert(Transaction(accountId = accountId, amount = split.share, type = TxType.CREDIT, kind = TxKind.REPAYMENT, payee = displayName(split.person), time = System.currentTimeMillis()))
        dao.update(split.copy(paidBack = true, repaymentId = id))
    }
}
