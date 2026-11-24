package com.martin.money

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneyDao {
    @Query("SELECT * FROM accounts ORDER BY groupName, name")
    fun accounts(): Flow<List<Account>>

    @Query("SELECT * FROM categories ORDER BY name")
    fun categories(): Flow<List<Category>>

    @Query("SELECT * FROM txns ORDER BY date DESC, id DESC")
    fun allTxns(): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE date >= :start AND date < :end ORDER BY date DESC, id DESC")
    fun txnsBetween(start: Long, end: Long): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE id = :id")
    suspend fun txn(id: Long): Txn?

    @Upsert
    suspend fun upsertTxn(txn: Txn)

    @Query("DELETE FROM txns WHERE id = :id")
    suspend fun deleteTxn(id: Long)

    @Upsert
    suspend fun upsertAccount(account: Account)

    @Query("SELECT COUNT(*) FROM txns WHERE accountId = :id OR toAccountId = :id")
    suspend fun txnCountForAccount(id: Long): Int

    @Delete
    suspend fun deleteAccount(account: Account)

    @Insert
    suspend fun insertCategory(category: Category): Long

    @Query("SELECT * FROM snapshots ORDER BY epochDay")
    fun snapshots(): Flow<List<Snapshot>>

    @Upsert
    suspend fun upsertSnapshot(snapshot: Snapshot)

    @Query("SELECT * FROM snapshots WHERE synced = 0 ORDER BY epochDay")
    suspend fun unsyncedSnapshots(): List<Snapshot>

    @Query("UPDATE snapshots SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)

    @Query("DELETE FROM snapshots WHERE id = :id")
    suspend fun deleteSnapshot(id: Long)

    @Query("SELECT * FROM accounts") suspend fun allAccountsOnce(): List<Account>
    @Query("SELECT * FROM categories") suspend fun allCategoriesOnce(): List<Category>
    @Query("SELECT * FROM txns") suspend fun allTxnsOnce(): List<Txn>
    @Query("SELECT * FROM snapshots") suspend fun allSnapshotsOnce(): List<Snapshot>

    @Query("DELETE FROM txns") suspend fun clearTxns()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM snapshots") suspend fun clearSnapshots()

    @Insert suspend fun insertAccounts(list: List<Account>)
    @Insert suspend fun insertCategories(list: List<Category>)
    @Insert suspend fun insertTxns(list: List<Txn>)
    @Insert suspend fun insertSnapshots(list: List<Snapshot>)

    /** Replaces accounts, categories and transactions in one transaction; investing data is untouched. */
    @Transaction
    suspend fun replaceLedger(plan: ImportPlan) {
        clearTxns()
        clearCategories()
        clearAccounts()
        insertAccounts(plan.accounts)
        insertCategories(plan.categories)
        insertTxns(plan.txns)
    }

    @Query("DELETE FROM snapshots WHERE id IN (:ids)")
    suspend fun deleteSnapshots(ids: List<Long>)

    @Upsert
    suspend fun upsertSnapshots(list: List<Snapshot>)

    /** Applies the sheet's rows on top of the current local ones in one transaction; returns how many rows changed. */
    @Transaction
    suspend fun mergeSheetSnapshots(sheet: List<Snapshot>): Int {
        val merge = mergeFromSheet(allSnapshotsOnce(), sheet)
        upsertSnapshots(merge.upserts)
        deleteSnapshots(merge.deleteIds)
        return merge.upserts.size + merge.deleteIds.size
    }

    @Update suspend fun updateTxns(list: List<Txn>)

    /** Moves expenses into the app's category scheme; returns how many transactions changed category. */
    @Transaction
    suspend fun applyCategoryScheme(): Int {
        val (categories, changed) = reorganizeCategories(allCategoriesOnce(), allTxnsOnce())
        clearCategories()
        insertCategories(categories)
        updateTxns(changed)
        return changed.size
    }

    @Transaction
    suspend fun replaceSnapshots(list: List<Snapshot>) {
        clearSnapshots()
        insertSnapshots(list)
    }

    @Transaction
    suspend fun replaceAll(backup: Backup) {
        replaceLedger(ImportPlan(backup.accounts, backup.categories, backup.txns))
        replaceSnapshots(backup.snapshots)
    }
}

@Database(
    entities = [Account::class, Category::class, Txn::class, Snapshot::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): MoneyDao

    companion object {
        @Volatile
        private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "money.db")
                .addCallback(seed)
                .build().also { instance = it }
        }

        /** Starter accounts and categories for a fresh install; a Money Manager import replaces them. */
        private val seed = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                listOf("Cash" to "Cash", "Bank account" to "Accounts", "Card" to "Card").forEach { (name, group) ->
                    db.execSQL("INSERT INTO accounts (name, groupName, initialBalance) VALUES (?, ?, 0)", arrayOf(name, group))
                }
                val expense = listOf("Food", "Transport", "Housing", "Shopping", "Health", "Entertainment", "Gifts", "Other")
                val income = listOf("Salary", "Bonus", "Other")
                expense.forEach { db.execSQL("INSERT INTO categories (type, name) VALUES ('EXPENSE', ?)", arrayOf(it)) }
                income.forEach { db.execSQL("INSERT INTO categories (type, name) VALUES ('INCOME', ?)", arrayOf(it)) }
            }
        }
    }
}
