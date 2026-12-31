package dev.qwenoffline.ai

import android.content.Context
import android.net.Uri
import android.text.Html
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** Bounded, in-memory extraction. No archive entries are written to disk. */
object DocumentIngestor {
    private const val MAX_INPUT_BYTES = 30L * 1024L * 1024L
    private const val MAX_EXPANDED_BYTES = 60L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES = 4000

    val supportedExtensions = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "html", "htm", "yaml", "yml", "log",
        "kt", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "rs", "go", "sh", "sql",
        "pdf", "docx", "pptx", "xlsx", "epub", "rtf"
    )

    suspend fun extract(context: Context, uri: Uri): ExtractedDocument = withContext(Dispatchers.IO) {
        val name = queryDisplayName(context, uri)
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension !in supportedExtensions) {
            throw UnsupportedOperationException(
                "نوع فایل .$extension فعلاً استخراج متنی ندارد. فایل ذخیره نمی‌شود؛ برای تصویر/صوت/ویدئو باید ماژول تخصصی جداگانه اضافه شود."
            )
        }
        val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size > MAX_INPUT_BYTES) throw IOException("فایل بزرگ‌تر از سقف فعلی استخراج متنی (۳۰ مگابایت) است.")
        val text = when (extension) {
            "pdf" -> extractPdf(context, uri)
            "docx" -> extractOffice(context, uri, setOf("word/document.xml"))
            "pptx" -> extractOffice(context, uri, null, "ppt/slides/slide")
            "xlsx" -> extractOffice(context, uri, null, "xl/")
            "epub" -> extractEpub(context, uri)
            "html", "htm" -> readBounded(context, uri).toString(Charsets.UTF_8).let {
                Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString()
            }
            "rtf" -> readBounded(context, uri).toString(Charsets.UTF_8)
                .replace(Regex("\\\\'[0-9a-fA-F]{2}"), " ")
                .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), " ")
                .replace("{", " ").replace("}", " ")
            else -> readBounded(context, uri).toString(Charsets.UTF_8)
        }.replace('\u0000', ' ').trim()
        if (text.isBlank()) throw IOException("از این فایل متن قابل جست‌وجویی استخراج نشد؛ ممکن است PDF اسکن‌شده یا تصویر باشد.")
        ExtractedDocument(
            title = name,
            mimeType = context.contentResolver.getType(uri) ?: mimeFor(extension),
            text = text,
            sourceUri = uri.toString(),
            extension = extension
        )
    }

    private fun extractPdf(context: Context, uri: Uri): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        val bytes = readBounded(context, uri)
        PDDocument.load(ByteArrayInputStream(bytes)).use { document ->
            if (document.numberOfPages > 1200) throw IOException("PDF بیش از ۱۲۰۰ صفحه دارد؛ آن را به بخش‌های کوچک‌تر تقسیم کن.")
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
                startPage = 1
                endPage = document.numberOfPages
            }
            return stripper.getText(document).take(12_000_000)
        }
    }

    private fun extractOffice(
        context: Context,
        uri: Uri,
        exactEntries: Set<String>? = null,
        prefix: String? = null
    ): String {
        val selected = mutableListOf<Pair<String, ByteArray>>()
        var expanded = 0L
        var entries = 0
        val archive = readBounded(context, uri)
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entries > MAX_ZIP_ENTRIES) throw IOException("آرشیو Office بیش از حد فایل داخلی دارد.")
                val name = entry.name
                val isTarget = exactEntries?.contains(name) == true ||
                    (prefix == "ppt/slides/slide" && name.matches(Regex("ppt/slides/slide\\d+\\.xml"))) ||
                    (prefix == "xl/" && (name == "xl/sharedStrings.xml" || name.matches(Regex("xl/worksheets/sheet\\d+\\.xml"))))
                if (!entry.isDirectory) {
                    val bytes = readZipEntryBounded(zip, MAX_EXPANDED_BYTES - expanded)
                    expanded += bytes.size
                    if (isTarget) selected += name to bytes
                }
                zip.closeEntry()
                if (expanded > MAX_EXPANDED_BYTES) throw IOException("حجم بازشدهٔ فایل Office از سقف ایمن عبور کرد.")
            }
        }
        if (selected.isEmpty()) throw IOException("ساختار مورد انتظار در فایل Office پیدا نشد.")
        return selected.sortedBy { it.first }.joinToString("\n\n") { (name, bytes) ->
            "[$name]\n${xmlText(bytes)}"
        }
    }

    private fun extractEpub(context: Context, uri: Uri): String {
        val pages = mutableListOf<Pair<String, String>>()
        var expanded = 0L
        var entries = 0
        val archive = readBounded(context, uri)
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entries > MAX_ZIP_ENTRIES) throw IOException("EPUB بیش از حد فایل داخلی دارد.")
                if (!entry.isDirectory) {
                    val bytes = readZipEntryBounded(zip, MAX_EXPANDED_BYTES - expanded)
                    expanded += bytes.size
                    if (entry.name.endsWith(".xhtml", true) || entry.name.endsWith(".html", true) || entry.name.endsWith(".htm", true)) {
                        val html = bytes.toString(Charsets.UTF_8)
                        pages += entry.name to Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString()
                    }
                }
                zip.closeEntry()
                if (expanded > MAX_EXPANDED_BYTES) throw IOException("حجم بازشدهٔ EPUB از سقف ایمن عبور کرد.")
            }
        }
        return pages.sortedBy { it.first }.joinToString("\n\n") { (name, text) -> "[$name]\n$text" }
    }

    private fun xmlText(bytes: ByteArray): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        val out = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT) {
                val value = parser.text?.trim().orEmpty()
                if (value.isNotEmpty()) out.append(value).append(' ')
            }
            event = parser.next()
        }
        return out.toString()
    }

    private fun readZipEntryBounded(zip: ZipInputStream, remaining: Long): ByteArray {
        if (remaining <= 0L) throw IOException("سقف حجم آرشیو پر شده است.")
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            if (output.size().toLong() + count > remaining) throw IOException("فایل فشرده احتمالاً بیش از حد بزرگ یا فشرده‌سازی‌شده است.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun readBounded(context: Context, uri: Uri): ByteArray {
        val output = ByteArrayOutputStream()
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size().toLong() + count > MAX_INPUT_BYTES) throw IOException("فایل از سقف ۳۰ مگابایت استخراج متنی بزرگ‌تر است.")
                output.write(buffer, 0, count)
            }
        } ?: throw IOException("فایل قابل خواندن نیست.")
        return output.toByteArray()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        val projection = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index) ?: "document"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "document"
    }

    private fun mimeFor(extension: String): String = when (extension) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "epub" -> "application/epub+zip"
        else -> "text/plain"
    }
}

data class ExtractedDocument(
    val title: String,
    val mimeType: String,
    val text: String,
    val sourceUri: String,
    val extension: String
)
