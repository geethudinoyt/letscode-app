package com.letscode.buddy.docs

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.letscode.buddy.ai.Chunker
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Turns PDF / TXT files into page-tagged plain text ready for chunking. */
class DocumentImporter(private val context: Context) {

    data class Extracted(
        val title: String,
        val kind: String, // "PDF" | "TXT"
        val pages: List<String>,
        val charCount: Int,
        val sizeBytes: Long,
    )

    suspend fun fromUri(uri: Uri, displayName: String? = null): Extracted = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = displayName?.takeIf { it.isNotBlank() }
            ?: queryDisplayName(uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "Document"
        val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Couldn't open that file.")
        if (bytes.isEmpty()) throw IOException("That file is empty.")
        if (bytes.size > MAX_BYTES) throw IOException("That file is larger than 30 MB. Split it or paste the key text instead.")
        when {
            mime.contains("pdf", ignoreCase = true) || name.endsWith(".pdf", ignoreCase = true) -> fromPdf(name, bytes)
            else -> fromPlainText(name, decodeText(bytes), bytes.size.toLong())
        }
    }

    fun fromPastedText(title: String, text: String): Extracted {
        val pages = Chunker.paginatePlainText(text)
        if (pages.isEmpty()) throw IOException("Paste some text first.")
        val chars = pages.sumOf { it.length }
        return Extracted(cleanTitle(title.ifBlank { "Pasted notes" }), "TXT", pages, chars, text.toByteArray().size.toLong())
    }

    fun loadSample(): Extracted {
        val text = context.assets.open("sample_handbook.txt").bufferedReader().use { it.readText() }
        val extracted = fromPlainText("HackNite 2026 Handbook", text, text.toByteArray().size.toLong())
        return extracted.copy(kind = "TXT")
    }

    private fun fromPlainText(name: String, text: String, sizeBytes: Long): Extracted {
        val pages = Chunker.paginatePlainText(text)
        if (pages.isEmpty() || pages.sumOf { it.length } < 20) {
            throw IOException("That file doesn't contain readable text.")
        }
        return Extracted(cleanTitle(name), "TXT", pages, pages.sumOf { it.length }, sizeBytes)
    }

    private fun fromPdf(name: String, bytes: ByteArray): Extracted {
        val document = try {
            PDDocument.load(bytes)
        } catch (e: Throwable) {
            throw IOException("This PDF couldn't be opened. It may be corrupted or password-protected.")
        }
        try {
            val pageCount = document.numberOfPages
            if (pageCount <= 0) throw IOException("This PDF has no pages.")
            val pages = ArrayList<String>(pageCount)
            val stripper = PDFTextStripper()
            stripper.sortByPosition = true
            for (p in 1..pageCount) {
                stripper.startPage = p
                stripper.endPage = p
                val raw = runCatching { stripper.getText(document) }.getOrElse { "" }
                pages += Chunker.normalize(raw)
            }
            val total = pages.sumOf { it.length }
            if (total < 20) {
                throw IOException("This PDF has no selectable text (it looks like scanned images). Paste the text instead.")
            }
            return Extracted(cleanTitle(name), "PDF", pages, total, bytes.size.toLong())
        } finally {
            runCatching { document.close() }
        }
    }

    private fun decodeText(bytes: ByteArray): String {
        var text = String(bytes, Charsets.UTF_8)
        if (text.startsWith("\uFEFF")) text = text.substring(1)
        val bad = text.count { it == '\uFFFD' }
        if (bad > 8 && bad > text.length / 20) {
            // Probably UTF-16 or a legacy encoding; UTF-16LE is the common Windows case.
            runCatching { String(bytes, Charsets.UTF_16) }.getOrNull()?.let { if (it.count { c -> c == '\uFFFD' } < bad) text = it }
        }
        return text.filter { it == '\n' || it == '\t' || it == '\r' || it.code >= 32 }.replace("\u0000", "")
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun cleanTitle(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val noExt = base.replace(Regex("\\.(pdf|txt|text|md|markdown)$", RegexOption.IGNORE_CASE), "")
        val cleaned = noExt.replace(Regex("[_]+"), " ").replace(Regex("\\s+"), " ").trim()
        return cleaned.ifBlank { "Untitled document" }.take(80)
    }

    companion object {
        const val MAX_BYTES = 30L * 1024 * 1024
    }
}
