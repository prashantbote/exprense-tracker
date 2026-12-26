package com.example.expense_tracker_app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

// All amounts are whole paise. All times are epoch milliseconds, all dates are epoch days.

enum class AccountType(val label: String) { BANK("Bank account"), CARD("Credit card"), WALLET("Wallet"), CASH("Cash") }

/** PENDING accounts were found in a message and wait for the user to confirm them once. */
enum class AccountStatus { ACTIVE, PENDING, IGNORED }

enum class TxType { DEBIT, CREDIT }

enum class TxKind(val label: String) {
    EXPENSE("Spending"),
    INCOME("Income"),
    TRANSFER("Own transfer"),
    CARD_PAYMENT("Card bill"),
    REFUND("Refund"),
    REPAYMENT("Paid back to me"),
    EMI("EMI or bill"),
    SAVINGS("Savings"),
}

enum class Source(val label: String) { MANUAL("Added by you"), SMS("Bank SMS"), NOTIFICATION("App alert"), SCREENSHOT("Screenshot") }

@Serializable
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bank: String,
    val last4: String = "",
    val type: AccountType = AccountType.BANK,
    /** For a card this is negative while money is owed. */
    val balance: Long = 0,
    /** When the balance was last confirmed by the user or by a bank message. */
    val balanceTime: Long = 0,
    val estimated: Boolean = false,
    val counted: Boolean = true,
    val status: AccountStatus = AccountStatus.ACTIVE,
) {
    val label: String get() = if (last4.isBlank()) bank else "$bank $last4"
    val dues: Long get() = if (type == AccountType.CARD) maxOf(0, -balance) else 0
}

@Serializable
@Entity(tableName = "transactions", indices = [Index("time"), Index("reference"), Index("accountId")])
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val amount: Long,
    val type: TxType,
    val kind: TxKind,
    val payee: String,
    val categoryId: Long? = null,
    val time: Long,
    val reference: String? = null,
    val source: Source = Source.MANUAL,
    val needsCheck: Boolean = false,
    /** The other side of a transfer, or the payment a refund belongs to. */
    val linkedId: Long? = null,
    val emiId: Long? = null,
    val goalId: Long? = null,
    val note: String = "",
) {
    val signed: Long get() = if (type == TxType.DEBIT) -amount else amount
}

@Serializable
@Entity(tableName = "payees", indices = [Index("smsName", unique = true)])
data class Payee(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Upper-case name as it appears in messages; the lookup key. */
    val smsName: String,
    val displayName: String,
    val categoryId: Long? = null,
)

@Serializable
@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
)

@Serializable
@Entity(tableName = "emis")
data class Emi(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lender: String,
    val amount: Long,
    val dueDay: Int,
    /** Null for a bill that repeats with no end, such as rent. */
    val monthsLeft: Int?,
    val accountId: Long?,
    val nextDue: Long,
) {
    val active: Boolean get() = monthsLeft == null || monthsLeft > 0
}

@Serializable
@Entity(tableName = "goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val target: Long,
    val date: Long,
    val saved: Long = 0,
    /** Where the savings sit. Null means somewhere this app does not track. */
    val accountId: Long? = null,
    val lastSetAside: Long? = null,
)

@Serializable
@Entity(tableName = "splits", indices = [Index("transactionId")])
data class Split(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val person: String,
    val share: Long,
    val paidBack: Boolean = false,
    val repaymentId: Long? = null,
)

@Serializable
@Entity(tableName = "settings")
data class Setting(@PrimaryKey val key: String, val value: String)

object SettingKeys {
    /** Day of month, or 0 when there is no fixed salary date. */
    const val SALARY_DAY = "salary_day"
    const val SETUP_DONE = "setup_done"
    const val DEFAULT_ACCOUNT = "default_account"
    const val NOT_EMI = "not_emi"
    const val LAST_EMI_WARNING = "last_emi_warning"
}

/** Everything in one user's database, as one value. Used by the screens, by undo and by the backup file. */
@Serializable
data class Ledger(
    val accounts: List<Account> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val payees: List<Payee> = emptyList(),
    val categories: List<Category> = emptyList(),
    val emis: List<Emi> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val splits: List<Split> = emptyList(),
    val settings: List<Setting> = emptyList(),
) {
    fun setting(key: String) = settings.firstOrNull { it.key == key }?.value
    fun account(id: Long?) = accounts.firstOrNull { it.id == id }
    fun category(id: Long?) = categories.firstOrNull { it.id == id }
    val salaryDay: Int get() = setting(SettingKeys.SALARY_DAY)?.toIntOrNull() ?: 0
    val activeAccounts: List<Account> get() = accounts.filter { it.status == AccountStatus.ACTIVE }
}

val defaultCategories = listOf(
    "Food" to "bowl", "Groceries" to "bag", "Travel" to "car", "Bills" to "bill", "Shopping" to "cart",
    "Health" to "health", "Home" to "home", "Fun" to "fun", "Education" to "book", "Friend" to "person", "Other" to "dots",
)
