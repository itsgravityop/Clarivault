package app.clarivault.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Ultra-light SQLite search index over the vault's `.md` files.
 * Tries FTS5 first, then falls back cleanly to FTS4 or a plain LIKE table on
 * Android ROMs (such as some Vivo/iQOO Funtouch OS builds) where FTS5 is not
 * compiled into system SQLite.
 */
class VaultIndexDb(context: Context) : SQLiteOpenHelper(context, "clarivault_index.db", null, 2) {

    private enum class Mode { FTS5, FTS4, PLAIN }

    @Volatile
    private var activeMode: Mode? = null

    override fun onCreate(db: SQLiteDatabase) {
        ensureSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        runCatching { db.execSQL("DROP TABLE IF EXISTS notes_fts") }
        runCatching { db.execSQL("DROP TABLE IF EXISTS notes_plain") }
        activeMode = null
        ensureSchema(db)
    }

    private fun ensureSchema(db: SQLiteDatabase): Mode {
        activeMode?.let { return it }

        // 1) Detect existing table first
        if (tableExists(db, "notes_plain")) {
            return Mode.PLAIN.also { activeMode = it }
        }
        if (tableExists(db, "notes_fts")) {
            val sql = runCatching {
                db.rawQuery(
                    "SELECT sql FROM sqlite_master WHERE type='table' AND name='notes_fts'",
                    null
                ).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
            }.getOrDefault("")
            val detected = if (sql.contains("fts5", ignoreCase = true)) Mode.FTS5 else Mode.FTS4
            return detected.also { activeMode = it }
        }

        // 2) Try creating FTS5
        val fts5Created = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(
                    path UNINDEXED,
                    title,
                    tags,
                    folder,
                    body,
                    tokenize = 'porter unicode61'
                )
                """.trimIndent()
            )
            true
        }.getOrDefault(false)
        if (fts5Created) return Mode.FTS5.also { activeMode = it }

        // 3) Fallback to FTS4 (widely supported on Android SQLite)
        val fts4Created = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts4(
                    path,
                    title,
                    tags,
                    folder,
                    body
                )
                """.trimIndent()
            )
            true
        }.getOrDefault(false)
        if (fts4Created) return Mode.FTS4.also { activeMode = it }

        // 4) Final fallback: plain SQLite table
        runCatching {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS notes_plain (
                    path TEXT PRIMARY KEY,
                    title TEXT,
                    tags TEXT,
                    folder TEXT,
                    body TEXT
                )
                """.trimIndent()
            )
        }
        return Mode.PLAIN.also { activeMode = it }
    }

    private fun tableExists(db: SQLiteDatabase, name: String): Boolean =
        runCatching {
            db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE name = ? LIMIT 1",
                arrayOf(name)
            ).use { it.moveToFirst() }
        }.getOrDefault(false)

    private fun tableName(mode: Mode): String = if (mode == Mode.PLAIN) "notes_plain" else "notes_fts"

    fun upsert(note: NoteFile) {
        if (note.isInTrash) {
            delete(note.relativePath)
            return
        }
        runCatching {
            val db = writableDatabase
            val mode = ensureSchema(db)
            val tbl = tableName(mode)
            db.delete(tbl, "path = ?", arrayOf(note.relativePath))
            val values = ContentValues().apply {
                put("path", note.relativePath)
                put("title", note.displayTitle)
                put("tags", note.allTags.joinToString(" "))
                put("folder", note.folder)
                put("body", note.body)
            }
            db.insert(tbl, null, values)
        }
    }

    fun delete(relativePath: String) {
        runCatching {
            val db = writableDatabase
            val mode = ensureSchema(db)
            db.delete(tableName(mode), "path = ?", arrayOf(relativePath))
        }
    }

    fun rebuildAll(notes: Collection<NoteFile>) {
        runCatching {
            val db = writableDatabase
            val mode = ensureSchema(db)
            val tbl = tableName(mode)
            db.beginTransaction()
            try {
                db.delete(tbl, null, null)
                for (note in notes) {
                    if (note.isInTrash) continue
                    val values = ContentValues().apply {
                        put("path", note.relativePath)
                        put("title", note.displayTitle)
                        put("tags", note.allTags.joinToString(" "))
                        put("folder", note.folder)
                        put("body", note.body)
                    }
                    db.insert(tbl, null, values)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    /**
     * Returns top matching relative file paths for smart local AI context retrieval.
     */
    fun searchRelevantPaths(query: String, excludedFolders: Set<String>, limit: Int = 5): List<String> {
        val tokens = query.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 }
            .distinct()
            .take(8)
        if (tokens.isEmpty()) return emptyList()

        return runCatching {
            val db = readableDatabase
            val mode = ensureSchema(db)
            val results = mutableListOf<String>()
            when (mode) {
                Mode.FTS5 -> {
                    val ftsQuery = tokens.joinToString(" OR ") { "$it*" }
                    db.rawQuery(
                        "SELECT path, folder FROM notes_fts WHERE notes_fts MATCH ? ORDER BY bm25(notes_fts) LIMIT ?",
                        arrayOf(ftsQuery, (limit * 2).toString())
                    ).use { cursor ->
                        while (cursor.moveToNext() && results.size < limit) {
                            val path = cursor.getString(0)
                            val folder = cursor.getString(1)
                            if (folder !in excludedFolders) results.add(path)
                        }
                    }
                }
                Mode.FTS4 -> {
                    val ftsQuery = tokens.joinToString(" OR ") { "$it*" }
                    db.rawQuery(
                        "SELECT path, folder FROM notes_fts WHERE notes_fts MATCH ? LIMIT ?",
                        arrayOf(ftsQuery, (limit * 2).toString())
                    ).use { cursor ->
                        while (cursor.moveToNext() && results.size < limit) {
                            val path = cursor.getString(0)
                            val folder = cursor.getString(1)
                            if (folder !in excludedFolders) results.add(path)
                        }
                    }
                }
                Mode.PLAIN -> {
                    val where = tokens.joinToString(" OR ") { "(title LIKE ? OR tags LIKE ? OR body LIKE ?)" }
                    val args = tokens.flatMap { t -> listOf("%$t%", "%$t%", "%$t%") } + (limit * 2).toString()
                    db.rawQuery(
                        "SELECT path, folder FROM notes_plain WHERE $where LIMIT ?",
                        args.toTypedArray()
                    ).use { cursor ->
                        while (cursor.moveToNext() && results.size < limit) {
                            val path = cursor.getString(0)
                            val folder = cursor.getString(1)
                            if (folder !in excludedFolders) results.add(path)
                        }
                    }
                }
            }
            results
        }.getOrDefault(emptyList())
    }
}
