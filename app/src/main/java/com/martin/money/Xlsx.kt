package com.martin.money

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reads the first worksheet of an .xlsx file into rows of cell text. Numbers stay in their raw form
 * (dates are Excel serial numbers). Old binary .xls is rejected with a hint.
 */
fun readXlsx(bytes: ByteArray): List<List<String>> {
    require(!(bytes.size > 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte())) {
        "This is an old .xls file. Open it in Google Sheets or Excel and save it as .xlsx, or export as CSV."
    }
    val parts = mutableMapOf<String, ByteArray>()
    // Read via the central directory: Money Manager writes local headers with size 0, which ZipInputStream rejects.
    val tmp = File.createTempFile("import", ".xlsx")
    try {
        tmp.writeBytes(bytes)
        ZipFile(tmp).use { zip ->
            zip.entries().asSequence()
                .filter { it.name == "xl/sharedStrings.xml" || it.name.startsWith("xl/worksheets/sheet") }
                .forEach { entry -> parts[entry.name] = zip.getInputStream(entry).use { it.readBytes() } }
        }
    } catch (e: java.util.zip.ZipException) {
        throw IllegalArgumentException("Not an .xlsx file (${e.message}).", e)
    } finally {
        tmp.delete()
    }
    val sheetName = parts.keys.filter { it.startsWith("xl/worksheets/sheet") }
        .minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }
        ?: throw IllegalArgumentException("Not an .xlsx file: no worksheet inside.")

    val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
    fun Element.children(name: String): List<Element> =
        getElementsByTagNameNS("*", name).let { list -> (0 until list.length).map { list.item(it) as Element } }

    val shared = parts["xl/sharedStrings.xml"]?.let { xml ->
        builder.parse(ByteArrayInputStream(xml)).documentElement.children("si").map { si ->
            si.children("t").joinToString("") { it.textContent }
        }
    } ?: emptyList()

    val sheet = builder.parse(ByteArrayInputStream(parts.getValue(sheetName))).documentElement
    return sheet.children("row").map { row ->
        val cells = sortedMapOf<Int, String>()
        row.children("c").forEachIndexed { i, c ->
            val ref = c.getAttribute("r")
            val col = if (ref.isNotEmpty()) columnIndex(ref) else i
            val value = c.children("v").firstOrNull()?.textContent.orEmpty()
            cells[col] = when (c.getAttribute("t")) {
                "s" -> shared.getOrElse(value.toInt()) { error("Shared string $value missing in $sheetName") }
                "inlineStr" -> c.children("t").joinToString("") { it.textContent }
                else -> value
            }
        }
        val width = (cells.keys.maxOrNull() ?: -1) + 1
        List(width) { cells[it].orEmpty() }
    }
}

/** "AB12" → 27 (zero-based column). */
fun columnIndex(cellRef: String): Int =
    cellRef.takeWhile { it.isLetter() }.fold(0) { acc, ch -> acc * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
