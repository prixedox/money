package com.martin.money

import org.json.JSONArray
import org.json.JSONObject

data class Backup(
    val accounts: List<Account>,
    val categories: List<Category>,
    val txns: List<Txn>,
    val snapshots: List<Snapshot>,
)

private const val APP = "money"
private const val VERSION = 1

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.optLongOrNull(name: String): Long? = if (isNull(name)) null else getLong(name)

fun Backup.toJson(): String = JSONObject()
    .put("app", APP)
    .put("version", VERSION)
    .put("accounts", JSONArray(accounts.map {
        JSONObject().put("id", it.id).put("name", it.name).put("groupName", it.groupName).put("initialBalance", it.initialBalance)
    }))
    .put("categories", JSONArray(categories.map {
        JSONObject().put("id", it.id).put("type", it.type.name).put("name", it.name).put("parentId", it.parentId ?: JSONObject.NULL)
    }))
    .put("txns", JSONArray(txns.map {
        JSONObject().put("id", it.id).put("type", it.type.name).put("date", it.date).put("accountId", it.accountId)
            .put("toAccountId", it.toAccountId ?: JSONObject.NULL).put("categoryId", it.categoryId ?: JSONObject.NULL)
            .put("amount", it.amount).put("note", it.note).put("description", it.description)
    }))
    .put("snapshots", JSONArray(snapshots.map {
        JSONObject().put("id", it.id).put("epochDay", it.epochDay).put("degiroEur", it.degiroEur)
            .put("coinbaseEur", it.coinbaseEur).put("t212Czk", it.t212Czk).put("eurCzk", it.eurCzk)
            .put("t212Principal", it.t212Principal).put("degiroPrincipal", it.degiroPrincipal)
            .put("cryptoPrincipal", it.cryptoPrincipal).put("synced", it.synced)
    }))
    .toString(1)

fun parseBackup(json: String): Backup {
    val root = JSONObject(json)
    require(root.optString("app") == APP) { "Not a Money backup file (missing \"app\": \"$APP\")." }
    val version = root.getInt("version")
    require(version <= VERSION) { "Backup version $version is newer than this app ($VERSION). Update the app." }

    val accounts = root.getJSONArray("accounts").objects().map {
        Account(it.getLong("id"), it.getString("name"), it.getString("groupName"), it.getLong("initialBalance"))
    }
    val categories = root.getJSONArray("categories").objects().map {
        Category(it.getLong("id"), TxnType.valueOf(it.getString("type")), it.getString("name"), it.optLongOrNull("parentId"))
    }
    val accountIds = accounts.map { it.id }.toSet()
    val categoryIds = categories.map { it.id }.toSet()
    val txns = root.getJSONArray("txns").objects().map {
        Txn(
            id = it.getLong("id"),
            type = TxnType.valueOf(it.getString("type")),
            date = it.getLong("date"),
            accountId = it.getLong("accountId"),
            toAccountId = it.optLongOrNull("toAccountId"),
            categoryId = it.optLongOrNull("categoryId"),
            amount = it.getLong("amount"),
            note = it.getString("note"),
            description = it.getString("description"),
        ).also { t ->
            require(t.accountId in accountIds && (t.toAccountId == null || t.toAccountId in accountIds)) { "Transaction ${t.id} points to a missing account." }
            require(t.categoryId == null || t.categoryId in categoryIds) { "Transaction ${t.id} points to missing category ${t.categoryId}." }
        }
    }
    val snapshots = root.getJSONArray("snapshots").objects().map {
        Snapshot(
            it.getLong("id"), it.getLong("epochDay"), it.getDouble("degiroEur"), it.getDouble("coinbaseEur"),
            it.getDouble("t212Czk"), it.getDouble("eurCzk"), it.getDouble("t212Principal"),
            it.getDouble("degiroPrincipal"), it.getDouble("cryptoPrincipal"), it.optBoolean("synced", false),
        )
    }
    return Backup(accounts, categories, txns, snapshots)
}
