package com.martin.money

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.time.LocalDate

/** One sheet row keyed by the sheet's lowercase headers; derived columns are sent too for sheets without formulas. */
fun sheetRow(s: Snapshot): JSONObject {
    val st = s.stats()
    val values = linkedMapOf<String, Any>(
        "degiro" to s.degiroEur, "coinbase" to s.coinbaseEur, "t212 czk" to s.t212Czk, "exchange rate" to s.eurCzk,
        "t212 principal" to s.t212Principal, "degiro principal" to s.degiroPrincipal,
        "stocks principal" to st.stocksPrincipal, "crypto principal" to s.cryptoPrincipal,
        "stocks czk" to st.stocksCzk, "crypto czk" to st.cryptoCzk, "total principal" to st.totalPrincipal,
        "total eur" to st.totalEur, "total czk" to st.totalCzk, "profit" to st.profit, "profit %" to st.profitPct,
        "stocks weight" to st.stocksWeight, "crypto weight" to st.cryptoWeight,
        "stocks profit" to st.stocksProfit, "crypto profit" to st.cryptoProfit,
    )
    val date = LocalDate.ofEpochDay(s.epochDay).toString()
    return JSONObject().put("date", date).put("values", JSONObject(values as Map<*, *>).put("date", date))
}

fun sheetUpsertBody(secret: String, snapshots: List<Snapshot>): String =
    JSONObject().put("secret", secret).put("action", "upsert").put("rows", JSONArray(snapshots.map(::sheetRow))).toString()

fun sheetPingBody(secret: String): String = JSONObject().put("secret", secret).put("action", "ping").toString()

fun newSheetSecret(): String = ByteArray(18).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

fun sheetScript(template: String, secret: String): String = template.replace("__SECRET__", secret)

/**
 * POSTs JSON to an Apps Script web app. Apps Script answers with a redirect to a one-time URL that
 * must be fetched with GET, so redirects are followed by hand.
 */
fun postToSheet(webAppUrl: String, body: String): JSONObject {
    require(webAppUrl.startsWith("https://") || webAppUrl.startsWith("http://127.0.0.1")) { "The web app URL must start with https://" }
    var conn = URL(webAppUrl).openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 20_000
    conn.readTimeout = 30_000
    conn.setRequestProperty("Content-Type", "application/json")
    conn.outputStream.use { it.write(body.toByteArray()) }
    var hops = 0
    while (conn.responseCode in 300..399) {
        val next = conn.getHeaderField("Location") ?: throw IOException("Redirect without Location from ${conn.url.host}")
        conn.disconnect()
        if (++hops > 5) throw IOException("Too many redirects from the sheet web app")
        conn = URL(URL(webAppUrl), next).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
    }
    try {
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        if (code !in 200..299) throw IOException("Sheet web app returned HTTP $code: ${text.take(200)}")
        val json = runCatching { JSONObject(text) }.getOrElse {
            throw IOException("Sheet web app did not return JSON. Check the deployment: Execute as Me, access Anyone. Got: ${text.take(120)}")
        }
        if (!json.optBoolean("ok")) throw IOException("Sheet: ${json.optString("error", text.take(200))}")
        return json
    } finally {
        conn.disconnect()
    }
}

/** Pushes every snapshot not yet in the sheet and marks them synced. Returns how many were written. */
suspend fun syncSnapshots(dao: MoneyDao, secrets: SecretStore): Int {
    val url = secrets.get(SecretStore.SHEET_URL)
    require(url.isNotEmpty()) { "Google Sheet is not connected (More → Google Sheet)." }
    val pending = dao.unsyncedSnapshots()
    if (pending.isEmpty()) return 0
    postToSheet(url, sheetUpsertBody(secrets.get(SecretStore.SHEET_SECRET), pending))
    dao.markSynced(pending.map { it.id })
    return pending.size
}

data class SheetMerge(val upserts: List<Snapshot>, val deleteIds: List<Long>)

/**
 * Brings [local] in line with the [sheet] rows, matched by date. Unsynced local rows win: they were edited in
 * the app and are still on their way to the sheet. A synced local row missing from the sheet was deleted there.
 */
fun mergeFromSheet(local: List<Snapshot>, sheet: List<Snapshot>): SheetMerge {
    require(sheet.isNotEmpty()) { "The investing sheet returned no rows; local snapshots left untouched." }
    val localByDay = local.associateBy { it.epochDay }
    val sheetDays = sheet.map { it.epochDay }.toSet()
    val upserts = sheet.mapNotNull { row ->
        val mine = localByDay[row.epochDay]
        when {
            mine == null -> row.copy(id = 0, synced = true)
            !mine.synced -> null
            mine.copy(id = 0) == row.copy(id = 0, synced = true) -> null
            else -> row.copy(id = mine.id, synced = true)
        }
    }
    val deletes = local.filter { it.synced && it.epochDay !in sheetDays }.map { it.id }
    return SheetMerge(upserts, deletes)
}

/**
 * Two-way sync: first writes unsynced app snapshots (when write-back is connected), then pulls the sheet.
 * The pull runs even when the push fails, because unsynced rows are kept by [mergeFromSheet] anyway.
 */
suspend fun syncWithSheet(dao: MoneyDao, secrets: SecretStore): SheetSyncResult {
    val push = if (secrets.get(SecretStore.SHEET_URL).isNotEmpty()) runCatching { syncSnapshots(dao, secrets) } else Result.success(0)
    val pull = runCatching { dao.mergeSheetSnapshots(parseInvestingCsv(fetchSheetCsv(INVESTING_SHEET))) }
    val errors = listOfNotNull(push.exceptionOrNull()?.let { "upload: ${it.message}" }, pull.exceptionOrNull()?.let { "download: ${it.message}" })
    if (errors.isNotEmpty()) throw java.io.IOException(errors.joinToString("; "), push.exceptionOrNull() ?: pull.exceptionOrNull())
    return SheetSyncResult(push.getOrThrow(), pull.getOrThrow())
}

data class SheetSyncResult(val pushed: Int, val pulled: Int)
