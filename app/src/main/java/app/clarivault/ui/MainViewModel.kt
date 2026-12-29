package app.clarivault.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.clarivault.ClarivaultApp
import app.clarivault.ai.LocalAiController
import app.clarivault.data.AiMessage
import app.clarivault.data.AiSaveMode
import app.clarivault.data.AppSettings
import app.clarivault.data.AppTab
import app.clarivault.data.CalmTheme
import app.clarivault.data.MarkdownCodec
import app.clarivault.data.NoteFile
import app.clarivault.data.ProposedActionStatus
import app.clarivault.data.ProposedVaultAction
import app.clarivault.data.TaskItem
import app.clarivault.data.TaskView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

data class ClarivaultUiState(
    val initialized: Boolean = false,
    val tab: AppTab = AppTab.TASKS, // Tasks is the landing screen
    val isLocked: Boolean = false,
    val taskView: TaskView = TaskView.TODAY,
    val today: String = LocalDate.now().toString(),
    val selectedJournalDate: String = LocalDate.now().toString(),
    val journalEditMode: Boolean = true,
    val activeNotePath: String? = null,
    val isNewNoteDraft: Boolean = false,
    val draftNoteTitle: String = "",
    val draftNoteBody: String = "",
    val draftNoteTags: List<String> = emptyList(),
    val noteEditMode: Boolean = false,
    val notesFolderFilter: String = "All",
    val notesTagFilter: String? = null,
    val notesSearchQuery: String = "",
    val files: Map<String, NoteFile> = emptyMap(),
    val trashFiles: Map<String, NoteFile> = emptyMap(),
    val tasks: List<TaskItem> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val aiLoaded: Boolean = false,
    val aiLoading: Boolean = false,
    val aiGenerating: Boolean = false,
    val aiUseVaultContext: Boolean = true,
    val aiMessages: List<AiMessage> = listOf(
        AiMessage(
            id = "welcome",
            isUser = false,
            text = "Your notes and tasks stay completely offline on this phone. Ask me to summarize your week, suggest improvements, or tell me to note something in plain English.",
            subtitle = "Offline · Ready"
        )
    ),
    val statusMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ClarivaultApp
    private val vaultRepo = app.vaultRepository
    private val settingsStore = app.settingsStore
    private val ai = app.aiController

    private val _ui = MutableStateFlow(ClarivaultUiState())
    val ui: StateFlow<ClarivaultUiState> = _ui.asStateFlow()

    // In-memory undo stack keyed by ProposedVaultAction id
    private val undoBackups = mutableMapOf<String, NoteFile?>()
    private var unloadTimerJob: Job? = null
    private var aiRequestJob: Job? = null

    val defaultVaultPath: String get() = vaultRepo.getDefaultVaultPath()

    private fun welcomeAiMessage(): AiMessage = AiMessage(
        id = "welcome",
        isUser = false,
        text = "Your notes and tasks stay completely offline on this phone. Ask me to summarize your week, suggest improvements, or tell me to note something in plain English.",
        subtitle = "Offline · Ready"
    )

    init {
        viewModelScope.launch {
            val initialSettings = runCatching { settingsStore.settingsFlow.first() }
                .getOrDefault(AppSettings())
            _ui.update {
                it.copy(
                    settings = initialSettings,
                    isLocked = initialSettings.pinEnabled && initialSettings.pinHash != null
                )
            }
            reloadVault(initialSettings.vaultTreeUri)

            runCatching {
                settingsStore.settingsFlow.collect { latest ->
                    _ui.update { it.copy(settings = latest) }
                }
            }
        }
    }

    private suspend fun reloadVault(treeUri: String?) {
        try {
            val loaded = vaultRepo.loadAll(treeUri)
            val (trashed, active) = loaded.partition { it.isInTrash }
            val activeMap = active.associateBy { it.relativePath }
            val trashMap = trashed.associateBy { it.relativePath }
            val parsedTasks = activeMap["Tasks/Tasks.md"]
                ?.let { runCatching { MarkdownCodec.parseTasksFromMarkdown(it.body) }.getOrDefault(emptyList()) }
                ?: emptyList()
            _ui.update {
                it.copy(
                    initialized = true,
                    files = activeMap,
                    trashFiles = trashMap,
                    tasks = parsedTasks
                )
            }
        } catch (t: Throwable) {
            _ui.update {
                it.copy(
                    initialized = true,
                    statusMessage = "Vault load error: ${t.message ?: t.javaClass.simpleName}"
                )
            }
        }
    }

    fun selectTab(tab: AppTab) {
        val current = _ui.value
        if (current.tab == AppTab.NOTES && tab != AppTab.NOTES && current.isNewNoteDraft) {
            if (current.draftNoteTitle.isNotBlank() || current.draftNoteBody.isNotBlank()) {
                commitDraftNote()
            }
            _ui.update {
                it.copy(
                    isNewNoteDraft = false,
                    draftNoteTitle = "",
                    draftNoteBody = "",
                    draftNoteTags = emptyList()
                )
            }
        }
        if (tab == AppTab.AI) {
            // Cancel any pending idle unload if user returns to AI tab
            unloadTimerJob?.cancel()
            unloadTimerJob = null
        } else if (current.tab == AppTab.AI && current.aiLoaded) {
            val keepMinutes = current.settings.modelKeepAliveMinutes
            unloadTimerJob?.cancel()
            when {
                keepMinutes == 0 -> {
                    ai.unload()
                    _ui.update { it.copy(aiLoaded = false, statusMessage = "Model unloaded to free RAM") }
                }
                keepMinutes > 0 -> {
                    unloadTimerJob = viewModelScope.launch {
                        delay(keepMinutes * 60_000L)
                        if (_ui.value.tab != AppTab.AI && _ui.value.aiLoaded) {
                            ai.unload()
                            _ui.update { it.copy(aiLoaded = false, statusMessage = "AI model auto-unloaded after ${keepMinutes}m idle") }
                        }
                    }
                }
                // keepMinutes < 0 -> stay loaded indefinitely
            }
        }
        _ui.update { it.copy(tab = tab) }
    }

    fun clearStatusMessage() = _ui.update { it.copy(statusMessage = null) }

    // -------------------------------------------------------------------------
    // Tasks
    // -------------------------------------------------------------------------
    fun setTaskView(view: TaskView) = _ui.update { it.copy(taskView = view) }

    fun addTask(text: String, date: String?, tag: String?) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val newTask = TaskItem(
            id = UUID.randomUUID().toString(),
            text = clean,
            done = false,
            date = date?.takeIf { it.isNotBlank() },
            tag = tag?.trim()?.removePrefix("#")?.lowercase()?.takeIf { it.isNotEmpty() }
        )
        persistTasks(listOf(newTask) + _ui.value.tasks)
        val today = _ui.value.today
        val nextView = if (newTask.date == null || newTask.date == today) TaskView.TODAY else TaskView.SCHEDULED
        _ui.update {
            it.copy(
                taskView = nextView,
                statusMessage = if (nextView == TaskView.SCHEDULED) "Scheduled for ${newTask.date}" else "Added to Today"
            )
        }
    }

    fun updateTask(taskId: String, text: String, date: String?, tag: String?) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val cleanDate = date?.takeIf { it.isNotBlank() }
        val cleanTag = tag?.trim()?.removePrefix("#")?.lowercase()?.takeIf { it.isNotEmpty() }
        val updated = _ui.value.tasks.map {
            if (it.id == taskId) it.copy(text = clean, date = cleanDate, tag = cleanTag) else it
        }
        persistTasks(updated)
        val today = _ui.value.today
        _ui.update {
            it.copy(
                taskView = if (cleanDate == null || cleanDate == today) TaskView.TODAY else TaskView.SCHEDULED,
                statusMessage = "Task updated"
            )
        }
    }

    fun toggleTaskDone(taskId: String) {
        val updated = _ui.value.tasks.map { if (it.id == taskId) it.copy(done = !it.done) else it }
        persistTasks(updated)
    }

    fun deleteTask(taskId: String) {
        persistTasks(_ui.value.tasks.filterNot { it.id == taskId })
        _ui.update { it.copy(statusMessage = "Task deleted") }
    }

    private fun persistTasks(newTasks: List<TaskItem>) {
        val state = _ui.value
        val body = MarkdownCodec.tasksToMarkdown(newTasks, state.today)
        val note = NoteFile(
            relativePath = "Tasks/Tasks.md",
            folder = "Tasks",
            date = state.today,
            updatedAt = System.currentTimeMillis(),
            tags = listOf("tasks"),
            body = body
        )
        _ui.update {
            it.copy(
                tasks = newTasks,
                files = it.files + (note.relativePath to note)
            )
        }
        viewModelScope.launch { vaultRepo.save(note, state.settings.vaultTreeUri) }
    }

    // -------------------------------------------------------------------------
    // Journal
    // -------------------------------------------------------------------------
    fun selectJournalDate(isoDate: String) {
        val hasEntry = _ui.value.files.containsKey("Daily/$isoDate.md")
        _ui.update {
            it.copy(
                selectedJournalDate = isoDate,
                journalEditMode = !hasEntry
            )
        }
    }

    fun startJournalingForSelectedDate() {
        val date = _ui.value.selectedJournalDate
        val path = "Daily/$date.md"
        if (!_ui.value.files.containsKey(path)) {
            val fresh = NoteFile(
                relativePath = path,
                folder = "Daily",
                date = date,
                updatedAt = System.currentTimeMillis(),
                mood = "calm",
                tags = listOf("daily"),
                body = "# $date\n\n"
            )
            saveNote(fresh)
        }
        _ui.update { it.copy(journalEditMode = true) }
    }

    fun toggleJournalMode() = _ui.update { it.copy(journalEditMode = !it.journalEditMode) }

    fun setJournalMood(moodId: String) {
        val path = "Daily/${_ui.value.selectedJournalDate}.md"
        val note = _ui.value.files[path] ?: return
        saveNote(note.copy(mood = moodId))
    }

    fun updateJournalBody(newBody: String) {
        val path = "Daily/${_ui.value.selectedJournalDate}.md"
        val note = _ui.value.files[path] ?: return
        saveNote(note.copy(body = newBody))
    }

    // -------------------------------------------------------------------------
    // Notes & Hashtags
    // -------------------------------------------------------------------------
    fun setNotesFolderFilter(folder: String) = _ui.update { it.copy(notesFolderFilter = folder) }
    fun setNotesTagFilter(tag: String?) = _ui.update { it.copy(notesTagFilter = tag) }
    fun setNotesSearchQuery(query: String) = _ui.update { it.copy(notesSearchQuery = query) }

    fun openNote(path: String, editMode: Boolean = false) {
        _ui.update {
            it.copy(
                activeNotePath = path,
                isNewNoteDraft = false,
                draftNoteTitle = "",
                draftNoteBody = "",
                draftNoteTags = emptyList(),
                noteEditMode = editMode
            )
        }
    }

    fun closeActiveNote() {
        val state = _ui.value
        if (state.isNewNoteDraft) {
            if (state.draftNoteTitle.isNotBlank() || state.draftNoteBody.isNotBlank()) {
                commitDraftNote()
            }
            _ui.update {
                it.copy(
                    activeNotePath = null,
                    isNewNoteDraft = false,
                    draftNoteTitle = "",
                    draftNoteBody = "",
                    draftNoteTags = emptyList()
                )
            }
            return
        }
        val active = state.activeNotePath
        if (active != null) {
            syncUntitledFilenameIfNeeded(active)
        }
        _ui.update { it.copy(activeNotePath = null) }
    }

    fun toggleNoteMode() {
        val state = _ui.value
        if (state.isNewNoteDraft) {
            if (state.draftNoteTitle.isBlank() && state.draftNoteBody.isBlank()) {
                _ui.update { it.copy(statusMessage = "Add a title or note text first") }
                return
            }
            val savedPath = commitDraftNote()
            _ui.update {
                it.copy(
                    activeNotePath = savedPath,
                    isNewNoteDraft = false,
                    draftNoteTitle = "",
                    draftNoteBody = "",
                    draftNoteTags = emptyList(),
                    noteEditMode = false
                )
            }
            return
        }
        val active = state.activeNotePath
        val nextEdit = !state.noteEditMode
        if (!nextEdit && active != null) {
            syncUntitledFilenameIfNeeded(active)
        }
        _ui.update { it.copy(noteEditMode = nextEdit) }
    }

    fun createNewNote() {
        _ui.update {
            it.copy(
                activeNotePath = null,
                isNewNoteDraft = true,
                draftNoteTitle = "",
                draftNoteBody = "",
                draftNoteTags = emptyList(),
                noteEditMode = true
            )
        }
    }

    fun updateDraftNote(title: String, body: String) {
        _ui.update { it.copy(draftNoteTitle = title, draftNoteBody = body) }
    }

    private fun commitDraftNote(): String {
        val state = _ui.value
        val cleanTitle = state.draftNoteTitle.trim()
        val safeName = if (cleanTitle.isNotEmpty()) {
            MarkdownCodec.sanitizeFileName(cleanTitle)
        } else {
            ""
        }
        val path = if (safeName.isNotEmpty()) {
            var target = "Notes/$safeName.md"
            var n = 2
            while (state.files.containsKey(target)) {
                target = "Notes/$safeName $n.md"
                n++
            }
            target
        } else {
            var idx = 1
            while (state.files.containsKey("Notes/Untitled $idx.md")) idx++
            "Notes/Untitled $idx.md"
        }
        val combinedBody = if (cleanTitle.isNotEmpty()) {
            if (state.draftNoteBody.isNotBlank()) "# $cleanTitle\n\n${state.draftNoteBody}" else "# $cleanTitle\n"
        } else {
            state.draftNoteBody
        }
        val note = NoteFile(
            relativePath = path,
            folder = "Notes",
            date = state.today,
            updatedAt = System.currentTimeMillis(),
            tags = state.draftNoteTags.distinct(),
            body = combinedBody
        )
        saveNote(note)
        return path
    }

    fun updateActiveNoteTitleAndBody(title: String, body: String) {
        val path = _ui.value.activeNotePath ?: return
        val note = _ui.value.files[path] ?: return
        val cleanTitle = title.trim()
        val combinedBody = if (cleanTitle.isNotEmpty()) {
            if (body.isNotEmpty()) "# $cleanTitle\n\n$body" else "# $cleanTitle"
        } else {
            body
        }
        val updated = note.copy(body = combinedBody, date = _ui.value.today)
        saveNote(updated)
        if (path == "Tasks/Tasks.md") {
            _ui.update { it.copy(tasks = MarkdownCodec.parseTasksFromMarkdown(combinedBody)) }
        }
    }

    /** Soft-deletes a note by moving it to `Trash/` so it can be recovered from the Recycle Bin. */
    fun deleteNote(relativePath: String) {
        val state = _ui.value
        val existing = state.files[relativePath] ?: return
        val displayName = existing.displayTitle
        val baseName = existing.fileNameWithoutExt
        var trashPath = "Trash/$baseName.md"
        var n = 2
        while (state.trashFiles.containsKey(trashPath)) {
            trashPath = "Trash/$baseName $n.md"
            n++
        }
        val now = System.currentTimeMillis()
        val trashedNote = existing.copy(
            relativePath = trashPath,
            folder = "Trash",
            updatedAt = now,
            deletedFrom = relativePath,
            deletedAt = now
        )
        _ui.update { st ->
            st.copy(
                files = st.files - relativePath,
                trashFiles = st.trashFiles + (trashPath to trashedNote),
                tasks = if (relativePath == "Tasks/Tasks.md") emptyList() else st.tasks,
                activeNotePath = if (st.activeNotePath == relativePath) null else st.activeNotePath,
                statusMessage = "Moved \"$displayName\" to Recycle Bin"
            )
        }
        val treeUri = state.settings.vaultTreeUri
        viewModelScope.launch {
            vaultRepo.save(trashedNote, treeUri)
            vaultRepo.delete(relativePath, treeUri)
        }
    }

    fun restoreNote(trashPath: String) {
        val state = _ui.value
        val trashed = state.trashFiles[trashPath] ?: return
        val original = trashed.deletedFrom?.takeIf { it.isNotBlank() && !it.startsWith("Trash/") }
            ?: "Notes/${trashed.fileNameWithoutExt}.md"
        val origFolder = original.substringBefore('/', missingDelimiterValue = "Notes")
        val origBase = original.substringAfterLast('/').removeSuffix(".md")
        var targetPath = original
        var n = 2
        while (state.files.containsKey(targetPath)) {
            targetPath = "$origFolder/$origBase $n.md"
            n++
        }
        val restored = trashed.copy(
            relativePath = targetPath,
            folder = origFolder,
            updatedAt = System.currentTimeMillis(),
            deletedFrom = null,
            deletedAt = null
        )
        _ui.update { st ->
            val nextTasks = if (targetPath == "Tasks/Tasks.md") {
                runCatching { MarkdownCodec.parseTasksFromMarkdown(restored.body) }.getOrDefault(st.tasks)
            } else st.tasks
            st.copy(
                trashFiles = st.trashFiles - trashPath,
                files = st.files + (targetPath to restored),
                tasks = nextTasks,
                statusMessage = "Restored \"${restored.displayTitle}\""
            )
        }
        val treeUri = state.settings.vaultTreeUri
        viewModelScope.launch {
            vaultRepo.save(restored, treeUri)
            vaultRepo.delete(trashPath, treeUri)
        }
    }

    fun permanentlyDeleteNote(trashPath: String) {
        val state = _ui.value
        val target = state.trashFiles[trashPath] ?: return
        val displayName = target.displayTitle
        _ui.update { st ->
            st.copy(
                trashFiles = st.trashFiles - trashPath,
                statusMessage = "Permanently deleted \"$displayName\""
            )
        }
        viewModelScope.launch { vaultRepo.delete(trashPath, state.settings.vaultTreeUri) }
    }

    fun emptyRecycleBin() {
        val state = _ui.value
        val paths = state.trashFiles.keys.toList()
        if (paths.isEmpty()) return
        _ui.update {
            it.copy(
                trashFiles = emptyMap(),
                statusMessage = "Recycle Bin emptied"
            )
        }
        viewModelScope.launch {
            paths.forEach { path -> vaultRepo.delete(path, state.settings.vaultTreeUri) }
        }
    }

    fun updateActiveNoteBody(newBody: String) {
        val path = _ui.value.activeNotePath ?: return
        val note = _ui.value.files[path] ?: return
        val updated = note.copy(body = newBody, date = _ui.value.today)
        saveNote(updated)
        if (path == "Tasks/Tasks.md") {
            _ui.update { it.copy(tasks = MarkdownCodec.parseTasksFromMarkdown(newBody)) }
        }
    }

    fun toggleCheckboxInReadMode(path: String, checkboxIndex: Int) {
        val note = _ui.value.files[path] ?: return
        val newBody = MarkdownCodec.toggleCheckboxAtIndex(note.body, checkboxIndex)
        saveNote(note.copy(body = newBody, date = _ui.value.today))
        if (path == "Tasks/Tasks.md") {
            _ui.update { it.copy(tasks = MarkdownCodec.parseTasksFromMarkdown(newBody)) }
        }
    }

    fun addTagToActiveNote(rawTag: String) {
        val clean = rawTag.trim().removePrefix("#").lowercase().replace(Regex("[^\\w-]"), "")
        if (clean.isEmpty()) return
        if (_ui.value.isNewNoteDraft) {
            _ui.update {
                it.copy(
                    draftNoteTags = (it.draftNoteTags + clean).distinct(),
                    statusMessage = "Added #$clean"
                )
            }
            return
        }
        val path = _ui.value.activeNotePath ?: return
        val note = _ui.value.files[path] ?: return
        val newTags = (note.tags + clean).distinct()
        saveNote(note.copy(tags = newTags))
        _ui.update { it.copy(statusMessage = "Added #$clean") }
    }

    fun renameTagGlobally(oldTag: String, newRawTag: String) {
        val from = oldTag.trim().removePrefix("#").lowercase()
        val to = newRawTag.trim().removePrefix("#").lowercase().replace(Regex("[^\\w-]"), "")
        if (from.isEmpty() || to.isEmpty() || from == to) return
        _ui.value.files.values.forEach { note ->
            val updatedTags = note.tags.map { if (it.equals(from, true)) to else it }.distinct()
            val updatedBody = MarkdownCodec.renameTagInBody(note.body, from, to)
            if (updatedTags != note.tags || updatedBody != note.body) {
                saveNote(note.copy(tags = updatedTags, body = updatedBody))
            }
        }
        val updatedTasks = _ui.value.tasks.map { if (it.tag == from) it.copy(tag = to) else it }
        if (updatedTasks != _ui.value.tasks) persistTasks(updatedTasks)
        if (_ui.value.notesTagFilter == from) _ui.update { it.copy(notesTagFilter = to) }
        _ui.update { it.copy(statusMessage = "Renamed #$from → #$to") }
    }

    fun deleteTagGlobally(tag: String) {
        val target = tag.trim().removePrefix("#").lowercase()
        _ui.value.files.values.forEach { note ->
            val updatedTags = note.tags.filterNot { it.equals(target, true) }
            val updatedBody = MarkdownCodec.deleteTagInBody(note.body, target)
            if (updatedTags != note.tags || updatedBody != note.body) {
                saveNote(note.copy(tags = updatedTags, body = updatedBody))
            }
        }
        val updatedTasks = _ui.value.tasks.map { if (it.tag == target) it.copy(tag = null) else it }
        if (updatedTasks != _ui.value.tasks) persistTasks(updatedTasks)
        if (_ui.value.notesTagFilter == target) _ui.update { it.copy(notesTagFilter = null) }
        _ui.update { it.copy(statusMessage = "Deleted #$target") }
    }

    private fun saveNote(note: NoteFile) {
        val stamped = note.copy(updatedAt = System.currentTimeMillis())
        _ui.update { it.copy(files = it.files + (stamped.relativePath to stamped)) }
        viewModelScope.launch { vaultRepo.save(stamped, _ui.value.settings.vaultTreeUri) }
    }

    private fun syncUntitledFilenameIfNeeded(path: String) {
        val note = _ui.value.files[path] ?: return
        if (!Regex("^Untitled\\s+\\d+$", RegexOption.IGNORE_CASE).matches(note.fileNameWithoutExt)) return
        val heading = MarkdownCodec.extractHeading(note.body) ?: return
        val safe = MarkdownCodec.sanitizeFileName(heading)
        if (safe.isEmpty() || safe == note.fileNameWithoutExt) return

        var target = "${note.folder}/$safe.md"
        var n = 2
        while (_ui.value.files.containsKey(target) && target != path) {
            target = "${note.folder}/$safe $n.md"
            n++
        }
        val moved = note.copy(relativePath = target, updatedAt = System.currentTimeMillis())
        _ui.update {
            it.copy(
                files = (it.files - path) + (target to moved),
                activeNotePath = if (it.activeNotePath == path) target else it.activeNotePath
            )
        }
        viewModelScope.launch {
            vaultRepo.rename(path, target, _ui.value.settings.vaultTreeUri)
        }
    }

    // -------------------------------------------------------------------------
    // Offline AI
    // -------------------------------------------------------------------------
    fun toggleAiModelLoaded() {
        val state = _ui.value
        if (state.aiLoading) return
        if (state.aiLoaded) {
            ai.unload()
            _ui.update { it.copy(aiLoaded = false, statusMessage = "Model unloaded") }
        } else {
            loadAiModel()
        }
    }

    private fun loadAiModel(onReady: (() -> Unit)? = null) {
        val state = _ui.value
        _ui.update { it.copy(aiLoading = true) }
        viewModelScope.launch {
            val path = state.settings.modelUri ?: ""
            val res = ai.load(path, state.settings.contextTokens, state.settings.useMmap)
            res.onSuccess { desc ->
                _ui.update {
                    it.copy(
                        aiLoading = false,
                        aiLoaded = true,
                        statusMessage = if (desc.isNotBlank()) "Loaded: $desc" else "Model loaded"
                    )
                }
                onReady?.invoke()
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        aiLoading = false,
                        aiLoaded = false,
                        statusMessage = err.message ?: "Model load failed"
                    )
                }
            }
        }
    }

    fun toggleAiVaultContext() = _ui.update { it.copy(aiUseVaultContext = !it.aiUseVaultContext) }

    fun clearAiChat() {
        aiRequestJob?.cancel()
        aiRequestJob = null
        ai.cancel()
        _ui.update {
            it.copy(
                aiGenerating = false,
                aiMessages = listOf(welcomeAiMessage()),
                statusMessage = "Started a fresh chat"
            )
        }
    }

    fun sendAiMessage(prompt: String) {
        val text = prompt.trim()
        if (text.isEmpty() || _ui.value.aiGenerating) return

        val dispatch: () -> Unit = {
            // Collect last 6 real conversation messages so the AI remembers prior turns
            val recentHistory = _ui.value.aiMessages
                .filter { it.id != "welcome" && it.text.isNotBlank() }
                .takeLast(6)
                .map { m -> (if (m.isUser) "user" else "assistant") to m.text }

            val userMsg = AiMessage(UUID.randomUUID().toString(), true, text, "Just now")
            val assistantId = UUID.randomUUID().toString()
            val placeholder = AiMessage(
                id = assistantId,
                isUser = false,
                text = "",
                subtitle = "${_ui.value.settings.modelDisplayName} · Local"
            )
            _ui.update {
                it.copy(
                    aiGenerating = true,
                    aiMessages = it.aiMessages + userMsg + placeholder
                )
            }
            aiRequestJob?.cancel()
            aiRequestJob = viewModelScope.launch {
                val (reply, action) = try {
                    ai.respond(
                        userPrompt = text,
                        history = recentHistory,
                        allNotes = _ui.value.files,
                        tasks = _ui.value.tasks,
                        excludedFolders = _ui.value.settings.excludedFolders,
                        includeVaultContext = _ui.value.aiUseVaultContext,
                        userNickname = _ui.value.settings.userNickname,
                        chatSystemPromptOverride = _ui.value.settings.aiChatSystemPrompt,
                        writeSystemPromptOverride = _ui.value.settings.aiWriteSystemPrompt,
                        templateSystemPromptOverride = _ui.value.settings.aiTemplateSystemPrompt,
                        today = _ui.value.today,
                        onToken = { piece ->
                            _ui.update { st ->
                                st.copy(
                                    aiMessages = st.aiMessages.map { m ->
                                        if (m.id == assistantId) m.copy(text = m.text + piece) else m
                                    }
                                )
                            }
                        }
                    )
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Pair("Generation error: ${t.message ?: t.javaClass.simpleName}", null)
                }
                val autoSave = _ui.value.settings.aiSaveMode == AiSaveMode.AUTO_SAVE
                val msgStillPresent = _ui.value.aiMessages.any { it.id == assistantId }
                val finalAction = if (msgStillPresent && autoSave && action != null) {
                    applyActionInternal(action)
                    action.copy(status = ProposedActionStatus.SAVED)
                } else {
                    action
                }

                _ui.update { st ->
                    st.copy(
                        aiGenerating = false,
                        aiMessages = st.aiMessages.map { m ->
                            if (m.id == assistantId) m.copy(text = reply, proposedAction = finalAction) else m
                        },
                        statusMessage = if (msgStillPresent && autoSave && action != null) "Saved ${action.relativePath}" else st.statusMessage
                    )
                }
            }
        }

        if (_ui.value.aiLoaded) dispatch() else loadAiModel(onReady = dispatch)
    }

    fun confirmProposedAction(messageId: String) {
        val msg = _ui.value.aiMessages.firstOrNull { it.id == messageId } ?: return
        val action = msg.proposedAction ?: return
        applyActionInternal(action)
        _ui.update { st ->
            st.copy(
                aiMessages = st.aiMessages.map { m ->
                    if (m.id == messageId) m.copy(proposedAction = action.copy(status = ProposedActionStatus.SAVED)) else m
                },
                statusMessage = "Saved ${action.relativePath}"
            )
        }
    }

    fun dismissProposedAction(messageId: String) {
        _ui.update { st ->
            st.copy(
                aiMessages = st.aiMessages.map { m ->
                    if (m.id == messageId && m.proposedAction != null) {
                        m.copy(proposedAction = m.proposedAction.copy(status = ProposedActionStatus.DISMISSED))
                    } else m
                }
            )
        }
    }

    fun undoProposedAction(messageId: String) {
        val msg = _ui.value.aiMessages.firstOrNull { it.id == messageId } ?: return
        val action = msg.proposedAction ?: return
        val backup = undoBackups.remove(action.id)
        viewModelScope.launch {
            if (backup != null) {
                vaultRepo.save(backup, _ui.value.settings.vaultTreeUri)
                _ui.update { st -> st.copy(files = st.files + (backup.relativePath to backup)) }
            } else {
                vaultRepo.delete(action.relativePath, _ui.value.settings.vaultTreeUri)
                _ui.update { st -> st.copy(files = st.files - action.relativePath) }
            }
            _ui.update { st ->
                st.copy(
                    aiMessages = st.aiMessages.map { m ->
                        if (m.id == messageId) m.copy(proposedAction = action.copy(status = ProposedActionStatus.REVERTED)) else m
                    },
                    statusMessage = "Reverted ${action.relativePath}"
                )
            }
        }
    }

    private fun applyActionInternal(action: ProposedVaultAction) {
        val existing = _ui.value.files[action.relativePath]
        undoBackups[action.id] = existing

        if (action.isTask) {
            addTask(action.body, action.taskDate, action.tags.firstOrNull())
            return
        }

        val updatedNote = if (action.isAppend && existing != null) {
            existing.copy(
                date = _ui.value.today,
                updatedAt = System.currentTimeMillis(),
                tags = (existing.tags + action.tags).distinct(),
                body = existing.body.trimEnd() + "\n" + action.body.trim()
            )
        } else {
            NoteFile(
                relativePath = action.relativePath,
                folder = action.folder,
                date = _ui.value.today,
                updatedAt = System.currentTimeMillis(),
                tags = action.tags,
                aiCreated = true,
                body = action.body
            )
        }
        saveNote(updatedNote)
    }

    // -------------------------------------------------------------------------
    // Settings & PIN Lock
    // -------------------------------------------------------------------------
    fun setTheme(theme: CalmTheme) { viewModelScope.launch { settingsStore.setTheme(theme) } }
    fun setAiSaveMode(mode: AiSaveMode) { viewModelScope.launch { settingsStore.setAiSaveMode(mode) } }
    fun setFontSize(sizeSp: Float) { viewModelScope.launch { settingsStore.setFontSize(sizeSp) } }
    fun setLineHeight(mult: Float) { viewModelScope.launch { settingsStore.setLineHeight(mult) } }
    fun setUseMmap(enabled: Boolean) { viewModelScope.launch { settingsStore.setUseMmap(enabled) } }
    fun setModelKeepAliveMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsStore.setModelKeepAliveMinutes(minutes)
            if (minutes < 0) unloadTimerJob?.cancel()
        }
    }
    fun setUserNickname(name: String) {
        viewModelScope.launch {
            settingsStore.setUserNickname(name)
            _ui.update {
                it.copy(
                    statusMessage = if (name.isBlank()) "Nickname cleared" else "AI will call you ${name.trim()}"
                )
            }
        }
    }
    fun setAiChatSystemPrompt(prompt: String) {
        viewModelScope.launch {
            val clean = prompt.trim()
            val stored = if (clean == LocalAiController.DEFAULT_CHAT_SYSTEM_PROMPT) "" else clean
            settingsStore.setAiChatSystemPrompt(stored)
            _ui.update {
                it.copy(statusMessage = if (stored.isEmpty()) "Chat prompt reset to default" else "Chat prompt saved")
            }
        }
    }
    fun setAiWriteSystemPrompt(prompt: String) {
        viewModelScope.launch {
            val clean = prompt.trim()
            val stored = if (clean == LocalAiController.DEFAULT_WRITE_SYSTEM_PROMPT) "" else clean
            settingsStore.setAiWriteSystemPrompt(stored)
            _ui.update {
                it.copy(statusMessage = if (stored.isEmpty()) "Note-saving prompt reset to default" else "Note-saving prompt saved")
            }
        }
    }
    fun setAiTemplateSystemPrompt(prompt: String) {
        viewModelScope.launch {
            val clean = prompt.trim()
            val stored = if (clean == LocalAiController.DEFAULT_TEMPLATE_SYSTEM_PROMPT) "" else clean
            settingsStore.setAiTemplateSystemPrompt(stored)
            _ui.update {
                it.copy(statusMessage = if (stored.isEmpty()) "Template prompt reset to default" else "Template prompt saved")
            }
        }
    }
    fun setSwipeRightToDelete(enabled: Boolean) { viewModelScope.launch { settingsStore.setSwipeRightToDelete(enabled) } }
    fun setLongPressToDelete(enabled: Boolean) { viewModelScope.launch { settingsStore.setLongPressToDelete(enabled) } }

    fun linkVaultFolder(uri: Uri) {
        viewModelScope.launch {
            settingsStore.setVaultTreeUri(uri.toString())
            reloadVault(uri.toString())
            _ui.update { it.copy(statusMessage = "Vault folder connected") }
        }
    }

    fun selectModelUri(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val check = ai.validateGgufUri(uri)
            if (check.isFailure) {
                _ui.update {
                    it.copy(
                        statusMessage = check.exceptionOrNull()?.message
                            ?: "Not a valid .gguf file."
                    )
                }
                return@launch
            }
            aiRequestJob?.cancel()
            aiRequestJob = null
            ai.cancel()
            ai.unload()
            settingsStore.setModel(uri.toString(), displayName)
            _ui.update {
                it.copy(
                    aiLoaded = false,
                    aiGenerating = false,
                    aiMessages = listOf(welcomeAiMessage()),
                    statusMessage = "Selected $displayName — open AI tab & tap Load"
                )
            }
        }
    }

    fun enablePin(pin: String) {
        viewModelScope.launch {
            settingsStore.enablePin(pin)
            _ui.update { it.copy(statusMessage = "4-digit PIN lock enabled") }
        }
    }

    fun disablePin() {
        viewModelScope.launch {
            settingsStore.disablePin()
            _ui.update { it.copy(isLocked = false, statusMessage = "PIN lock turned off") }
        }
    }

    fun lockNow() {
        if (_ui.value.settings.pinEnabled) {
            _ui.update { it.copy(isLocked = true) }
        }
    }

    fun tryUnlock(pin: String): Boolean {
        val ok = settingsStore.verifyPin(pin, _ui.value.settings)
        if (ok) _ui.update { it.copy(isLocked = false, tab = AppTab.TASKS) }
        return ok
    }
}
