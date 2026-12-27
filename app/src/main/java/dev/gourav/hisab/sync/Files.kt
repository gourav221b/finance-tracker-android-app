package dev.gourav.hisab.sync

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import dev.gourav.hisab.core.FileKind
import dev.gourav.hisab.core.ImportException
import dev.gourav.hisab.core.ParsedStatement
import dev.gourav.hisab.core.PdfStatement
import dev.gourav.hisab.core.SheetReaders
import dev.gourav.hisab.core.StatementParser
import dev.gourav.hisab.core.Table
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NeedsPassword(val wrong: Boolean) : Exception()

/** What came out of a file: either transactions, or a table whose columns can still be adjusted. */
class Opened(val name: String, val tables: List<Table>, val pdf: ParsedStatement?)

object Files {
    private const val MAX_BYTES = 40 * 1024 * 1024

    fun name(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "File"

    suspend fun open(context: Context, uri: Uri, password: String?): Opened = withContext(Dispatchers.IO) {
        val name = name(context, uri)
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32_768)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw ImportException("This file is over 40 MB. Export a shorter date range and try again.")
                }
                out.toByteArray()
            }
        } catch (e: ImportException) { throw e } catch (e: Exception) { null } ?: throw ImportException("Hisab couldn't open this file. Save it to your phone first, then pick it again.")
        if (bytes.isEmpty()) throw ImportException("This file is empty.")

        if (SheetReaders.kind(bytes) == FileKind.PDF) {
            val text = pdfText(context, bytes, password)
            if (text.isBlank()) throw ImportException("This PDF is a scanned picture, so it has no text to read. Ask your bank for an Excel or CSV statement.")
            val parsed = PdfStatement.parse(text)
            if (parsed.rows.isEmpty()) throw ImportException("No transactions found in this PDF. Your bank's Excel or CSV statement will work better.")
            return@withContext Opened(name, emptyList(), parsed)
        }
        val tables = try { SheetReaders.read(bytes) } catch (e: ImportException) { throw e } catch (e: Exception) { throw ImportException("This file isn't a statement Hisab can read. Try Excel, CSV or PDF.") }
        val useful = tables.filter { it.size > 1 }
        if (useful.isEmpty()) throw ImportException("There are no rows in this file.")
        // Put the sheet that looks most like a statement first.
        Opened(name, useful.sortedByDescending { if (StatementParser.detect(it).usable) it.size else 0 }, null)
    }

    private fun pdfText(context: Context, bytes: ByteArray, password: String?): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        try {
            PDDocument.load(bytes, password.orEmpty()).use { doc ->
                return PDFTextStripper().apply { sortByPosition = true }.getText(doc)
            }
        } catch (e: InvalidPasswordException) {
            throw NeedsPassword(wrong = !password.isNullOrEmpty())
        } catch (e: Exception) {
            throw ImportException("This PDF looks damaged. Download it again and retry.")
        } catch (e: OutOfMemoryError) {
            throw ImportException("This PDF is too large for your phone. Export a shorter date range.")
        }
    }
}
