package com.martin.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.util.Base64

class ConnectorsTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun cnbRateParses() {
        val text = "23.11.2026 #224\nzemě|měna|množství|kód|kurz\nAustrálie|dolar|1|AUD|14,794\nEMU|euro|1|EUR|24,455\nJaponsko|jen|100|JPY|15,123\n"
        assertEquals(CnbRate(LocalDate.of(2026, 11, 23), 24.455), parseCnb(text))
    }

    @Test
    fun t212SummaryParses() {
        val json = """{"cash":{"availableToTrade":120.5,"inPies":0,"reservedForOrders":0},"currency":"CZK","id":1,
            "investments":{"currentValue":864000,"realizedProfitLoss":0,"totalCost":745000,"unrealizedProfitLoss":119000},"totalValue":864552.3}"""
        assertEquals(T212Summary(864552.3, "CZK", 745000.0), parseT212Summary(json))
    }

    @Test
    fun coinbaseHoldingsAreValuedInEur() {
        val holdings = mutableMapOf<String, Double>()
        val next = parseCoinbaseAccounts(
            """{"accounts":[
                {"currency":"BTC","available_balance":{"value":"0.1","currency":"BTC"},"hold":{"value":"0.02","currency":"BTC"}},
                {"currency":"EUR","available_balance":{"value":"10","currency":"EUR"},"hold":{"value":"0","currency":"EUR"}},
                {"currency":"DOGE","available_balance":{"value":"0","currency":"DOGE"}},
                {"currency":"XYZ","available_balance":{"value":"5","currency":"XYZ"}}],
               "has_next":true,"cursor":"abc","size":4}""",
            holdings,
        )
        assertEquals("abc", next)
        val value = valueInEur(holdings, """{"data":{"currency":"EUR","rates":{"BTC":"0.00002","EUR":"1"}}}""")
        assertEquals(0.12 / 0.00002 + 10, value.totalEur, 1e-6)
        assertEquals(listOf("XYZ"), value.unpriced)
    }

    @Test
    fun coinbaseJwtIsValidEs256() {
        val key = parseEcPrivateKey(resource("test-ec-key.pem").replace("\n", "\\n"))
        val jwt = coinbaseJwt("organizations/o/apiKeys/k", key, "GET api.coinbase.com/api/v3/brokerage/accounts", 1_700_000_000, "ab12")
        val (h, p, s) = jwt.split('.')
        val dec = Base64.getUrlDecoder()
        assertTrue(String(dec.decode(h)).contains("\"alg\":\"ES256\""))
        val payload = String(dec.decode(p))
        assertTrue(payload, payload.contains("\"uri\":\"GET api.coinbase.com/api/v3/brokerage/accounts\""))
        assertTrue(payload.contains("\"exp\":1700000120"))

        val raw = dec.decode(s)
        assertEquals(64, raw.size)
        val pubPem = resource("test-ec-pub.pem").lines().filterNot { it.startsWith("-----") }.joinToString("")
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(pubPem)))
        val verifier = Signature.getInstance("SHA256withECDSAinP1363Format").apply { initVerify(pub); update("$h.$p".toByteArray()) }
        assertTrue("signature must verify against the matching public key", verifier.verify(raw))
    }

    @Test
    fun ed25519KeyIsRejectedWithHint() {
        val error = runCatching { parseEcPrivateKey("abc") }.exceptionOrNull()!!
        assertTrue(error.message!!.contains("ECDSA"))
    }

    @Test
    fun sheetUrlBecomesCsvExport() {
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1Ovpe51wyBEQTcMjwtOsr-I0RM6D9wscRgCx6aafNwC0/export?format=csv",
            sheetCsvUrl("https://docs.google.com/spreadsheets/d/1Ovpe51wyBEQTcMjwtOsr-I0RM6D9wscRgCx6aafNwC0/edit?usp=sharing"),
        )
    }
}
