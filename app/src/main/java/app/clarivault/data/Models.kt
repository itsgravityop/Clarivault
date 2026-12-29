package app.clarivault.data

import kotlinx.serialization.Serializable

enum class AppTab(val label: String) {
    TASKS("Tasks"),
    JOURNAL("Journal"),
    NOTES("Notes"),
    AI("AI"),
    SETTINGS("Settings")
}

enum class CalmTheme(val label: String) {
    WARM_PAPER("Warm Paper"),
    SOFT_SAGE("Soft Sage"),
    NIGHT_INK("Night Ink"),
    SYSTEM("System")
}

enum class AiSaveMode(val label: String) {
    CONFIRM_FIRST("Confirm first"),
    AUTO_SAVE("Auto-save + Undo")
}

enum class Mood(val id: String, val label: String) {
    CALM("calm", "Calm"),
    FOCUSED("focused", "Focused"),
    GRATEFUL("grateful", "Grateful"),
    TIRED("tired", "Tired"),
    SCATTERED("scattered", "Scattered");

    companion object {
        fun fromId(id: String?): Mood? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class TaskView { TODAY, SCHEDULED }

data class NoteFile(
    val relativePath: String, // e.g., "Notes/Offline Note App.md", "Daily/2026-12-28.md"
    val folder: String,       // "Notes", "Daily", "Ideas", "Tasks", "Trash"
    val date: String,         // ISO yyyy-MM-dd
    val updatedAt: Long,      // Epoch millis for deterministic newest-first sorting
    val mood: String? = null,
    val tags: List<String> = emptyList(),
    val aiCreated: Boolean = false,
    val deletedFrom: String? = null,
    val deletedAt: Long? = null,
    val body: String
) {
    val fileNameWithoutExt: String
        get() = relativePath.substringAfterLast('/').removeSuffix(".md")

    val isInTrash: Boolean
        get() = folder == "Trash"

    /** Uses the first Markdown `# Heading` for Notes/Ideas so renaming headings updates browsing immediately. */
    val displayTitle: String
        get() {
            if (folder == "Daily" || folder == "Tasks") return fileNameWithoutExt
            val heading = Regex("^#\\s+(.+)$", RegexOption.MULTILINE).find(body)?.groupValues?.get(1)?.trim()
            return heading?.takeIf { it.isNotEmpty() } ?: fileNameWithoutExt
        }

    val allTags: List<String>
        get() = MarkdownCodec.extractAllTags(tags, body)
}

data class TaskItem(
    val id: String,
    val text: String,
    val done: Boolean = false,
    val date: String? = null, // null = No date, yyyy-MM-dd = scheduled date
    val tag: String? = null
)

data class AppSettings(
    val theme: CalmTheme = CalmTheme.NIGHT_INK,
    val aiSaveMode: AiSaveMode = AiSaveMode.CONFIRM_FIRST,
    val fontSizeSp: Float = 15f,
    val lineHeightMultiplier: Float = 1.72f,
    val vaultTreeUri: String? = null,     // SAF URI when user links a custom vault folder
    val modelUri: String? = null,         // User-selected .gguf file URI
    val modelDisplayName: String = "No model selected",
    val useMmap: Boolean = true,
    val modelKeepAliveMinutes: Int = 0,   // 0 = unload on leave, >0 = minutes idle, -1 = keep loaded
    val userNickname: String = "",        // Optional nickname for AI to address the user
    val aiChatSystemPrompt: String = "",  // Empty = use built-in default chat system prompt
    val aiWriteSystemPrompt: String = "", // Empty = use built-in default note-saving prompt
    val aiTemplateSystemPrompt: String = "", // Empty = use built-in default template prompt
    val swipeRightToDelete: Boolean = true,
    val longPressToDelete: Boolean = true,
    val contextTokens: Int = 4096,
    val pinEnabled: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val excludedFolders: Set<String> = setOf("Private")
)

enum class ProposedActionStatus { PENDING, SAVED, DISMISSED, REVERTED }

@Serializable
data class AiToolAction(
    val action: String, // "create_note" | "append_journal" | "create_task"
    val folder: String = "Notes",
    val title: String = "",
    val tags: List<String> = emptyList(),
    val body: String = "",
    val date: String? = null
)

data class ProposedVaultAction(
    val id: String,
    val relativePath: String,
    val isAppend: Boolean,
    val isTask: Boolean = false,
    val folder: String,
    val tags: List<String>,
    val body: String,
    val taskDate: String? = null,
    val status: ProposedActionStatus = ProposedActionStatus.PENDING
)

data class AiMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val subtitle: String,
    val proposedAction: ProposedVaultAction? = null
)
