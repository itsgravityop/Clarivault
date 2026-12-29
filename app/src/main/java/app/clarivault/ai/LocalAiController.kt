package app.clarivault.ai

import android.net.Uri
import app.clarivault.data.NoteFile
import app.clarivault.data.ProposedVaultAction
import app.clarivault.data.TaskItem
import app.clarivault.data.VaultIndexDb
import java.time.LocalDate

/**
 * Builds scoped, low-RAM prompts for local GGUF models (Gemma 3, Qwen 3.5, Llama 3, etc.)
 * by pulling only relevant `.md` files via SQLite index or the last 7 daily journals.
 */
class LocalAiController(
    private val engine: LlamaEngine,
    private val indexDb: VaultIndexDb
) {
    val isNativeReady: Boolean get() = engine.isNativeReady
    val activeModelDesc: String get() = engine.activeModelDesc

    fun validateGgufUri(uri: Uri): Result<Unit> = engine.validateGgufUri(uri)

    suspend fun load(modelUriString: String, contextTokens: Int, useMmap: Boolean): Result<String> =
        engine.loadModelUri(modelUriString, contextTokens, useMmap)

    fun unload() = engine.unload()

    fun cancel() = engine.cancel()

    fun buildContextFiles(
        prompt: String,
        allNotes: Map<String, NoteFile>,
        excludedFolders: Set<String>,
        includeVaultContext: Boolean
    ): List<NoteFile> {
        if (!includeVaultContext) return emptyList()
        val lower = prompt.lowercase()

        if (lower.contains("week") || lower.contains("summar") || lower.contains("suggest") || lower.contains("pattern")) {
            return allNotes.values
                .filter { it.folder == "Daily" && it.folder !in excludedFolders }
                .sortedBy { it.date }
                .takeLast(7)
        }

        val hits = indexDb.searchRelevantPaths(prompt, excludedFolders, limit = 4)
        return hits.mapNotNull { allNotes[it] }
    }

    suspend fun respond(
        userPrompt: String,
        history: List<Pair<String, String>> = emptyList(),
        allNotes: Map<String, NoteFile>,
        tasks: List<TaskItem>,
        excludedFolders: Set<String>,
        includeVaultContext: Boolean,
        userNickname: String = "",
        chatSystemPromptOverride: String = "",
        writeSystemPromptOverride: String = "",
        templateSystemPromptOverride: String = "",
        today: String = LocalDate.now().toString(),
        onToken: (String) -> Unit
    ): Pair<String, ProposedVaultAction?> {
        val contextFiles = buildContextFiles(userPrompt, allNotes, excludedFolders, includeVaultContext)
        val isWriteIntent = AiToolGrammar.isExplicitWriteRequest(userPrompt)
        val isGeneration = isWriteIntent && AiToolGrammar.isGenerationRequest(userPrompt)
        val isFollowUpSave = isWriteIntent && !isGeneration && AiToolGrammar.isFollowUpSaveRequest(userPrompt)
        val followUpDraft = if (isFollowUpSave) {
            buildFollowUpDraft(history)
        } else null
        val extractionPrompt = if (isFollowUpSave && !followUpDraft.isNullOrBlank()) {
            """
            Save the following discussion/draft as requested by the user.
            User request: $userPrompt
            Source to save:
            $followUpDraft
            """.trimIndent()
        } else {
            userPrompt
        }

        if (!engine.isNativeReady) {
            if (isWriteIntent) {
                val sourceForFallback = if (isFollowUpSave && !followUpDraft.isNullOrBlank()) {
                    "$userPrompt\n$followUpDraft"
                } else {
                    userPrompt
                }
                val fallbackAction = AiToolGrammar.parseConversationalFallback(sourceForFallback, today)
                if (fallbackAction != null) {
                    return Pair("I prepared `${fallbackAction.relativePath}` from your message.", fallbackAction)
                }
            }
            val msg = "Native llama.cpp engine is not enabled in this build."
            onToken(msg)
            return Pair(msg, null)
        }

        val contextBlock = if (!isWriteIntent && contextFiles.isNotEmpty()) {
            buildString {
                appendLine()
                appendLine("Vault Context (${contextFiles.size} files):")
                contextFiles.forEach { file ->
                    appendLine("--- ${file.relativePath} ---")
                    appendLine(file.body.take(1200))
                }
            }
        } else ""

        val identityLine = if (userNickname.isNotBlank()) {
            "The user's name is \"$userNickname\". Address them warmly as \"$userNickname\" when appropriate. Never address the user by a date (calendar reference only: $today)."
        } else {
            "Never address the user by a date (for calendar reference only, today's date is $today)."
        }

        val systemPrompt = if (isWriteIntent && isGeneration) {
            val base = templateSystemPromptOverride.trim().ifBlank { DEFAULT_TEMPLATE_SYSTEM_PROMPT }
            "$base\n$identityLine"
        } else if (isWriteIntent) {
            val base = writeSystemPromptOverride.trim().ifBlank { DEFAULT_WRITE_SYSTEM_PROMPT }
            "$base\n$identityLine"
        } else {
            val base = chatSystemPromptOverride.trim().ifBlank { DEFAULT_CHAT_SYSTEM_PROMPT }
            "$base\n$identityLine$contextBlock"
        }

        val thinkFilter = ThinkStreamFilter(onToken)
        // Only send conversation history during normal chat so note extraction stays clean and fast.
        val raw = engine.generate(
            systemPrompt = systemPrompt,
            history = if (isWriteIntent) emptyList() else history,
            userPrompt = if (isWriteIntent) extractionPrompt else userPrompt,
            grammar = if (isWriteIntent) AiToolGrammar.TOOL_ACTION_GBNF else null,
            maxTokens = when {
                isGeneration -> 768
                isWriteIntent -> 384
                else -> 1024
            },
            onToken = { piece -> if (!isWriteIntent) thinkFilter.feed(piece) }
        )

        if (isWriteIntent) {
            val cleanedRaw = stripThinkBlocks(raw)
            val fallbackSource = if (isFollowUpSave && !followUpDraft.isNullOrBlank()) {
                followUpDraft
            } else {
                userPrompt
            }
            val parsed = AiToolGrammar.tryParseToolJson(
                raw = cleanedRaw,
                userPrompt = userPrompt,
                today = today,
                fallbackBody = if (isFollowUpSave) followUpDraft else null
            )
                ?: AiToolGrammar.parseConversationalFallback(
                    if (isFollowUpSave) "$userPrompt $fallbackSource" else userPrompt,
                    today
                )
            if (parsed != null) {
                return Pair("Ready to write `${parsed.relativePath}`.", parsed)
            }
        }

        thinkFilter.finish()
        val finalReply = stripThinkBlocks(raw).trim()
        if (finalReply.isEmpty()) {
            return Pair(
                "I couldn't finish a visible reply in time. Try asking again or sending a shorter message.",
                null
            )
        }
        return Pair(finalReply, null)
    }

    private fun buildFollowUpDraft(history: List<Pair<String, String>>): String? {
        val lastAssistant = history.lastOrNull { it.first == "assistant" && it.second.isNotBlank() }?.second
        val lastUser = history.lastOrNull { it.first == "user" && it.second.isNotBlank() }?.second
        return when {
            lastAssistant != null && lastUser != null -> "Previous user note: $lastUser\nAssistant draft: $lastAssistant"
            lastAssistant != null -> lastAssistant
            else -> lastUser
        }
    }

    companion object {
        val DEFAULT_CHAT_SYSTEM_PROMPT = """
            You are Clarivault, a calm, thoughtful, offline AI companion inside the user's personal notes app.
            Respond naturally, concisely, and directly using your own reasoning and any provided vault context.
            Important: You cannot save or edit files directly through plain text replies. Never claim "I added it" or "saved to notes" unless the app displays a Save card. If the user asks to save something in conversation, invite them to confirm with a phrase like "take a note: ...".
        """.trimIndent()

        val DEFAULT_WRITE_SYSTEM_PROMPT = """
            Return one JSON object for the user's save request.
            Rules:
            - "action": "create_note" for notes ("Notes" or "Ideas"), "append_journal" ONLY if the user explicitly says journal/diary/daily as the destination, "create_task" ONLY for tasks/reminders.
            - "title": Read the whole content and invent a clear, meaningful 2 to 5 word topic title in your own words. Never copy the command phrase or entire sentence.
            - "body": Only the actual note content (remove conversational lead-ins, commands like "take a note that", and tag instructions).
            - "tags": Exact lowercase tag words the user requested, without #, never split or invented.
        """.trimIndent()

        val DEFAULT_TEMPLATE_SYSTEM_PROMPT = """
            Return one JSON object fulfilling the user's request to generate and save a reusable template, checklist, outline, or guide.
            Rules:
            - "action": "create_note" (save generated templates/guides in "Notes").
            - "folder": "Notes" (or "Ideas" if clearly brainstorming).
            - "title": Clear 2 to 5 word topic title (for example, "Daily Journal Template").
            - "body": Write the complete, well-structured Markdown content with headings, bullet prompts, or empty checkboxes for the user to fill in themselves. Do NOT fill in fake personal entries, dates of past events, or summaries of any chat.
            - "tags": Exact lowercase tag words the user requested, without #, or [] if none were requested.
        """.trimIndent()

        private val CLOSED_THINK_REGEX = Regex("<think>[\\s\\S]*?</think>\\s*", RegexOption.IGNORE_CASE)
        private val UNCLOSED_THINK_REGEX = Regex("<think>[\\s\\S]*$", RegexOption.IGNORE_CASE)

        fun stripThinkBlocks(text: String): String =
            text.replace(CLOSED_THINK_REGEX, "")
                .replace(UNCLOSED_THINK_REGEX, "")
                .trimStart()
    }

    /**
     * Suppresses `<think>...</think>` reasoning chunks while streaming tokens to the chat bubble,
     * keeping a tiny tail buffer so split tag boundaries never flicker onto the screen.
     */
    private class ThinkStreamFilter(private val emit: (String) -> Unit) {
        private val buffer = StringBuilder()
        private var inThink = false
        private var emittedAny = false

        fun feed(chunk: String) {
            if (chunk.isEmpty()) return
            buffer.append(chunk)
            drain(flush = false)
        }

        fun finish() {
            drain(flush = true)
        }

        private fun drain(flush: Boolean) {
            while (buffer.isNotEmpty()) {
                if (inThink) {
                    val endIdx = buffer.indexOf("</think>", ignoreCase = true)
                    if (endIdx >= 0) {
                        buffer.delete(0, endIdx + "</think>".length)
                        inThink = false
                        // Trim whitespace immediately after </think>
                        while (buffer.isNotEmpty() && buffer[0].isWhitespace()) buffer.deleteCharAt(0)
                    } else {
                        if (flush) {
                            buffer.clear()
                        } else if (buffer.length > 10) {
                            buffer.delete(0, buffer.length - 10)
                        }
                        break
                    }
                } else {
                    val startIdx = buffer.indexOf("<think>", ignoreCase = true)
                    if (startIdx >= 0) {
                        if (startIdx > 0) emitSlice(buffer.substring(0, startIdx))
                        buffer.delete(0, startIdx + "<think>".length)
                        inThink = true
                    } else if (flush) {
                        emitSlice(buffer.toString())
                        buffer.clear()
                    } else {
                        // Hold up to 7 chars so a split "<think>" tag isn't emitted prematurely
                        val safeLen = buffer.length - 7
                        if (safeLen > 0) {
                            emitSlice(buffer.substring(0, safeLen))
                            buffer.delete(0, safeLen)
                        }
                        break
                    }
                }
            }
        }

        private fun emitSlice(slice: String) {
            val cleaned = if (!emittedAny) slice.trimStart() else slice
            if (cleaned.isNotEmpty()) {
                emittedAny = true
                emit(cleaned)
            }
        }
    }
}
