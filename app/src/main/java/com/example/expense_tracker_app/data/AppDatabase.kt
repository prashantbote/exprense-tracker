package com.example.expense_tracker_app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction as RoomTransaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Dao
interface LedgerDao {
    @Query("SELECT * FROM accounts ORDER BY type, id") suspend fun accounts(): List<Account>
    @Query("SELECT * FROM transactions ORDER BY time DESC, id DESC") suspend fun transactions(): List<Transaction>
    @Query("SELECT * FROM payees ORDER BY displayName") suspend fun payees(): List<Payee>
    @Query("SELECT * FROM categories ORDER BY id") suspend fun categories(): List<Category>
    @Query("SELECT * FROM emis ORDER BY nextDue, id") suspend fun emis(): List<Emi>
    @Query("SELECT * FROM goals ORDER BY id") suspend fun goals(): List<Goal>
    @Query("SELECT * FROM splits ORDER BY id") suspend fun splits(): List<Split>
    @Query("SELECT * FROM settings") suspend fun settings(): List<Setting>

    @RoomTransaction
    suspend fun ledger() = Ledger(accounts(), transactions(), payees(), categories(), emis(), goals(), splits(), settings())

    @Query("SELECT * FROM accounts WHERE id = :id") suspend fun account(id: Long): Account?
    @Query("SELECT * FROM transactions WHERE id = :id") suspend fun transaction(id: Long): Transaction?
    @Query("SELECT * FROM transactions WHERE linkedId = :id") suspend fun linkedTo(id: Long): List<Transaction>
    @Query("SELECT * FROM transactions WHERE time BETWEEN :from AND :to ORDER BY time DESC") suspend fun between(from: Long, to: Long): List<Transaction>
    @Query("SELECT * FROM transactions WHERE reference = :reference") suspend fun byReference(reference: String): List<Transaction>
    @Query("SELECT * FROM transactions WHERE UPPER(payee) = UPPER(:payee) ORDER BY time DESC") suspend fun byPayee(payee: String): List<Transaction>
    @Query("SELECT * FROM payees WHERE smsName = :smsName") suspend fun payee(smsName: String): Payee?
    @Query("SELECT * FROM emis WHERE id = :id") suspend fun emi(id: Long): Emi?
    @Query("SELECT * FROM goals WHERE id = :id") suspend fun goal(id: Long): Goal?
    @Query("SELECT * FROM splits WHERE transactionId = :id") suspend fun splitsFor(id: Long): List<Split>
    @Query("SELECT * FROM splits WHERE repaymentId = :id") suspend fun repaidBy(id: Long): List<Split>
    @Query("SELECT value FROM settings WHERE `key` = :key") suspend fun setting(key: String): String?

    @Insert suspend fun insert(account: Account): Long
    @Insert suspend fun insert(transaction: Transaction): Long
    @Insert suspend fun insert(category: Category): Long
    @Insert suspend fun insert(emi: Emi): Long
    @Insert suspend fun insert(goal: Goal): Long
    @Insert suspend fun insert(split: Split): Long
    @Update suspend fun update(account: Account)
    @Update suspend fun update(transaction: Transaction)
    @Update suspend fun update(emi: Emi)
    @Update suspend fun update(goal: Goal)
    @Update suspend fun update(split: Split)
    @Upsert suspend fun upsert(payee: Payee)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(setting: Setting)
    @Delete suspend fun delete(transaction: Transaction)
    @Delete suspend fun delete(emi: Emi)
    @Delete suspend fun delete(goal: Goal)
    @Query("DELETE FROM splits WHERE transactionId = :id") suspend fun deleteSplits(id: Long)

    @Insert suspend fun insertAccounts(rows: List<Account>)
    @Insert suspend fun insertTransactions(rows: List<Transaction>)
    @Insert suspend fun insertPayees(rows: List<Payee>)
    @Insert suspend fun insertCategories(rows: List<Category>)
    @Insert suspend fun insertEmis(rows: List<Emi>)
    @Insert suspend fun insertGoals(rows: List<Goal>)
    @Insert suspend fun insertSplits(rows: List<Split>)
    @Insert suspend fun insertSettings(rows: List<Setting>)

    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM payees") suspend fun clearPayees()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM emis") suspend fun clearEmis()
    @Query("DELETE FROM goals") suspend fun clearGoals()
    @Query("DELETE FROM splits") suspend fun clearSplits()
    @Query("DELETE FROM settings") suspend fun clearSettings()

    @RoomTransaction
    suspend fun replaceAll(l: Ledger) {
        clearAccounts(); clearTransactions(); clearPayees(); clearCategories()
        clearEmis(); clearGoals(); clearSplits(); clearSettings()
        insertAccounts(l.accounts); insertTransactions(l.transactions); insertPayees(l.payees)
        insertCategories(l.categories); insertEmis(l.emis); insertGoals(l.goals)
        insertSplits(l.splits); insertSettings(l.settings)
    }

    /** Emits again whenever any table changes. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM accounts) + (SELECT COUNT(*) FROM transactions) + (SELECT COUNT(*) FROM payees) + " +
            "(SELECT COUNT(*) FROM categories) + (SELECT COUNT(*) FROM emis) + (SELECT COUNT(*) FROM goals) + " +
            "(SELECT COUNT(*) FROM splits) + (SELECT COUNT(*) FROM settings)",
    )
    fun changes(): Flow<Int>
}

@Database(
    entities = [Account::class, Transaction::class, Payee::class, Category::class, Emi::class, Goal::class, Split::class, Setting::class],
    version = 1,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): LedgerDao

    companion object {
        /** One encrypted file per signed-up user, so two people sharing a phone never see each other's money. */
        fun open(context: Context, userId: String, key: ByteArray): AppDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, AppDatabase::class.java, fileName(userId))
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }

        fun fileName(userId: String) = "ledger_$userId.db"
    }
}
