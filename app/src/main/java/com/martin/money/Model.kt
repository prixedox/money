package com.martin.money

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class TxnType { INCOME, EXPENSE, TRANSFER }

@Entity(tableName = "accounts", indices = [Index(value = ["name"], unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val groupName: String,
    /** Balance before the first transaction, in hellers (1/100 CZK). */
    val initialBalance: Long = 0,
)

/** Two levels like Money Manager: a category with [parentId] = null, or a subcategory under it. */
@Entity(tableName = "categories", indices = [Index("parentId")])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TxnType,
    val name: String,
    val parentId: Long? = null,
)

/** [amount] is always positive, in hellers; [type] gives the direction. Transfers go [accountId] → [toAccountId]. */
@Entity(tableName = "txns", indices = [Index("date"), Index("accountId"), Index("toAccountId"), Index("categoryId")])
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TxnType,
    val date: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val amount: Long,
    val note: String = "",
    val description: String = "",
)

/** One row of the investing sheet. Money values are as entered (EUR for Degiro/Coinbase, CZK otherwise). */
@Entity(tableName = "snapshots", indices = [Index(value = ["epochDay"], unique = true)])
data class Snapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val degiroEur: Double,
    val coinbaseEur: Double,
    val t212Czk: Double,
    val eurCzk: Double,
    val t212Principal: Double,
    val degiroPrincipal: Double,
    val cryptoPrincipal: Double,
    /** True once this exact snapshot is written to the Google Sheet. */
    @ColumnInfo(defaultValue = "0") val synced: Boolean = false,
)
