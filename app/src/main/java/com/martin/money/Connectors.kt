package com.martin.money

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15_000
    conn.readTimeout = 15_000
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    try {
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        if (code !in 200..299) throw IOException("HTTP $code from ${conn.url.host}${conn.url.path}: ${body.take(300)}")
        return body
    } finally {
        conn.disconnect()
    }
}

// ---- ČNB (Czech National Bank) daily rates, public ----

data class CnbRate(val date: LocalDate, val eurCzk: Double)

private const val CNB_URL =
    "https://www.cnb.cz/cs/financni-trhy/devizovy-trh/kurzy-devizoveho-trhu/kurzy-devizoveho-trhu/denni_kurz.txt"

/** Format: "23.11.2026 #224", header line, then "EMU|euro|1|EUR|24,455". */
fun parseCnb(text: String): CnbRate {
    val lines = text.lines()
    val date = LocalDate.parse(lines.first().substringBefore(" #").trim(), DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    val eur = lines.firstOrNull { it.split('|').getOrNull(3) == "EUR" }?.split('|')
        ?: throw IOException("ČNB rate list has no EUR line")
    val perUnits = eur[2].toDouble()
    val rate = parseCzechNumber(eur[4]) ?: throw IOException("ČNB EUR rate '${eur[4]}' is not a number")
    return CnbRate(date, rate / perUnits)
}

fun fetchCnbEurCzk(): CnbRate = parseCnb(httpGet(CNB_URL))

// ---- Trading 212 public API, key + secret with HTTP Basic auth ----

data class T212Summary(val totalValue: Double, val currency: String, val investedCost: Double)

fun parseT212Summary(json: String): T212Summary {
    val o = JSONObject(json)
    return T212Summary(
        totalValue = o.getDouble("totalValue"),
        currency = o.getString("currency"),
        investedCost = o.getJSONObject("investments").getDouble("totalCost"),
    )
}

fun fetchT212(apiKey: String, apiSecret: String): T212Summary {
    val basic = Base64.getEncoder().encodeToString("$apiKey:$apiSecret".toByteArray())
    return parseT212Summary(
        httpGet("https://live.trading212.com/api/v0/equity/account/summary", mapOf("Authorization" to "Basic $basic"))
    )
}

// ---- Coinbase Advanced Trade API (CDP key, ES256 JWT) + public EUR rates ----

data class CoinbaseValue(val totalEur: Double, val holdings: Map<String, Double>, val unpriced: List<String>)

/** Accepts the CDP secret as pasted: SEC1 "EC PRIVATE KEY" or PKCS#8 "PRIVATE KEY", with real or escaped newlines. */
fun parseEcPrivateKey(pem: String): ECPrivateKey {
    val normalized = pem.replace("\\n", "\n").trim()
    val isSec1 = normalized.contains("BEGIN EC PRIVATE KEY")
    require(isSec1 || normalized.contains("BEGIN PRIVATE KEY")) {
        "Coinbase private key must be a PEM block starting with -----BEGIN EC PRIVATE KEY-----. Ed25519 keys are not supported; create an ECDSA key."
    }
    val body = normalized.lines().filterNot { it.startsWith("-----") }.joinToString("").replace(" ", "")
    val der = Base64.getDecoder().decode(body)
    val pkcs8 = if (isSec1) sec1ToPkcs8(der) else der
    return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8)) as ECPrivateKey
}

private fun derLength(n: Int): ByteArray = when {
    n < 0x80 -> byteArrayOf(n.toByte())
    n <= 0xFF -> byteArrayOf(0x81.toByte(), n.toByte())
    else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
}

private fun der(tag: Int, content: ByteArray): ByteArray = byteArrayOf(tag.toByte()) + derLength(content.size) + content

/** Wraps a SEC1 EC key in PKCS#8 (algorithm id-ecPublicKey, curve P-256) so the platform KeyFactory reads it. */
private fun sec1ToPkcs8(sec1: ByteArray): ByteArray {
    val version = byteArrayOf(0x02, 0x01, 0x00)
    val ecPublicKeyOid = byteArrayOf(0x06, 0x07, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x02, 0x01)
    val p256Oid = byteArrayOf(0x06, 0x08, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x03, 0x01, 0x07)
    return der(0x30, version + der(0x30, ecPublicKeyOid + p256Oid) + der(0x04, sec1))
}

/** ECDSA signatures come DER-encoded; JWS ES256 wants raw R || S, 32 bytes each. */
fun derSignatureToJose(der: ByteArray): ByteArray {
    var i = 2 + (if (der[1].toInt() and 0x80 != 0) der[1].toInt() and 0x7F else 0)
    fun readInt(): ByteArray {
        check(der[i].toInt() == 0x02) { "Malformed ECDSA signature" }
        val len = der[i + 1].toInt()
        val v = der.copyOfRange(i + 2, i + 2 + len)
        i += 2 + len
        val trimmed = v.dropWhile { it.toInt() == 0 }.toByteArray()
        return ByteArray(32 - trimmed.size) + trimmed
    }
    return readInt() + readInt()
}

private val b64url = Base64.getUrlEncoder().withoutPadding()

fun coinbaseJwt(keyName: String, key: ECPrivateKey, uri: String, nowSeconds: Long, nonce: String): String {
    val header = JSONObject().put("alg", "ES256").put("kid", keyName).put("nonce", nonce).put("typ", "JWT")
    val payload = JSONObject().put("sub", keyName).put("iss", "cdp").put("nbf", nowSeconds)
        .put("exp", nowSeconds + 120).put("uri", uri)
    val signingInput = b64url.encodeToString(header.toString().toByteArray()) + "." +
        b64url.encodeToString(payload.toString().toByteArray())
    val sig = Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(signingInput.toByteArray()) }.sign()
    return signingInput + "." + b64url.encodeToString(derSignatureToJose(sig))
}

/** Sums available + held balances per currency across all pages of brokerage accounts. */
fun parseCoinbaseAccounts(json: String, into: MutableMap<String, Double>): String? {
    val o = JSONObject(json)
    val accounts = o.getJSONArray("accounts")
    for (i in 0 until accounts.length()) {
        val a = accounts.getJSONObject(i)
        val qty = a.getJSONObject("available_balance").getString("value").toDouble() +
            (a.optJSONObject("hold")?.optString("value")?.toDoubleOrNull() ?: 0.0)
        if (qty != 0.0) into.merge(a.getString("currency"), qty, Double::plus)
    }
    return if (o.optBoolean("has_next")) o.getString("cursor") else null
}

/** [ratesJson] is Coinbase's public "1 EUR = x units" table. */
fun valueInEur(holdings: Map<String, Double>, ratesJson: String): CoinbaseValue {
    val rates = JSONObject(ratesJson).getJSONObject("data").getJSONObject("rates")
    var total = 0.0
    val unpriced = mutableListOf<String>()
    for ((currency, qty) in holdings) {
        val perEur = rates.optString(currency).toBigDecimalOrNull()
        if (perEur == null || perEur.signum() == 0) unpriced += currency
        else total += qty / perEur.toDouble()
    }
    return CoinbaseValue(total, holdings, unpriced)
}

fun fetchCoinbase(keyName: String, privateKeyPem: String): CoinbaseValue {
    val key = parseEcPrivateKey(privateKeyPem)
    val random = SecureRandom()
    val holdings = mutableMapOf<String, Double>()
    var cursor: String? = null
    do {
        val nonce = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val jwt = coinbaseJwt(keyName.trim(), key, "GET api.coinbase.com/api/v3/brokerage/accounts", System.currentTimeMillis() / 1000, nonce)
        val query = "?limit=250" + (cursor?.let { "&cursor=$it" } ?: "")
        cursor = parseCoinbaseAccounts(
            httpGet("https://api.coinbase.com/api/v3/brokerage/accounts$query", mapOf("Authorization" to "Bearer $jwt")),
            holdings,
        )
    } while (cursor != null)
    return valueInEur(holdings, httpGet("https://api.coinbase.com/v2/exchange-rates?currency=EUR"))
}

// ---- Google Sheet (shared by link) as CSV ----

const val INVESTING_SHEET = "https://docs.google.com/spreadsheets/d/1Ovpe51wyBEQTcMjwtOsr-I0RM6D9wscRgCx6aafNwC0/edit"

fun sheetCsvUrl(sheetUrlOrId: String): String {
    val id = Regex("/d/([A-Za-z0-9_-]+)").find(sheetUrlOrId)?.groupValues?.get(1)
        ?: sheetUrlOrId.trim().takeIf { it.matches(Regex("[A-Za-z0-9_-]{20,}")) }
        ?: throw IllegalArgumentException("'$sheetUrlOrId' is not a Google Sheets link or id.")
    return "https://docs.google.com/spreadsheets/d/$id/export?format=csv"
}

fun fetchSheetCsv(sheetUrlOrId: String): String = httpGet(sheetCsvUrl(sheetUrlOrId))

