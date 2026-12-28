package dev.gourav.hisab.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import dev.gourav.hisab.core.Movement
import dev.gourav.hisab.core.Repeats
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import kotlinx.coroutines.flow.Flow

enum class AccountKind { BANK, CARD, WALLET, CASH }

@Entity
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: AccountKind = AccountKind.BANK,
    /** The last digits the bank prints in its messages. This is how messages find their account. */
    val digits: String? = null,
    val bank: String? = null,
    /** A balance known to be right at [balanceAt]. Later transactions are added on top of it. */
    val balance: Long = 0,
    val balanceAt: Long = 0,
    val color: Int = 0,
    val inTotal: Boolean = true,
    val archived: Boolean = false,
)

@Entity
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String? = null,
    val name: String,
    val icon: String,
    val color: Int,
    val type: TxType,
    /** When false, money spent here is listed but left out of totals and budgets. */
    val counts: Boolean = true,
    val archived: Boolean = false,
    val position: Int = 0,
)

@Entity(indices = [Index("date"), Index("fingerprint"), Index("batchId")])
data class Tx(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
    override val type: TxType,
    override val amount: Long,
    override val date: Long,
    override val merchant: String = "",
    val note: String = "",
    override val categoryId: Long? = null,
    override val accountId: Long? = null,
    val toAccountId: Long? = null,
    override val ref: String? = null,
    override val source: Source = Source.MANUAL,
    override val fingerprint: String? = null,
    /** The message or statement line this came from, kept so it can be checked later. */
    val raw: String = "",
    val batchId: Long? = null,
) : Movement

@Entity
data class Budget(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Comma separated category ids. Empty means all spending. */
    val categories: String = "",
    val amount: Long,
    val span: Span = Span.MONTH,
    val levels: String = "80,100",
    val rollover: Boolean = false,
) {
    val categoryIds: Set<Long>? get() = categories.split(',').mapNotNull { it.toLongOrNull() }.toSet().ifEmpty { null }
}

@Entity
data class Rule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Applies when the shop name or the message contains this text. */
    val text: String,
    val categoryId: Long? = null,
    val rename: String? = null,
    val skip: Boolean = false,
)

@Entity
data class Bill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amount: Long,
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val dueDay: Long,
    val anchorDay: Int,
    val repeats: Repeats = Repeats.MONTHLY,
    val remindBefore: Int = 1,
)

/** One reading of messages or of a file. Its transactions carry its id, so the whole reading can be undone. */
@Entity
data class SyncLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val label: String,
    val source: Source,
    val found: Int,
    val added: Int,
    val undone: Boolean = false,
)

/** Things to remember once: alerts already shown and messages the person chose to skip. */
@Entity
data class Mark(@PrimaryKey val key: String, val at: Long = System.currentTimeMillis())

@Dao
interface HisabDao {
    @Query("SELECT * FROM Tx ORDER BY date DESC, id DESC") fun txs(): Flow<List<Tx>>
    @Query("SELECT * FROM Tx ORDER BY date DESC, id DESC") suspend fun txsNow(): List<Tx>
    @Query("SELECT * FROM Account ORDER BY archived, id") fun accounts(): Flow<List<Account>>
    @Query("SELECT * FROM Account ORDER BY archived, id") suspend fun accountsNow(): List<Account>
    @Query("SELECT * FROM Category ORDER BY position, id") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM Category ORDER BY position, id") suspend fun categoriesNow(): List<Category>
    @Query("SELECT * FROM Budget ORDER BY categories != '', id") fun budgets(): Flow<List<Budget>>
    @Query("SELECT * FROM Budget ORDER BY categories != '', id") suspend fun budgetsNow(): List<Budget>
    @Query("SELECT * FROM Rule ORDER BY id DESC") fun rules(): Flow<List<Rule>>
    @Query("SELECT * FROM Rule ORDER BY id DESC") suspend fun rulesNow(): List<Rule>
    @Query("SELECT * FROM Bill ORDER BY dueDay") fun bills(): Flow<List<Bill>>
    @Query("SELECT * FROM Bill ORDER BY dueDay") suspend fun billsNow(): List<Bill>
    @Query("SELECT * FROM SyncLog ORDER BY at DESC LIMIT 50") fun logs(): Flow<List<SyncLog>>
    @Query("SELECT * FROM SyncLog") suspend fun logsNow(): List<SyncLog>
    @Query("SELECT `key` FROM Mark") suspend fun marks(): List<String>

    @Upsert suspend fun save(tx: Tx): Long
    @Insert suspend fun insert(txs: List<Tx>)
    @Upsert suspend fun save(account: Account): Long
    @Upsert suspend fun save(category: Category): Long
    @Upsert suspend fun save(budget: Budget): Long
    @Upsert suspend fun save(rule: Rule): Long
    @Upsert suspend fun save(bill: Bill): Long
    @Insert suspend fun insert(log: SyncLog): Long
    @Upsert suspend fun save(log: SyncLog): Long
    /** Returns -1 when the mark was already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun mark(mark: Mark): Long

    @Delete suspend fun delete(tx: Tx)
    @Delete suspend fun delete(account: Account)
    @Delete suspend fun delete(category: Category)
    @Delete suspend fun delete(budget: Budget)
    @Delete suspend fun delete(rule: Rule)
    @Delete suspend fun delete(bill: Bill)

    @Query("DELETE FROM Tx WHERE batchId = :batch") suspend fun deleteBatch(batch: Long)
    @Query("UPDATE Tx SET categoryId = :to WHERE categoryId = :from") suspend fun moveCategory(from: Long, to: Long?)
    @Query("UPDATE Tx SET accountId = NULL WHERE accountId = :id") suspend fun clearAccount(id: Long)
    @Query("UPDATE Tx SET toAccountId = NULL WHERE toAccountId = :id") suspend fun clearToAccount(id: Long)
    @Query("UPDATE Tx SET accountId = :into WHERE accountId = :id") suspend fun moveAccount(id: Long, into: Long)
    @Query("UPDATE Tx SET toAccountId = :into WHERE toAccountId = :id") suspend fun moveToAccount(id: Long, into: Long)
    @Query("DELETE FROM Tx WHERE source = 'SMS' AND fingerprint LIKE 'sms:%'") suspend fun deleteFromMessages()
    @Query("DELETE FROM Mark WHERE `key` LIKE 'skip:sms:%'") suspend fun forgetSkippedMessages()
    /** Removes what was read for an account and keeps what the person typed in. */
    @Query("DELETE FROM Tx WHERE (accountId = :id OR (accountId IS NULL AND toAccountId = :id)) AND source IN ('SMS', 'FILE')") suspend fun deleteReadFor(id: Long)
    @Query("DELETE FROM Rule WHERE categoryId = :id") suspend fun deleteRulesFor(id: Long)
    @Query("DELETE FROM Mark WHERE `key` LIKE 'alert:%' AND at < :before") suspend fun forgetAlerts(before: Long)

    @Query("DELETE FROM Tx") suspend fun wipeTx()
    @Query("DELETE FROM Account") suspend fun wipeAccount()
    @Query("DELETE FROM Category") suspend fun wipeCategory()
    @Query("DELETE FROM Budget") suspend fun wipeBudget()
    @Query("DELETE FROM Rule") suspend fun wipeRule()
    @Query("DELETE FROM Bill") suspend fun wipeBill()
    @Query("DELETE FROM SyncLog") suspend fun wipeLog()
    @Query("DELETE FROM Mark") suspend fun wipeMark()
}

@Database(entities = [Account::class, Category::class, Tx::class, Budget::class, Rule::class, Bill::class, SyncLog::class, Mark::class], version = 1)
abstract class HisabDb : RoomDatabase() {
    abstract fun dao(): HisabDao

    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, HisabDb::class.java, "hisab.db").build()
    }
}
