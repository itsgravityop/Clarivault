package app.clarivault.ai

import app.clarivault.data.AiToolAction
import app.clarivault.data.MarkdownCodec
import app.clarivault.data.ProposedVaultAction
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

/**
 * GBNF grammar + deterministic intent, title, body, and hashtag guardrails.
 */
object AiToolGrammar {

    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val EXPLICIT_HASH_REGEX = Regex("(?:^|\\s)#([a-zA-Z][\\w-]*)")
    private val SPOKEN_TAG_REGEX = Regex(
        "[.,;]?\\s*(?:(?:and|also)\\s+)*(?:add|with|put|use|give(?:\\s+it)?)\\s+(?:a\\s+|the\\s+)?(?:hash\\s*tag|hashtag|hastag|tag)\\s*(?:of|as|named|called|is|:)?\\s*#?([a-zA-Z][\\w-]*)\\s*\\.?",
        RegexOption.IGNORE_CASE
    )
    private val TAG_AS_REGEX = Regex(
        "\\btag(?:\\s+it)?\\s+(?:as|with)\\s+#?([a-zA-Z][\\w-]*)\\s*\\.?",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_CONVERSATIONAL_REGEX = Regex(
        "^(?:yes|yeah|yep|ok|okay|sure|alright|hi|hello|hey|good|great|fine|cool)[.,!\\s]+(?:let'?s\\s+|listen[.,!\\s]+|please\\s+|can you\\s+|now\\s+|first\\s+)?|^my side is [^.!?]{1,24}[.!?\\s]+(?:listen[.,!\\s]+)?",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_COMMAND_REGEX = Regex(
        "^(?:can you\\s+(?:please\\s+)?|please\\s+|let'?s\\s+|listen\\s+)?(?:(?:add|take|make|create|save)\\s+(?:a\\s+)?note\\s*(?:that|about|saying|:|\\-|–|—|,)?\\s*|add to (?:today'?s )?journal\\s*[:\\-–—,]?\\s*|journal\\s*[:\\-–—]\\s*|log\\s*[:\\-–—]\\s*|note\\s*[:\\-–—]\\s*|note\\s+(?:that|this)\\s+|remember\\s*(?:that|:|\\-|–|—)?\\s*|idea\\s*[:\\-–—]\\s*|write\\s+down\\s*[:\\-–—]?\\s*|jot\\s+down\\s*[:\\-–—]?\\s*|that\\s+)",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_COMMAND_REGEX = Regex(
        "\\b(?:save (?:this|it) as a note|note this down|add (?:this )?to my notes)\\b\\.?",
        RegexOption.IGNORE_CASE
    )
    private val SENTENCE_LIKE_TITLE_PREFIX = Regex(
        "^(?:take|add|make|create|save|note|remember|write|jot|i\\s+will|i\\s+am|i'm|that\\s+|can\\s+you|please)\\b",
        RegexOption.IGNORE_CASE
    )

    val TOOL_ACTION_GBNF = """
        root ::= "{" ws "\"action\"" ws ":" ws actionType "," ws "\"folder\"" ws ":" ws string "," ws "\"title\"" ws ":" ws string "," ws "\"tags\"" ws ":" ws stringArray "," ws "\"body\"" ws ":" ws string ("," ws "\"date\"" ws ":" ws (string | "null"))? ws "}"
        actionType ::= "\"create_note\"" | "\"append_journal\"" | "\"create_task\""
        stringArray ::= "[" ws (string ("," ws string)*)? ws "]"
        string ::= "\"" ([^"\\] | "\\" (["\\/bfnrt] | "u" [0-9a-fA-F]{4}))* "\""
        ws ::= [ \t\n\r]*
    """.trimIndent()

    private val QUESTION_OR_META_REGEX = Regex(
        "^(why|how|what|when|where|who|explain|tell me|instead of|don'?t|do not|stop|summarize|summarise|recap|list|show|find|search|read|check|compare|help)\\b|\\b(why did you|you changed|you saved|you took|you put|my previous|your last|last note|last message|first \\d+(?:[- ]\\d+)? words)\\b",
        RegexOption.IGNORE_CASE
    )
    // Intentionally allows natural conversational lead-ins like:
    // "yes. lets take a note...", "my side is good. listen take a note about...", "we can move on but first add it to the note"
    private val IMPERATIVE_WRITE_REGEX = Regex(
        "(?:\\b(?:take|add|make|create|save|put)\\s+(?:a\\s+|this\\s+|it\\s+|that\\s+)?(?:(?:to\\s+)?(?:my\\s+|the\\s+|today'?s\\s+)?(?:note|notes|journal|diary|daily|task|tasks|todo|to-do|reminder))\\b|\\b(?:note|journal|diary|daily|task|log|idea)\\s*[:\\-–—]|\\bnote\\s+(?:that|this|it\\s+down)\\b|\\b(?:write|jot)\\s+(?:this\\s+|it\\s+)?down\\b|\\b(?:remember\\s+(?:that|to)|remind\\s+me\\s+to)\\b|\\bsave\\s+(?:this|it|that)(?:\\s+as\\s+a\\s+note)?\\b)",
        RegexOption.IGNORE_CASE
    )
    private val FOLLOW_UP_SAVE_REGEX = Regex(
        "\\b(?:add|save|put)\\s+(?:it|that|this)\\s+(?:to|in|into|as)\\s+(?:the\\s+|a\\s+|my\\s+)?(?:note|notes|journal|diary|task)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * True when the user is clearly asking to save/add a note, journal entry, or task —
     * even with natural conversational lead-ins ("yes, let's take a note...").
     */
    fun isExplicitWriteRequest(userPrompt: String): Boolean {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) return false
        if (!IMPERATIVE_WRITE_REGEX.containsMatchIn(trimmed)) return false
        if (QUESTION_OR_META_REGEX.containsMatchIn(trimmed)) {
            val strongStart = Regex(
                "^(?:note|journal|diary|task|log|idea)\\s*[:\\-–—]|^(?:please\\s+)?(?:take|add|make|create|save)\\s+(?:a\\s+)?(?:note|task)|\\blet'?s\\s+(?:take|add|make|create|save)\\s+(?:a\\s+)?note\\b",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(trimmed)
            if (!strongStart) return false
        }
        return true
    }

    private val GENERATION_INTENT_REGEX = Regex(
        "\\b(?:template|outline|checklist|structure|format|framework|guide|prompts?|questions?|example|sample)\\b|\\b(?:generate|draft|design|build)\\s+(?:a|an|me|some)\\b",
        RegexOption.IGNORE_CASE
    )
    private val SAVE_AS_NOTE_DEST_REGEX = Regex(
        "\\b(?:save|add|put|create|make)\\s+(?:it|this|that|me)?\\s*(?:as|in|into|to)\\s+(?:a\\s+|my\\s+|the\\s+)?(?:note|notes)\\b|\\b(?:take|make|create|add)\\s+(?:a\\s+)?note\\b",
        RegexOption.IGNORE_CASE
    )
    private val SAVE_TO_JOURNAL_DEST_REGEX = Regex(
        "\\b(?:add|save|put|append|log)\\s+(?:it|this|that)?\\s*(?:to|in|into)\\s+(?:my\\s+|the\\s+|today'?s\\s+)?(?:journal|diary|daily)\\b|\\b(?:journal|diary|daily)\\s*[:\\-–—]",
        RegexOption.IGNORE_CASE
    )

    /** True when the user asks the AI to generate original content such as a template, outline, or checklist. */
    fun isGenerationRequest(userPrompt: String): Boolean =
        GENERATION_INTENT_REGEX.containsMatchIn(userPrompt.trim())

    /** True when user says "yes add it to the note" referring to the previous assistant draft. */
    fun isFollowUpSaveRequest(userPrompt: String): Boolean {
        val trimmed = userPrompt.trim()
        if (trimmed.length > 64) return false
        if (isGenerationRequest(trimmed)) return false
        return FOLLOW_UP_SAVE_REGEX.containsMatchIn(trimmed)
    }

    fun extractExplicitTags(userPrompt: String): List<String> {
        val tagSet = linkedSetOf<String>()
        EXPLICIT_HASH_REGEX.findAll(userPrompt).forEach { m -> tagSet.add(m.groupValues[1].lowercase()) }
        SPOKEN_TAG_REGEX.findAll(userPrompt).forEach { m -> tagSet.add(m.groupValues[1].lowercase()) }
        TAG_AS_REGEX.findAll(userPrompt).forEach { m -> tagSet.add(m.groupValues[1].lowercase()) }
        return tagSet.toList()
    }

    fun detectExplicitAction(userPrompt: String): String? {
        if (!isExplicitWriteRequest(userPrompt)) return null
        val lower = userPrompt.lowercase()
        val mentionsJournal = Regex("\\b(journal|diary|daily)\\b").containsMatchIn(lower)
        val mentionsTask = Regex("\\b(task|todo|to-do|remind me|reminder)\\b").containsMatchIn(lower)
        val mentionsNote = Regex("\\b(note|notes|jot down|write down)\\b").containsMatchIn(lower)

        val explicitlySaveAsNote = SAVE_AS_NOTE_DEST_REGEX.containsMatchIn(lower)
        val explicitlyAddToJournal = SAVE_TO_JOURNAL_DEST_REGEX.containsMatchIn(lower)
        val isTemplate = isGenerationRequest(lower)

        return when {
            explicitlySaveAsNote && !explicitlyAddToJournal -> "create_note"
            isTemplate && mentionsNote -> "create_note"
            explicitlyAddToJournal -> "append_journal"
            mentionsTask && !mentionsNote -> "create_task"
            mentionsJournal && !mentionsNote && !isTemplate -> "append_journal"
            mentionsNote -> "create_note"
            else -> null
        }
    }

    private fun stripCommandPrefixes(text: String): String {
        var out = text.trim()
        repeat(3) {
            val withoutLeadIn = out.replace(LEADING_CONVERSATIONAL_REGEX, "").trim()
            val next = withoutLeadIn.replace(LEADING_COMMAND_REGEX, "").trim()
            if (next == out) return@repeat
            out = next
        }
        return out.replace(TRAILING_COMMAND_REGEX, "").trim()
    }

    private fun stripTagInstructions(text: String): String =
        text.replace(SPOKEN_TAG_REGEX, "")
            .replace(TAG_AS_REGEX, "")
            .replace(EXPLICIT_HASH_REGEX, "")
            .replace(Regex("\\s{2,}"), " ")
            .replace(Regex("\\s+([.,!?])"), "$1")
            .trim()

    private fun cleanBodyText(raw: String): String {
        val stripped = stripCommandPrefixes(stripTagInstructions(raw))
            .trimStart(',', ' ', '-', '–', '—', ':', '.')
            .trim()
        if (stripped.isEmpty()) return "Quick thought captured offline."
        val fixedPronoun = stripped.replace(Regex("\\bi\\b"), "I")
        return fixedPronoun.replaceFirstChar { it.uppercaseChar() }
    }

    /** Fallback title generator used only if the model returns a blank, echoed, or overly long title. */
    fun deriveTitleFromText(bodyText: String): String {
        val stopWords = setOf(
            "i", "will", "would", "want", "need", "some", "to", "my", "the", "a", "an",
            "of", "for", "and", "in", "on", "with", "that", "this", "it", "is", "am", "are",
            "be", "have", "has", "going", "within", "just", "about", "take", "note", "add",
            "make", "create", "save", "please"
        )
        val cleaned = stripCommandPrefixes(stripTagInstructions(bodyText))
            .replace(Regex("[^\\w\\s-]"), " ")
            .trim()
        val allWords = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val meaningful = allWords.filter { it.lowercase() !in stopWords }.take(4)
        val chosen = if (meaningful.size >= 2) meaningful else allWords.take(4)
        return chosen.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
            .ifBlank { "Quick Note" }
    }

    private fun isBadOrSentenceTitle(title: String, body: String, today: String): Boolean {
        val t = title.trim()
        if (t.isBlank() || t == today || t.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) return true
        val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size > 6 || t.length > 48) return true
        if (SENTENCE_LIKE_TITLE_PREFIX.containsMatchIn(t)) return true
        if (t.equals(body.trim(), ignoreCase = true) && words.size >= 6) return true
        return false
    }

    fun tryParseToolJson(raw: String, userPrompt: String, today: String, fallbackBody: String? = null): ProposedVaultAction? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        val tool = runCatching { json.decodeFromString<AiToolAction>(raw.substring(start, end + 1)) }.getOrNull()
            ?: return null
        val reconciled = reconcileWithUserIntent(tool, userPrompt, today, fallbackBody)
        return toProposedAction(reconciled, today)
    }

    /**
     * Deterministic guardrails for smaller quantized models:
     * 1) Keeps "note" requests in `Notes/` (never dumps into Daily Journal)
     * 2) Preserves exact user-requested hashtags verbatim (e.g. `appbuild`)
     * 3) Replaces echoed/whole-sentence titles with a concise 2–5 word title
     * 4) Strips leading `"that "` / command prefixes from note body
     */
    fun reconcileWithUserIntent(tool: AiToolAction, userPrompt: String, today: String, fallbackBody: String? = null): AiToolAction {
        val explicitAction = detectExplicitAction(userPrompt) ?: tool.action
        val explicitTags = extractExplicitTags(userPrompt)
        val finalTags = if (explicitTags.isNotEmpty()) explicitTags else tool.tags

        val rawBody = tool.body.ifBlank { fallbackBody?.takeIf { it.isNotBlank() } ?: userPrompt }
        val cleanedBody = cleanBodyText(rawBody)
        val safeTitle = if (explicitAction == "append_journal") {
            today
        } else if (isBadOrSentenceTitle(tool.title, cleanedBody, today)) {
            deriveTitleFromText(cleanedBody)
        } else {
            tool.title.trim().removePrefix("#").trim()
        }

        val folder = when (explicitAction) {
            "append_journal" -> "Daily"
            "create_task" -> "Tasks"
            else -> if (tool.folder == "Ideas") "Ideas" else "Notes"
        }

        return tool.copy(
            action = explicitAction,
            folder = folder,
            title = safeTitle,
            tags = finalTags,
            body = cleanedBody
        )
    }

    fun toProposedAction(tool: AiToolAction, today: String): ProposedVaultAction {
        val cleanTags = tool.tags.map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }.distinct()
        return when (tool.action) {
            "append_journal" -> {
                val tagSuffix = if (cleanTags.isNotEmpty()) " " + cleanTags.joinToString(" ") { "#$it" } else ""
                ProposedVaultAction(
                    id = UUID.randomUUID().toString(),
                    relativePath = "Daily/$today.md",
                    isAppend = true,
                    folder = "Daily",
                    tags = cleanTags.ifEmpty { listOf("daily") },
                    body = "- ${tool.body.trim()}$tagSuffix"
                )
            }
            "create_task" -> ProposedVaultAction(
                id = UUID.randomUUID().toString(),
                relativePath = "Tasks/Tasks.md",
                isAppend = true,
                isTask = true,
                folder = "Tasks",
                tags = cleanTags,
                body = tool.body.trim(),
                taskDate = tool.date
            )
            else -> {
                val folder = tool.folder.takeIf { it in setOf("Notes", "Ideas") } ?: "Notes"
                val safeTitle = MarkdownCodec.sanitizeFileName(tool.title.ifBlank { "Quick Note" })
                val tagBlock = if (cleanTags.isNotEmpty()) "\n\n" + cleanTags.joinToString(" ") { "#$it" } else ""
                val strippedBody = tool.body.trim().let {
                    if (it.startsWith("# ")) it.substringAfter('\n', "").trim() else it
                }
                val fullBody = "# $safeTitle\n\n$strippedBody$tagBlock"
                ProposedVaultAction(
                    id = UUID.randomUUID().toString(),
                    relativePath = "$folder/$safeTitle.md",
                    isAppend = false,
                    folder = folder,
                    tags = cleanTags.ifEmpty { listOf("note") },
                    body = fullBody
                )
            }
        }
    }

    fun parseConversationalFallback(prompt: String, today: String = LocalDate.now().toString()): ProposedVaultAction? {
        val trimmed = prompt.trim()
        val explicitAction = detectExplicitAction(trimmed)
        val isJournalAppend = Regex("^(add to (today'?s )?journal|journal\\s*[:\\-–—]|log\\s*[:\\-–—])", RegexOption.IGNORE_CASE)
            .containsMatchIn(trimmed)
        val isNoteCreate = Regex(
            "^(add|take|make|create|save)\\s+(a\\s+)?note|^(note\\s*[:\\-–—]|note\\s+(that|this)|remember(\\s+that|\\s*[:\\-–—])?|idea\\s*[:\\-–—]|write\\s+down|jot\\s+down|can you\\s+(please\\s+)?(note|save|write|jot)|please\\s+(note|save|write|jot))|\\b(save (this|it) as a note|note this down|add (this )?to my notes)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(trimmed)

        if (!isJournalAppend && !isNoteCreate && explicitAction == null) return null

        val explicitTags = extractExplicitTags(trimmed)
        val cleanedBody = cleanBodyText(trimmed)
        val action = explicitAction ?: if (isJournalAppend) "append_journal" else "create_note"
        val title = if (action == "append_journal") today else deriveTitleFromText(cleanedBody)
        val folder = when (action) {
            "append_journal" -> "Daily"
            "create_task" -> "Tasks"
            else -> if (Regex("\\b(idea|concept)\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) "Ideas" else "Notes"
        }

        return toProposedAction(AiToolAction(action, folder, title, explicitTags, cleanedBody), today)
    }
}
