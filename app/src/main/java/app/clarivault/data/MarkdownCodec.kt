package app.clarivault.data

import java.time.LocalDate
import java.util.UUID

/**
 * Pure, Obsidian-compatible Markdown & YAML frontmatter serializer/parser.
 */
object MarkdownCodec {

    private val INLINE_TAG_REGEX = Regex("(?:^|\\s)#([a-zA-Z][\\w-]*)")
    private val CHECKBOX_LINE_REGEX = Regex("^([-*]\\s+\\[)([ xX])(\\])", RegexOption.MULTILINE)
    private val TASK_LINE_REGEX = Regex("^[-*]\\s+\\[([ xX])\\]\\s+(.+)$")
    private val TASK_DATE_REGEX = Regex("📅\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val FIRST_HEADING_REGEX = Regex("^#\\s+(.+)$", RegexOption.MULTILINE)

    fun serialize(note: NoteFile): String = buildString {
        appendLine("---")
        appendLine("date: ${note.date}")
        if (!note.mood.isNullOrBlank()) appendLine("mood: ${note.mood}")
        if (note.tags.isNotEmpty()) appendLine("tags: [${note.tags.joinToString(", ")}]")
        if (note.aiCreated) appendLine("source: local-ai")
        if (!note.deletedFrom.isNullOrBlank()) appendLine("deleted_from: ${note.deletedFrom}")
        if (note.deletedAt != null) appendLine("deleted_at: ${note.deletedAt}")
        appendLine("---")
        appendLine()
        append(note.body)
    }

    fun parse(relativePath: String, raw: String, lastModifiedMs: Long): NoteFile {
        val folder = relativePath.substringBefore('/', missingDelimiterValue = "Notes")
        var date = LocalDate.now().toString()
        var mood: String? = null
        var tags = emptyList<String>()
        var aiCreated = false
        var deletedFrom: String? = null
        var deletedAt: Long? = null
        var body = raw

        if (raw.startsWith("---\n") || raw.startsWith("---\r\n")) {
            val endIdx = raw.indexOf("\n---", startIndex = 3)
            if (endIdx != -1) {
                val frontmatter = raw.substring(4, endIdx).lines()
                for (line in frontmatter) {
                    val key = line.substringBefore(':').trim().lowercase()
                    val value = line.substringAfter(':', "").trim()
                    when (key) {
                        "date" -> if (value.isNotEmpty()) date = value
                        "mood" -> if (value.isNotEmpty()) mood = value
                        "tags" -> tags = value
                            .removePrefix("[")
                            .removeSuffix("]")
                            .split(',')
                            .map { it.trim().removePrefix("#").lowercase() }
                            .filter { it.isNotEmpty() }
                        "source" -> aiCreated = value.equals("local-ai", ignoreCase = true)
                        "deleted_from" -> if (value.isNotEmpty()) deletedFrom = value
                        "deleted_at" -> deletedAt = value.toLongOrNull()
                    }
                }
                val afterEnd = raw.indexOf('\n', startIndex = endIdx + 4)
                body = if (afterEnd != -1) raw.substring(afterEnd + 1).trimStart('\r', '\n') else ""
            }
        }

        return NoteFile(
            relativePath = relativePath,
            folder = folder,
            date = date,
            updatedAt = lastModifiedMs,
            mood = mood,
            tags = tags,
            aiCreated = aiCreated,
            deletedFrom = deletedFrom,
            deletedAt = deletedAt,
            body = body
        )
    }

    fun extractAllTags(frontmatterTags: List<String>, body: String): List<String> {
        val result = linkedSetOf<String>()
        frontmatterTags.forEach { t ->
            val clean = t.trim().removePrefix("#").lowercase()
            if (clean.isNotEmpty()) result.add(clean)
        }
        INLINE_TAG_REGEX.findAll(body).forEach { match ->
            result.add(match.groupValues[1].lowercase())
        }
        return result.sorted()
    }

    fun extractHeading(body: String): String? =
        FIRST_HEADING_REGEX.find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Toggles the Nth Markdown checkbox line (`- [ ]` <-> `- [x]`) directly from Read mode.
     */
    fun toggleCheckboxAtIndex(body: String, targetIndex: Int): String {
        var current = 0
        return CHECKBOX_LINE_REGEX.replace(body) { match ->
            if (current == targetIndex) {
                current++
                val nextMark = if (match.groupValues[2] == " ") "x" else " "
                "${match.groupValues[1]}$nextMark${match.groupValues[3]}"
            } else {
                current++
                match.value
            }
        }
    }

    fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().take(80)

    fun renameTagInBody(body: String, oldTag: String, newTag: String): String {
        val escaped = Regex.escape(oldTag.removePrefix("#"))
        val rx = Regex("(^|\\s)#$escaped(?![\\w-])", RegexOption.IGNORE_CASE)
        return rx.replace(body) { m -> "${m.groupValues[1]}#${newTag.removePrefix("#")}" }
    }

    fun deleteTagInBody(body: String, tag: String): String {
        val escaped = Regex.escape(tag.removePrefix("#"))
        val rx = Regex("(^|\\s)#$escaped(?![\\w-])", RegexOption.IGNORE_CASE)
        return rx.replace(body) { m -> m.groupValues[1] }
            .replace(Regex("[ \\t]+$"), "")
            .replace(Regex(" {2,}"), " ")
    }

    /** Formats all tasks into standard Obsidian Tasks syntax inside `Tasks/Tasks.md`. */
    fun tasksToMarkdown(tasks: List<TaskItem>, today: String): String {
        val fmt: (TaskItem) -> String = { t ->
            val mark = if (t.done) "x" else " "
            val datePart = if (!t.date.isNullOrBlank()) " 📅 ${t.date}" else ""
            val tagPart = if (!t.tag.isNullOrBlank()) " #${t.tag.removePrefix("#")}" else ""
            "- [$mark] ${t.text}$datePart$tagPart"
        }

        val todayList = tasks.filter { it.date == today }
        val undatedList = tasks.filter { it.date.isNullOrBlank() }
        val scheduledList = tasks.filter { !it.date.isNullOrBlank() && it.date != today }
            .sortedBy { it.date }

        return buildString {
            appendLine("# Tasks")
            appendLine()
            if (todayList.isNotEmpty()) {
                appendLine("## Today")
                todayList.forEach { appendLine(fmt(it)) }
                appendLine()
            }
            if (undatedList.isNotEmpty()) {
                appendLine("## Any Day (No Date)")
                undatedList.forEach { appendLine(fmt(it)) }
                appendLine()
            }
            if (scheduledList.isNotEmpty()) {
                appendLine("## Scheduled")
                scheduledList.forEach { appendLine(fmt(it)) }
                appendLine()
            }
        }.trimEnd()
    }

    fun parseTasksFromMarkdown(body: String): List<TaskItem> {
        val result = mutableListOf<TaskItem>()
        for (line in body.lines()) {
            val match = TASK_LINE_REGEX.matchEntire(line.trim()) ?: continue
            val done = match.groupValues[1].equals("x", ignoreCase = true)
            var rest = match.groupValues[2].trim()

            var date: String? = null
            rest = TASK_DATE_REGEX.replace(rest) { m ->
                date = m.groupValues[1]
                ""
            }.trim()

            var tag: String? = null
            rest = INLINE_TAG_REGEX.find(rest)?.let { m ->
                tag = m.groupValues[1].lowercase()
                rest.replaceFirst("#${m.groupValues[1]}", "").trim()
            } ?: rest

            if (rest.isNotEmpty()) {
                result.add(
                    TaskItem(
                        id = UUID.randomUUID().toString(),
                        text = rest.replace(Regex("\\s{2,}"), " "),
                        done = done,
                        date = date,
                        tag = tag
                    )
                )
            }
        }
        return result
    }
}
