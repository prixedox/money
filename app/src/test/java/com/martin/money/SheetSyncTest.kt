package com.martin.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate

class SheetSyncTest {
    private val snapshot = Snapshot(
        id = 7, epochDay = LocalDate.of(2026, 11, 23).toEpochDay(), degiroEur = 78829.0, coinbaseEur = 15555.0,
        t212Czk = 864552.0, eurCzk = 24.43, t212Principal = 745750.0, degiroPrincipal = 1148550.0, cryptoPrincipal = 411268.0,
    )

    @Test
    fun rowUsesSheetHeadersAndIsoDate() {
        val row = sheetRow(snapshot)
        assertEquals("2026-11-23", row.getString("date"))
        val v = row.getJSONObject("values")
        assertEquals(1_894_300.0, v.getDouble("stocks principal"), 0.0)
        assertEquals(3_170_353.0, v.getDouble("total czk"), 1.0)
        assertEquals(0.3751, v.getDouble("profit %"), 0.0001)
        // Every header of the real sheet is covered.
        val headers = "date,degiro,coinbase,t212 czk,exchange rate,t212 principal,degiro principal,stocks principal,crypto principal,stocks czk,crypto czk,total principal,total eur,total czk,profit,profit %,stocks weight,crypto weight,stocks profit,crypto profit".split(',')
        assertEquals(headers.toSet(), v.keySet())
    }

    @Test
    fun scriptTemplateGetsSecret() {
        val template = File("src/main/assets/sheet-sync.gs").readText()
        val script = sheetScript(template, "abc123")
        assertTrue(script.contains("const SECRET = 'abc123';"))
        assertTrue(!script.contains("__SECRET__"))
    }

    private class Response(val code: Int, val body: String = "", val location: String? = null)
    private class Request(val method: String, val path: String, val body: String)

    /** Minimal HTTP/1.1 server on a random port; one request per connection. */
    private fun serve(handler: (Request) -> Response): Pair<Int, () -> Unit> {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val thread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { s ->
                    val input = BufferedInputStream(s.getInputStream())
                    fun line(): String { val sb = StringBuilder(); while (true) { val c = input.read(); if (c == -1 || c == '\n'.code) break; if (c != '\r'.code) sb.append(c.toChar()) }; return sb.toString() }
                    val (method, path) = line().split(' ').let { it[0] to it[1] }
                    var length = 0
                    while (true) { val h = line(); if (h.isEmpty()) break; if (h.lowercase().startsWith("content-length:")) length = h.substringAfter(':').trim().toInt() }
                    val body = String(input.readNBytes(length))
                    val r = handler(Request(method, path, body))
                    val bytes = r.body.toByteArray()
                    val head = "HTTP/1.1 ${r.code} X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n" +
                        (r.location?.let { "Location: $it\r\n" } ?: "") + "\r\n"
                    s.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
                }
            }
        }.apply { isDaemon = true; start() }
        return server.localPort to { server.close(); thread.join(1000) }
    }

    @Test
    fun postFollowsAppsScriptRedirectWithGet() {
        var received = ""
        var echoMethod = ""
        val (port, stop) = serve { req ->
            if (req.path.startsWith("/exec")) { received = req.body; Response(302, location = "/echo?id=1") }
            else { echoMethod = req.method; Response(200, """{"ok":true,"results":[{"date":"2026-11-23","row":259,"updated":false}]}""") }
        }
        try {
            val result = postToSheet("http://127.0.0.1:$port/exec", sheetUpsertBody("s", listOf(snapshot)))
            assertEquals("GET", echoMethod)
            assertTrue(received.contains("\"secret\":\"s\""))
            assertEquals(259, result.getJSONArray("results").getJSONObject(0).getInt("row"))
        } finally {
            stop()
        }
    }

    @Test
    fun scriptErrorsAndHtmlAreReported() {
        val (port, stop) = serve { req ->
            if (req.path == "/bad") Response(200, """{"ok":false,"error":"Wrong secret"}""") else Response(200, "<html>Sign in</html>")
        }
        try {
            val base = "http://127.0.0.1:$port"
            assertTrue(runCatching { postToSheet("$base/bad", "{}") }.exceptionOrNull()!!.message!!.contains("Wrong secret"))
            assertTrue(runCatching { postToSheet("$base/html", "{}") }.exceptionOrNull()!!.message!!.contains("Anyone"))
        } finally {
            stop()
        }
    }

    private fun snap(id: Long, day: Long, degiro: Double, synced: Boolean) = Snapshot(id = id, epochDay = day, degiroEur = degiro,
        coinbaseEur = 1.0, t212Czk = 2.0, eurCzk = 25.0, t212Principal = 3.0, degiroPrincipal = 4.0, cryptoPrincipal = 5.0, synced = synced)

    @Test fun pullAddsChangesAndDeletesButKeepsUnsyncedAppEdits() {
        val local = listOf(
            snap(1, 100, 10.0, synced = true),  // unchanged in sheet
            snap(2, 101, 10.0, synced = true),  // edited in sheet
            snap(3, 102, 10.0, synced = true),  // deleted in sheet
            snap(4, 103, 99.0, synced = false), // edited in app, not pushed yet
            snap(5, 104, 10.0, synced = false), // new in app, not pushed yet
        )
        val sheet = listOf(snap(0, 100, 10.0, true), snap(0, 101, 20.0, true), snap(0, 103, 10.0, true), snap(0, 105, 30.0, true))
        val m = mergeFromSheet(local, sheet)
        assertEquals(listOf(snap(2, 101, 20.0, true), snap(0, 105, 30.0, true)), m.upserts)
        assertEquals(listOf(3L), m.deleteIds)
    }

    @Test fun emptySheetNeverWipesLocalData() {
        val error = runCatching { mergeFromSheet(listOf(snap(1, 100, 10.0, true)), emptyList()) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
