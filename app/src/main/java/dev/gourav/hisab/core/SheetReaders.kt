package dev.gourav.hisab.core

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

class ImportException(message: String) : Exception(message)

typealias Table = List<List<String>>

enum class FileKind { XLSX, XLS, PDF, HTML, TEXT }

/** Reads the grid out of a spreadsheet. It goes by what the file contains, since many banks mislabel their downloads. */
object SheetReaders {
    private const val MAX_ROWS = 60_000
    private const val MAX_UNZIPPED = 120L * 1024 * 1024

    fun kind(bytes: ByteArray): FileKind {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        if (starts(0xD0, 0xCF, 0x11, 0xE0)) return FileKind.XLS
        if (starts(0x50, 0x4B)) return FileKind.XLSX
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1).lowercase()
        if (head.contains("%pdf-")) return FileKind.PDF
        if (head.contains("<html") || head.contains("<table") || head.contains("<!doctype html")) return FileKind.HTML
        return FileKind.TEXT
    }

    fun read(bytes: ByteArray): List<Table> = when (kind(bytes)) {
        FileKind.XLSX -> xlsx(bytes)
        FileKind.XLS -> XlsReader(bytes).sheets()
        FileKind.HTML -> listOf(html(decode(bytes)))
        FileKind.TEXT -> listOf(csv(decode(bytes)))
        FileKind.PDF -> throw ImportException("PDF statements are read separately.")
    }

    fun decode(b: ByteArray): String {
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        return when {
            at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> String(b, 3, b.size - 3, Charsets.UTF_8)
            at(0) == 0xFF && at(1) == 0xFE -> String(b, 2, b.size - 2, Charsets.UTF_16LE)
            at(0) == 0xFE && at(1) == 0xFF -> String(b, 2, b.size - 2, Charsets.UTF_16BE)
            else -> {
                val utf8 = String(b, Charsets.UTF_8)
                if (utf8.contains('\uFFFD')) String(b, Charset.forName("windows-1252")) else utf8
            }
        }
    }

    fun csv(text: String): Table {
        val sample = text.lineSequence().filter { it.isNotBlank() }.take(60).toList()
        val delimiter = listOf(',', '\t', ';', '|').maxByOrNull { d -> sample.map { l -> l.count { it == d } }.filter { it > 0 }.sumOf { minOf(it, 12) } } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isBlank()) -> { if (!quoted) cell.clear(); quoted = !quoted }
                !quoted && c == delimiter -> { row.add(cell.toString().trim()); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString().trim()); cell.clear()
                    if (row.any { it.isNotEmpty() }) rows.add(row)
                    row = ArrayList()
                    if (rows.size >= MAX_ROWS) return rows
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString().trim())
        if (row.any { it.isNotEmpty() }) rows.add(row)
        return rows
    }

    fun html(text: String): Table {
        fun plain(s: String) = s.replace(Regex("(?s)<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace(Regex("\\s+"), " ").trim()
        return Regex("(?is)<tr[^>]*>(.*?)</tr>").findAll(text).take(MAX_ROWS).map { r ->
            Regex("(?is)<t[dh][^>]*>(.*?)</t[dh]>").findAll(r.groupValues[1]).map { plain(it.groupValues[1]) }.toList()
        }.filter { r -> r.any { it.isNotEmpty() } }.toList()
    }

    // ---- .xlsx ----

    private fun xlsx(bytes: ByteArray): List<Table> {
        val parts = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name.removePrefix("/")
                if (name == "xl/sharedStrings.xml" || name == "xl/styles.xml" || name == "xl/workbook.xml" || name == "xl/_rels/workbook.xml.rels" || name.startsWith("xl/worksheets/sheet")) {
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNZIPPED) throw ImportException("This spreadsheet is too large to read on a phone. Split it into smaller files.")
                        out.write(buf, 0, n)
                    }
                    parts[name] = out.toByteArray()
                }
            }
        }
        if (parts.keys.none { it.startsWith("xl/worksheets/") }) throw ImportException("This isn't an Excel workbook.")

        val strings = ArrayList<String>()
        parts["xl/sharedStrings.xml"]?.let { data ->
            sax(data, object : DefaultHandler() {
                val sb = StringBuilder(); var inT = false; var phonetic = false
                override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q.local()) { "si" -> sb.clear(); "t" -> inT = !phonetic; "rPh" -> phonetic = true } }
                override fun endElement(u: String?, l: String?, q: String) { when (q.local()) { "si" -> strings.add(sb.toString()); "t" -> inT = false; "rPh" -> phonetic = false } }
                override fun characters(ch: CharArray, s: Int, n: Int) { if (inT) sb.append(ch, s, n) }
            })
        }

        val customFormats = HashMap<Int, String>()
        val styleIsDate = ArrayList<Boolean>()
        parts["xl/styles.xml"]?.let { data ->
            sax(data, object : DefaultHandler() {
                var inXfs = false
                override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
                    when (q.local()) {
                        "numFmt" -> customFormats[a.getValue("numFmtId")?.toIntOrNull() ?: -1] = a.getValue("formatCode") ?: ""
                        "cellXfs" -> inXfs = true
                        "xf" -> if (inXfs) { val id = a.getValue("numFmtId")?.toIntOrNull() ?: 0; styleIsDate.add(isDateFormat(id, customFormats[id])) }
                    }
                }
                override fun endElement(u: String?, l: String?, q: String) { if (q.local() == "cellXfs") inXfs = false }
            })
        }

        var date1904 = false
        val order = ArrayList<String>()
        val rels = HashMap<String, String>()
        parts["xl/_rels/workbook.xml.rels"]?.let { sax(it, object : DefaultHandler() {
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) { if (q.local() == "Relationship") rels[a.getValue("Id") ?: ""] = a.getValue("Target") ?: "" }
        }) }
        parts["xl/workbook.xml"]?.let { sax(it, object : DefaultHandler() {
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
                if (q.local() == "workbookPr") date1904 = a.getValue("date1904") in setOf("1", "true")
                if (q.local() == "sheet") rels[a.getValue("r:id") ?: ""]?.let { t -> order.add(if (t.startsWith("/")) t.drop(1) else "xl/$t") }
            }
        }) }
        val sheetNames = order.filter { it in parts }.ifEmpty { parts.keys.filter { it.startsWith("xl/worksheets/") }.sorted() }

        return sheetNames.map { name ->
            val rows = ArrayList<List<String>>()
            sax(parts.getValue(name), object : DefaultHandler() {
                var row = ArrayList<String>(); var col = 0; var type = ""; var style = 0; var collecting = false; val sb = StringBuilder()
                override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
                    when (q.local()) {
                        "row" -> row = ArrayList()
                        "c" -> {
                            col = a.getValue("r")?.let(::columnIndex) ?: row.size
                            type = a.getValue("t") ?: "n"; style = a.getValue("s")?.toIntOrNull() ?: 0; sb.clear()
                        }
                        "v", "t" -> collecting = true
                    }
                }
                override fun characters(ch: CharArray, s: Int, n: Int) { if (collecting) sb.append(ch, s, n) }
                override fun endElement(u: String?, l: String?, q: String) {
                    when (q.local()) {
                        "v", "t" -> collecting = false
                        "c" -> {
                            val raw = sb.toString()
                            val value = when (type) {
                                "s" -> raw.trim().toIntOrNull()?.let(strings::getOrNull) ?: ""
                                "str", "inlineStr", "d" -> raw
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                "e" -> ""
                                else -> raw.toDoubleOrNull()?.let { number(it, styleIsDate.getOrElse(style) { false }, date1904) } ?: raw
                            }
                            if (col < 256) { while (row.size < col) row.add(""); if (row.size == col) row.add(value.trim()) else row[col] = value.trim() }
                        }
                        "row" -> if (rows.size < MAX_ROWS && row.any { it.isNotEmpty() }) rows.add(row)
                    }
                }
            })
            rows
        }
    }

    private fun String.local() = substringAfter(':')

    private fun columnIndex(ref: String): Int {
        var n = 0
        for (c in ref) { if (!c.isLetter()) break; n = n * 26 + (c.uppercaseChar() - 'A' + 1) }
        return n - 1
    }

    private fun sax(data: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance()
        // A statement never needs outside entities, so don't let a crafted file ask for any.
        for ((feature, on) in listOf("http://xml.org/sax/features/external-general-entities" to false, "http://xml.org/sax/features/external-parameter-entities" to false)) {
            runCatching { factory.setFeature(feature, on) }
        }
        if (String(data, 0, minOf(data.size, 1024), Charsets.ISO_8859_1).contains("<!DOCTYPE", true)) throw ImportException("This spreadsheet has an unusual structure and can't be read safely.")
        factory.newSAXParser().parse(ByteArrayInputStream(data), handler)
    }

    fun isDateFormat(id: Int, code: String?): Boolean {
        if (id in 14..17 || id == 22 || id in 27..31) return true
        val c = code?.replace(Regex("\"[^\"]*\"|\\[[^\\]]*]|\\\\."), "")?.lowercase() ?: return false
        return c.contains('d') && c.contains('m') || c.contains("yy")
    }

    fun number(v: Double, isDate: Boolean, date1904: Boolean): String {
        if (isDate && v >= 1 && v < 2_958_466) {
            val base = if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 30)
            val day = base.plusDays(v.toLong())
            val seconds = Math.round((v - Math.floor(v)) * 86400)
            return if (seconds in 1..86399) LocalDateTime.of(day, java.time.LocalTime.ofSecondOfDay(seconds)).toString().replace('T', ' ') else day.toString()
        }
        return java.math.BigDecimal(v).round(java.math.MathContext(15)).stripTrailingZeros().toPlainString()
    }
}

/** Reads old-style .xls workbooks (BIFF8 inside an OLE container), which several Indian banks still send. */
class XlsReader(private val bytes: ByteArray) {
    private val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val sectorSize = 1 shl buf.getShort(30).toInt()
    private fun offset(sector: Int) = (sector + 1) * sectorSize

    private fun workbookStream(): ByteArray {
        val fat = ArrayList<Int>()
        val difat = ArrayList<Int>()
        for (i in 0 until 109) buf.getInt(76 + i * 4).let { if (it >= 0) difat.add(it) }
        var next = buf.getInt(68)
        var guard = 0
        while (next >= 0 && guard++ < 10_000) {
            val o = offset(next)
            for (i in 0 until sectorSize / 4 - 1) buf.getInt(o + i * 4).let { if (it >= 0) difat.add(it) }
            next = buf.getInt(o + sectorSize - 4)
        }
        for (s in difat) for (i in 0 until sectorSize / 4) fat.add(buf.getInt(offset(s) + i * 4))

        fun chain(start: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var s = start
            var n = 0
            while (s >= 0 && s < fat.size && n++ < fat.size) {
                val o = offset(s)
                out.write(bytes, o, minOf(sectorSize, bytes.size - o).coerceAtLeast(0))
                s = fat[s]
            }
            return out.toByteArray()
        }

        val dir = chain(buf.getInt(48))
        val d = ByteBuffer.wrap(dir).order(ByteOrder.LITTLE_ENDIAN)
        class Entry(val name: String, val start: Int, val size: Int)
        val entries = (0 until dir.size / 128).map { i ->
            val len = (d.getShort(i * 128 + 64).toInt() - 2).coerceIn(0, 62)
            Entry(String(dir, i * 128, len, Charsets.UTF_16LE), d.getInt(i * 128 + 116), d.getInt(i * 128 + 120))
        }
        if (entries.any { it.name == "EncryptedPackage" }) throw ImportException(LOCKED)
        val wb = entries.firstOrNull { it.name == "Workbook" || it.name == "Book" } ?: throw ImportException("This isn't an Excel workbook.")
        if (wb.size >= buf.getInt(56)) return chain(wb.start).copyOf(wb.size)

        // Very small workbooks live in the mini stream.
        val mini = chain(entries[0].start)
        val miniFat = ByteBuffer.wrap(chain(buf.getInt(60))).order(ByteOrder.LITTLE_ENDIAN)
        val out = java.io.ByteArrayOutputStream()
        var s = wb.start
        while (s >= 0 && s * 4 + 4 <= miniFat.capacity() && out.size() < wb.size) {
            out.write(mini, s * 64, 64)
            s = miniFat.getInt(s * 4)
        }
        return out.toByteArray().copyOf(wb.size)
    }

    private class Rec(val id: Int, val data: ByteArray, val at: Int)

    fun sheets(): List<Table> = try { parse() } catch (e: ImportException) { throw e } catch (e: Exception) { throw ImportException("This Excel file looks damaged. Try downloading it again, or save it as CSV.") }

    private fun parse(): List<Table> {
        val wb = workbookStream()
        val records = ArrayList<Rec>()
        val b = ByteBuffer.wrap(wb).order(ByteOrder.LITTLE_ENDIAN)
        var p = 0
        while (p + 4 <= wb.size) {
            val id = b.getShort(p).toInt() and 0xFFFF
            val len = b.getShort(p + 2).toInt() and 0xFFFF
            if (p + 4 + len > wb.size) break
            records.add(Rec(id, wb.copyOfRange(p + 4, p + 4 + len), p))
            p += 4 + len
        }
        val strings = ArrayList<String>()
        val formats = HashMap<Int, String>()
        val xfFormat = ArrayList<Int>()
        var date1904 = false
        val sheetStarts = LinkedHashSet<Int>()

        var i = 0
        while (i < records.size) {
            val r = records[i]
            when (r.id) {
                0x2F -> throw ImportException(LOCKED)
                0x22 -> date1904 = r.u16(0) == 1
                0x85 -> if (r.data.size > 5 && r.data[5].toInt() == 0) sheetStarts.add(r.i32(0))
                0x41E -> formats[r.u16(0)] = Cursor(listOf(r.data), 2).string16()
                0xE0 -> xfFormat.add(r.u16(2))
                0xFC -> {
                    val chunks = arrayListOf(r.data)
                    while (i + 1 < records.size && records[i + 1].id == 0x3C) chunks.add(records[++i].data)
                    val c = Cursor(chunks, 4)
                    val count = c.i32()
                    repeat(count) { strings.add(c.string16()) }
                }
            }
            i++
        }
        fun fmt(xf: Int, v: Double): String {
            val f = xfFormat.getOrElse(xf) { 0 }
            return SheetReaders.number(v, SheetReaders.isDateFormat(f, formats[f]), date1904)
        }

        return sheetStarts.map { start ->
            val cells = java.util.TreeMap<Int, java.util.TreeMap<Int, String>>()
            fun put(row: Int, col: Int, v: String) { if (col < 256) cells.getOrPut(row) { java.util.TreeMap() }[col] = v.trim() }
            var idx = records.indexOfFirst { it.at == start } + 1
            var depth = 0
            var pendingString: Pair<Int, Int>? = null
            while (idx in 1 until records.size) {
                val r = records[idx++]
                if (r.id == 0x809) depth++
                if (r.id == 0x0A) { if (depth == 0) break; depth-- }
                if (depth > 0) continue
                when (r.id) {
                    0xFD -> put(r.u16(0), r.u16(2), strings.getOrElse(r.i32(6)) { "" })
                    0x204 -> put(r.u16(0), r.u16(2), Cursor(listOf(r.data), 6).string16())
                    0x203 -> put(r.u16(0), r.u16(2), fmt(r.u16(4), r.f64(6)))
                    0x27E -> put(r.u16(0), r.u16(2), fmt(r.u16(4), rk(r.i32(6))))
                    0xBD -> { val first = r.u16(2); for (k in 0 until (r.data.size - 6) / 6) put(r.u16(0), first + k, fmt(r.u16(4 + k * 6), rk(r.i32(6 + k * 6)))) }
                    0x06 -> if (r.u16(12) == 0xFFFF) { if (r.data[6].toInt() == 0) pendingString = r.u16(0) to r.u16(2) } else put(r.u16(0), r.u16(2), fmt(r.u16(4), r.f64(6)))
                    0x207 -> pendingString?.let { (row, col) -> put(row, col, Cursor(listOf(r.data), 0).string16()); pendingString = null }
                }
            }
            cells.values.map { row -> (0..row.lastKey()).map { row[it] ?: "" } }.filter { r -> r.any { it.isNotEmpty() } }
        }
    }

    private fun rk(v: Int): Double {
        val x = if (v and 2 != 0) (v shr 2).toDouble() else Double.fromBits((v.toLong() and 0xFFFFFFFCL) shl 32)
        return if (v and 1 != 0) x / 100 else x
    }

    private fun Rec.u16(o: Int) = (data[o].toInt() and 0xFF) or ((data[o + 1].toInt() and 0xFF) shl 8)
    private fun Rec.i32(o: Int) = u16(o) or (u16(o + 2) shl 16)
    private fun Rec.f64(o: Int) = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getDouble(o)

    /** Walks string data that can be split across several records at any character. */
    private class Cursor(val chunks: List<ByteArray>, var pos: Int) {
        var chunk = 0
        fun u8(): Int {
            while (pos >= chunks[chunk].size) { chunk++; pos = 0 }
            return chunks[chunk][pos++].toInt() and 0xFF
        }
        fun u16() = u8() or (u8() shl 8)
        fun i32() = u16() or (u16() shl 16)
        fun string16(): String {
            val n = u16()
            var flags = u8()
            val runs = if (flags and 8 != 0) u16() else 0
            val ext = if (flags and 4 != 0) i32() else 0
            val sb = StringBuilder(n)
            repeat(n) {
                // A string continued in the next record starts again with its own flag byte.
                if (pos >= chunks[chunk].size && chunk + 1 < chunks.size) { chunk++; pos = 0; flags = (flags and 1.inv()) or (u8() and 1) }
                sb.append(if (flags and 1 != 0) u16().toChar() else u8().toChar())
            }
            repeat(runs * 4 + ext) { u8() }
            return sb.toString()
        }
    }

    private companion object {
        const val LOCKED = "This Excel file is locked with a password. Open it, save a copy without the password, and import that copy."
    }
}
