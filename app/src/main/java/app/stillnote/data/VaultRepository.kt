package app.stillnote.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Reads and writes plain-text `.md` files with YAML frontmatter.
 * Works with either an app-private default vault (`files/StillnoteVault/`) or any
 * user-selected Obsidian folder via Android Storage Access Framework (`DocumentFile`).
 */
class VaultRepository(
    private val context: Context,
    private val indexDb: VaultIndexDb
) {
    private val defaultRoot: File
        get() {
            // Preserve existing StillnoteVault folder on upgrades so user notes are never hidden.
            val legacy = File(context.filesDir, "StillnoteVault")
            if (legacy.exists() && legacy.listFiles()?.isNotEmpty() == true) return legacy
            return File(context.filesDir, "ClarivaultVault").apply { mkdirs() }
        }

    suspend fun loadAll(treeUriString: String?): List<NoteFile> = withContext(Dispatchers.IO) {
        val loaded = if (!treeUriString.isNullOrBlank()) {
            loadFromSaf(Uri.parse(treeUriString))
        } else {
            ensureSeedNotesIfEmpty()
            loadFromInternal()
        }
        indexDb.rebuildAll(loaded)
        loaded.sortedByDescending { it.updatedAt }
    }

    suspend fun save(note: NoteFile, treeUriString: String?): NoteFile = withContext(Dispatchers.IO) {
        val updated = note.copy(updatedAt = System.currentTimeMillis())
        val raw = MarkdownCodec.serialize(updated)
        if (!treeUriString.isNullOrBlank()) {
            saveToSaf(Uri.parse(treeUriString), updated.relativePath, raw)
        } else {
            val file = File(defaultRoot, updated.relativePath)
            file.parentFile?.mkdirs()
            file.writeText(raw, Charsets.UTF_8)
        }
        indexDb.upsert(updated)
        updated
    }

    suspend fun delete(relativePath: String, treeUriString: String?) = withContext(Dispatchers.IO) {
        if (!treeUriString.isNullOrBlank()) {
            deleteFromSaf(Uri.parse(treeUriString), relativePath)
        } else {
            File(defaultRoot, relativePath).delete()
        }
        indexDb.delete(relativePath)
    }

    suspend fun rename(oldPath: String, newPath: String, treeUriString: String?): Boolean =
        withContext(Dispatchers.IO) {
            if (oldPath == newPath) return@withContext false
            if (!treeUriString.isNullOrBlank()) {
                val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return@withContext false
                val existing = findSafFile(root, oldPath) ?: return@withContext false
                val content = readSafText(existing) ?: return@withContext false
                saveToSaf(Uri.parse(treeUriString), newPath, content)
                existing.delete()
                indexDb.delete(oldPath)
                indexDb.upsert(MarkdownCodec.parse(newPath, content, System.currentTimeMillis()))
                true
            } else {
                val oldFile = File(defaultRoot, oldPath)
                val newFile = File(defaultRoot, newPath)
                if (!oldFile.exists() || newFile.exists()) return@withContext false
                newFile.parentFile?.mkdirs()
                val ok = oldFile.renameTo(newFile)
                if (ok) {
                    indexDb.delete(oldPath)
                    indexDb.upsert(MarkdownCodec.parse(newPath, newFile.readText(Charsets.UTF_8), newFile.lastModified()))
                }
                ok
            }
        }

    fun getDefaultVaultPath(): String = defaultRoot.absolutePath

    private fun loadFromInternal(): List<NoteFile> {
        val out = mutableListOf<NoteFile>()
        defaultRoot.walkTopDown()
            .filter { it.isFile && it.extension.equals("md", ignoreCase = true) }
            .forEach { file ->
                val rel = file.relativeTo(defaultRoot).invariantSeparatorsPath
                val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                out.add(MarkdownCodec.parse(rel, raw, file.lastModified()))
            }
        return out
    }

    private fun loadFromSaf(treeUri: Uri): List<NoteFile> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val out = mutableListOf<NoteFile>()
        fun walk(dir: DocumentFile, prefix: String) {
            dir.listFiles().forEach { child ->
                val name = child.name ?: return@forEach
                if (name.startsWith(".")) return@forEach // skip .obsidian metadata
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    walk(child, rel)
                } else if (name.endsWith(".md", ignoreCase = true)) {
                    val raw = readSafText(child) ?: return@forEach
                    out.add(MarkdownCodec.parse(rel, raw, child.lastModified()))
                }
            }
        }
        walk(root, "")
        return out
    }

    private fun saveToSaf(treeUri: Uri, relativePath: String, content: String) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return
        val parts = relativePath.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        var dir: DocumentFile = root
        for (i in 0 until parts.lastIndex) {
            val folderName = parts[i]
            dir = dir.findFile(folderName)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(folderName)
                ?: return
        }
        val fileName = parts.last()
        val target = dir.findFile(fileName)
            ?: dir.createFile("text/markdown", fileName.removeSuffix(".md"))
            ?: return
        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }

    private fun deleteFromSaf(treeUri: Uri, relativePath: String) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return
        findSafFile(root, relativePath)?.delete()
    }

    private fun findSafFile(root: DocumentFile, relativePath: String): DocumentFile? {
        var current: DocumentFile = root
        for (part in relativePath.split('/').filter { it.isNotEmpty() }) {
            current = current.findFile(part) ?: return null
        }
        return current
    }

    private fun readSafText(file: DocumentFile): String? =
        runCatching {
            context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()

    private fun ensureSeedNotesIfEmpty() {
        val hasMd = defaultRoot.walkTopDown().any { it.isFile && it.extension.equals("md", ignoreCase = true) }
        if (hasMd) return

        val today = LocalDate.now()
        val todayStr = today.toString()
        val seedTasks = listOf(
            TaskItem("seed1", "Try toggling Today / Scheduled above", false, todayStr, "getting-started"),
            TaskItem("seed2", "Tap the pencil icon to edit a task", false, null, "getting-started"),
            TaskItem("seed3", "Import your Qwen 3.5 4B .gguf model in Settings", false, today.plusDays(1).toString(), "ai")
        )
        val seedNotes = listOf(
            NoteFile(
                relativePath = "Tasks/Tasks.md",
                folder = "Tasks",
                date = todayStr,
                updatedAt = System.currentTimeMillis() - 60_000L,
                tags = listOf("tasks"),
                body = MarkdownCodec.tasksToMarkdown(seedTasks, todayStr)
            ),
            NoteFile(
                relativePath = "Notes/Welcome to Clarivault.md",
                folder = "Notes",
                date = todayStr,
                updatedAt = System.currentTimeMillis(),
                tags = listOf("welcome", "guide"),
                body = """
                    # Welcome to Clarivault

                    Everything you write here is stored as plain `.md` files inside your chosen vault folder.

                    - [x] Relaxed typography & spacing
                    - [x] Plain Markdown tasks in `Tasks/Tasks.md`
                    - [ ] Connect your vault folder in Settings
                    - [ ] Try the separate offline AI tab with a local GGUF model

                    #welcome #guide
                """.trimIndent()
            )
        )
        seedNotes.forEach { note ->
            val f = File(defaultRoot, note.relativePath)
            f.parentFile?.mkdirs()
            f.writeText(MarkdownCodec.serialize(note), Charsets.UTF_8)
        }
    }
}
