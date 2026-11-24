package com.martin.money

/** Current balance of every account: initial balance plus all transactions touching it. */
fun balances(accounts: List<Account>, txns: List<Txn>): Map<Long, Long> {
    val result = accounts.associate { it.id to it.initialBalance }.toMutableMap()
    for (t in txns) {
        when (t.type) {
            TxnType.INCOME -> result.merge(t.accountId, t.amount, Long::plus)
            TxnType.EXPENSE -> result.merge(t.accountId, -t.amount, Long::plus)
            TxnType.TRANSFER -> {
                result.merge(t.accountId, -t.amount, Long::plus)
                val to = t.toAccountId ?: error("Transfer ${t.id} has no target account")
                result.merge(to, t.amount, Long::plus)
            }
        }
    }
    return result
}

data class Totals(val income: Long, val expense: Long) {
    val net: Long get() = income - expense
}

/** Transfers move money between own accounts, so they count as neither income nor expense. */
fun totals(txns: List<Txn>): Totals = Totals(
    income = txns.filter { it.type == TxnType.INCOME }.sumOf { it.amount },
    expense = txns.filter { it.type == TxnType.EXPENSE }.sumOf { it.amount },
)

data class CategoryTotal(val categoryId: Long?, val name: String, val total: Long)

/** Sums [type] transactions per top-level category (subcategories roll up into their parent). */
fun categoryTotals(txns: List<Txn>, categories: List<Category>, type: TxnType): List<CategoryTotal> {
    val byId = categories.associateBy { it.id }
    return txns.filter { it.type == type }
        .groupBy { t -> t.categoryId?.let { id -> byId[id]?.let { it.parentId ?: it.id } } }
        .map { (topId, list) -> CategoryTotal(topId, topId?.let { byId[it]?.name } ?: "Uncategorized", list.sumOf { it.amount }) }
        .sortedByDescending { it.total }
}

/** The initial balance that makes [account] end at [current], given the transactions behind [balanceNow]. */
fun initialBalanceFor(account: Account, balanceNow: Long, current: Long): Long =
    current - (balanceNow - account.initialBalance)
