package dev.qwenoffline.ai

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln
import java.security.MessageDigest

/** On-device, subject-aware document memory backed by SQLite FTS4. */
class KnowledgeVault(context: Context) : SQLiteOpenHelper(context.applicationContext, "qwen_knowledge.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE documents (
            id TEXT PRIMARY KEY NOT NULL,
            title TEXT NOT NULL,
            subject TEXT NOT NULL,
            mime_type TEXT NOT NULL,
            source_uri TEXT NOT NULL,
            imported_at INTEGER NOT NULL,
            character_count INTEGER NOT NULL
        )""".trimIndent())
        db.execSQL("CREATE VIRTUAL TABLE chunks USING fts4(document_id, title, subject, chunk_index, body, tokenize=unicode61)")
        db.execSQL("CREATE INDEX documents_subject_idx ON documents(subject)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema migrations are intentionally explicit; never silently drop a user's study memory.
    }

    suspend fun addDocument(
        title: String,
        subject: String,
        mimeType: String,
        sourceUri: String,
        text: String
    ): String = withContext(Dispatchers.IO) {
        val cleanText = text.replace("\u0000", " ").trim()
        require(cleanText.isNotBlank()) { "متن قابل جست‌وجویی از فایل استخراج نشد." }
        val id = sha256("$title\n$subject\n$cleanText")
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("chunks", "document_id = ?", arrayOf(id))
            val doc = ContentValues().apply {
                put("id", id)
                put("title", title)
                put("subject", subject.ifBlank { "عمومی" })
                put("mime_type", mimeType)
                put("source_uri", sourceUri)
                put("imported_at", System.currentTimeMillis())
                put("character_count", cleanText.length)
            }
            db.insertWithOnConflict("documents", null, doc, SQLiteDatabase.CONFLICT_REPLACE)

            val chunks = chunkText(cleanText, maxChars = 2600, overlap = 260)
            chunks.forEachIndexed { index, chunk ->
                val row = ContentValues().apply {
                    put("document_id", id)
                    put("title", title)
                    put("subject", subject.ifBlank { "عمومی" })
                    put("chunk_index", index)
                    put("body", chunk)
                }
                db.insert("chunks", null, row)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        id
    }

    fun search(query: String, limit: Int = 6, subject: String? = null): List<VaultChunk> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}_]+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(12)
        if (terms.isEmpty()) return emptyList()
        val match = terms.joinToString(" OR ") { "\"${it.replace("\"", "") }\"" }
        val sql = if (subject.isNullOrBlank()) {
            "SELECT rowid, document_id, title, subject, chunk_index, body, matchinfo(chunks, 'pcnalx') FROM chunks WHERE chunks MATCH ? LIMIT ?"
        } else {
            "SELECT rowid, document_id, title, subject, chunk_index, body, matchinfo(chunks, 'pcnalx') FROM chunks WHERE chunks MATCH ? AND subject = ? LIMIT ?"
        }
        val candidateLimit = limit.coerceIn(1, 30) * 5
        val args = if (subject.isNullOrBlank()) arrayOf(match, candidateLimit.toString())
        else arrayOf(match, subject, candidateLimit.toString())
        val totalChunks = readableDatabase.rawQuery("SELECT COUNT(*) FROM chunks", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0).coerceAtLeast(1) else 1
        }
        val result = mutableListOf<VaultChunk>()
        readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val score = bm25(cursor.getBlob(6), totalChunks)
                result += VaultChunk(
                    rowId = cursor.getLong(0),
                    documentId = cursor.getString(1),
                    title = cursor.getString(2),
                    subject = cursor.getString(3),
                    chunkIndex = cursor.getInt(4),
                    body = cursor.getString(5),
                    score = score
                )
            }
        }
        return result.sortedByDescending { it.score }.take(limit.coerceIn(1, 30))
    }

    /** BM25-style ranking computed from SQLite FTS4 matchinfo (pcnalx). */
    private fun bm25(blob: ByteArray?, totalChunks: Int): Double {
        if (blob == null || blob.size < 52 || blob.size % 4 != 0) return 0.0
        val data = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        val phraseCount = data.getInt(0)
        val columnCount = data.getInt(4)
        val rowCount = data.getInt(8).coerceAtLeast(totalChunks)
        val bodyColumn = 4
        if (phraseCount <= 0 || columnCount <= bodyColumn) return 0.0
        val averageBodyLength = data.getInt((3 + bodyColumn) * 4).coerceAtLeast(1).toDouble()
        val documentLength = data.getInt((3 + columnCount + bodyColumn) * 4).coerceAtLeast(1).toDouble()
        val xStart = 3 + 2 * columnCount
        val k1 = 1.2
        val b = 0.75
        var score = 0.0
        for (phrase in 0 until phraseCount) {
            val offset = (xStart + (phrase * columnCount + bodyColumn) * 3) * 4
            if (offset + 12 > blob.size) break
            val termFrequency = data.getInt(offset / 4).toDouble()
            val documentFrequency = data.getInt(offset / 4 + 1).coerceAtLeast(0).toDouble()
            if (termFrequency <= 0.0) continue
            val idf = ln(1.0 + (rowCount - documentFrequency + 0.5) / (documentFrequency + 0.5))
            val denominator = termFrequency + k1 * (1.0 - b + b * documentLength / averageBodyLength)
            score += idf * (termFrequency * (k1 + 1.0)) / denominator
        }
        return score
    }

    suspend fun listDocuments(): List<VaultDocument> = withContext(Dispatchers.IO) {
        val result = mutableListOf<VaultDocument>()
        readableDatabase.rawQuery(
            "SELECT id, title, subject, mime_type, imported_at, character_count FROM documents ORDER BY imported_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += VaultDocument(
                    id = cursor.getString(0),
                    title = cursor.getString(1),
                    subject = cursor.getString(2),
                    mimeType = cursor.getString(3),
                    importedAt = cursor.getLong(4),
                    characterCount = cursor.getInt(5)
                )
            }
        }
        result
    }

    suspend fun documentCount(): Int = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM documents", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    suspend fun deleteDocument(id: String) = withContext(Dispatchers.IO) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("chunks", "document_id = ?", arrayOf(id))
            writableDatabase.delete("documents", "id = ?", arrayOf(id))
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun buildContext(query: String, limit: Int = 4, maxChars: Int = 6500): String {
        val matches = search(query, limit)
        if (matches.isEmpty()) return ""
        val out = StringBuilder("\n\n[منابع بازیابی‌شده از کتابخانهٔ محلی؛ فقط در صورت ارتباط استفاده کن]\n")
        for (match in matches) {
            val entry = "\n[${match.subject} | ${match.title} | بخش ${match.chunkIndex + 1}]\n${match.body}\n"
            if (out.length + entry.length > maxChars) break
            out.append(entry)
        }
        out.append("\nاگر منبع برای پاسخ کافی نیست، این موضوع را روشن بگو.\n")
        return out.toString()
    }

    private fun chunkText(text: String, maxChars: Int, overlap: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxChars, text.length)
            if (end < text.length) {
                val boundary = text.lastIndexOfAny(charArrayOf('\n', '.', '؟', '!', '؛', ' '), end)
                if (boundary > start + maxChars / 2) end = boundary + 1
            }
            result += text.substring(start, end).trim()
            if (end >= text.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return result.filter { it.isNotBlank() }
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

data class VaultDocument(
    val id: String,
    val title: String,
    val subject: String,
    val mimeType: String,
    val importedAt: Long,
    val characterCount: Int
)

data class VaultChunk(
    val rowId: Long,
    val documentId: String,
    val title: String,
    val subject: String,
    val chunkIndex: Int,
    val body: String,
    val score: Double = 0.0
)
