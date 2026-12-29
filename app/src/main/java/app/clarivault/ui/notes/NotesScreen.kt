package app.clarivault.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.clarivault.data.NoteFile
import app.clarivault.ui.components.MarkdownView
import app.clarivault.ui.components.WriteReadToggle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun splitNoteHeadingAndBody(rawBody: String): Pair<String, String> {
    val lines = rawBody.lines()
    val first = lines.firstOrNull() ?: return "" to ""
    return if (first.startsWith("# ")) {
        val title = first.removePrefix("# ").trim()
        val rest = lines.drop(1).dropWhile { it.isBlank() }.joinToString("\n")
        title to rest
    } else {
        "" to rawBody
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NotesScreen(
    files: Map<String, NoteFile>,
    trashFiles: Map<String, NoteFile>,
    activeNotePath: String?,
    isNewNoteDraft: Boolean,
    draftNoteTitle: String,
    draftNoteBody: String,
    draftNoteTags: List<String>,
    isEditMode: Boolean,
    folderFilter: String,
    tagFilter: String?,
    searchQuery: String,
    swipeRightToDelete: Boolean,
    longPressToDelete: Boolean,
    fontSizeSp: Float,
    lineHeightMult: Float,
    onSetFolderFilter: (String) -> Unit,
    onSetTagFilter: (String?) -> Unit,
    onSetSearchQuery: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onCloseNote: () -> Unit,
    onToggleMode: () -> Unit,
    onCreateNote: () -> Unit,
    onUpdateDraftNote: (title: String, body: String) -> Unit,
    onUpdateNoteTitleAndBody: (title: String, body: String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onRestoreNote: (String) -> Unit,
    onPermanentlyDeleteNote: (String) -> Unit,
    onEmptyRecycleBin: () -> Unit,
    onUpdateNoteBody: (String) -> Unit,
    onCheckboxToggle: (path: String, index: Int) -> Unit,
    onAddTagToActiveNote: (String) -> Unit,
    onRenameTagGlobally: (oldTag: String, newTag: String) -> Unit,
    onDeleteTagGlobally: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showTagManager by remember { mutableStateOf(false) }
    var showRecycleBin by remember { mutableStateOf(false) }
    var confirmDeleteNote by remember { mutableStateOf<NoteFile?>(null) }

    // Brand-new blank note draft editor with separate Title & Body inputs
    if (isNewNoteDraft) {
        BackHandler(enabled = true) { onCloseNote() }
        var addingTag by remember { mutableStateOf(false) }
        var newTagText by remember { mutableStateOf("") }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                TextButton(onClick = onCloseNote) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
                    Text("Notes")
                }
                Text(
                    text = draftNoteTitle.trim().ifEmpty { "New Note" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                WriteReadToggle(isEditMode = true, onToggle = onToggleMode)
            }
            HorizontalDivider(color = colors.outlineVariant)

            // Tag row with inline `+ tag` composer
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                draftNoteTags.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (addingTag) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        singleLine = true,
                        placeholder = { Text("tag") },
                        modifier = Modifier.width(110.dp)
                    )
                    TextButton(onClick = {
                        onAddTagToActiveNote(newTagText)
                        newTagText = ""
                        addingTag = false
                    }) { Text("Add") }
                    TextButton(onClick = { addingTag = false; newTagText = "" }) { Text("×") }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { addingTag = true }
                    ) {
                        Text(
                            text = "+ tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 8.dp)
            ) {
                // Separate Title input (zero pre-written text)
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    if (draftNoteTitle.isEmpty()) {
                        Text(
                            text = "Note title",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                    BasicTextField(
                        value = draftNoteTitle,
                        onValueChange = { onUpdateDraftNote(it, draftNoteBody) },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                HorizontalDivider(
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                // Separate Body input (zero pre-written text)
                Box(modifier = Modifier.fillMaxWidth().height(520.dp)) {
                    if (draftNoteBody.isEmpty()) {
                        Text(
                            text = "Start writing…",
                            style = TextStyle(
                                color = colors.onSurfaceVariant.copy(alpha = 0.45f),
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * lineHeightMult).sp
                            )
                        )
                    }
                    BasicTextField(
                        value = draftNoteBody,
                        onValueChange = { onUpdateDraftNote(draftNoteTitle, it) },
                        textStyle = TextStyle(
                            color = colors.onBackground,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * lineHeightMult).sp
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(520.dp)
                    )
                }
            }
        }
        return
    }

    val activeNote = activeNotePath?.let { files[it] }
    if (activeNote != null) {
        // Intercept Android system Back button so it returns to Notes list instead of exiting the app
        BackHandler(enabled = true) { onCloseNote() }

        var addingTag by remember { mutableStateOf(false) }
        var newTagText by remember { mutableStateOf("") }
        val useSplitEditor = isEditMode && activeNote.folder != "Daily" && activeNote.folder != "Tasks"
        var editTitle by remember(activeNote.relativePath, isEditMode) {
            mutableStateOf(splitNoteHeadingAndBody(activeNote.body).first)
        }
        var editBody by remember(activeNote.relativePath, isEditMode) {
            mutableStateOf(splitNoteHeadingAndBody(activeNote.body).second)
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                TextButton(onClick = onCloseNote) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
                    Text("Notes")
                }
                Text(
                    text = activeNote.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                WriteReadToggle(isEditMode = isEditMode, onToggle = onToggleMode)
            }
            HorizontalDivider(color = colors.outlineVariant)

            // Tag row with inline `+ tag` composer
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                activeNote.allTags.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onSetTagFilter(tag)
                                onCloseNote()
                            }
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (addingTag) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        singleLine = true,
                        placeholder = { Text("tag") },
                        modifier = Modifier.width(110.dp)
                    )
                    TextButton(onClick = {
                        onAddTagToActiveNote(newTagText)
                        newTagText = ""
                        addingTag = false
                    }) { Text("Add") }
                    TextButton(onClick = { addingTag = false; newTagText = "" }) { Text("×") }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { addingTag = true }
                    ) {
                        Text(
                            text = "+ tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (useSplitEditor) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 8.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        if (editTitle.isEmpty()) {
                            Text(
                                text = "Note title",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                        BasicTextField(
                            value = editTitle,
                            onValueChange = {
                                editTitle = it
                                onUpdateNoteTitleAndBody(editTitle, editBody)
                            },
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HorizontalDivider(
                        color = colors.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Box(modifier = Modifier.fillMaxWidth().height(520.dp)) {
                        if (editBody.isEmpty()) {
                            Text(
                                text = "Start writing…",
                                style = TextStyle(
                                    color = colors.onSurfaceVariant.copy(alpha = 0.45f),
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * lineHeightMult).sp
                                )
                            )
                        }
                        BasicTextField(
                            value = editBody,
                            onValueChange = {
                                editBody = it
                                onUpdateNoteTitleAndBody(editTitle, editBody)
                            },
                            textStyle = TextStyle(
                                color = colors.onBackground,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * lineHeightMult).sp
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(520.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 8.dp)
                ) {
                    if (isEditMode) {
                        BasicTextField(
                            value = activeNote.body,
                            onValueChange = onUpdateNoteBody,
                            textStyle = TextStyle(
                                color = colors.onBackground,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * lineHeightMult).sp
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(540.dp)
                        )
                    } else {
                        MarkdownView(
                            markdown = activeNote.body,
                            fontSizeSp = fontSizeSp,
                            lineHeightMult = lineHeightMult,
                            onCheckboxToggle = { idx -> onCheckboxToggle(activeNote.relativePath, idx) }
                        )
                    }
                }
            }
        }
        return
    }

    // Recycle Bin screen
    if (showRecycleBin) {
        BackHandler(enabled = true) { showRecycleBin = false }
        var confirmPermanentDelete by remember { mutableStateOf<NoteFile?>(null) }
        var confirmEmptyBin by remember { mutableStateOf(false) }
        val sortedTrash = remember(trashFiles) {
            trashFiles.values.sortedByDescending { it.deletedAt ?: it.updatedAt }
        }
        val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, HH:mm") }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                TextButton(onClick = { showRecycleBin = false }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
                    Text("Notes")
                }
                Text(
                    text = "Recycle Bin",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                if (sortedTrash.isNotEmpty()) {
                    TextButton(onClick = { confirmEmptyBin = true }) {
                        Text("Empty", color = colors.error)
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)

            if (sortedTrash.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp)
                ) {
                    Text(
                        text = "Recycle Bin is empty.\nDeleted notes will appear here so you can recover them.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(sortedTrash, key = { it.relativePath }) { note ->
                        val snippet = note.body
                            .lines()
                            .firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("# ") }
                            ?.replace(Regex("\\[\\[|\\]\\]"), "")
                            ?.trim()
                            .orEmpty()
                        val deletedLabel = note.deletedAt?.let { millis ->
                            runCatching {
                                Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dateFmt)
                            }.getOrNull()
                        } ?: note.date
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = note.displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "From ${note.deletedFrom ?: "Notes"} · Deleted $deletedLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                                if (snippet.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = snippet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    TextButton(onClick = { onRestoreNote(note.relativePath) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.RestoreFromTrash,
                                            contentDescription = "Restore",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Restore")
                                    }
                                    TextButton(onClick = { confirmPermanentDelete = note }) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteForever,
                                            contentDescription = "Delete permanently",
                                            tint = colors.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Delete forever", color = colors.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (confirmPermanentDelete != null) {
            val target = confirmPermanentDelete!!
            AlertDialog(
                onDismissRequest = { confirmPermanentDelete = null },
                title = { Text("Delete permanently?") },
                text = { Text("\"${target.displayTitle}\" will be permanently deleted. This cannot be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        onPermanentlyDeleteNote(target.relativePath)
                        confirmPermanentDelete = null
                    }) { Text("Delete forever", color = colors.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmPermanentDelete = null }) { Text("Cancel") }
                }
            )
        }

        if (confirmEmptyBin) {
            AlertDialog(
                onDismissRequest = { confirmEmptyBin = false },
                title = { Text("Empty Recycle Bin?") },
                text = { Text("All ${sortedTrash.size} deleted note(s) will be permanently removed. This cannot be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        onEmptyRecycleBin()
                        confirmEmptyBin = false
                    }) { Text("Empty Bin", color = colors.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmEmptyBin = false }) { Text("Cancel") }
                }
            )
        }
        return
    }

    val tagCounts = remember(files) {
        files.values
            .flatMap { it.allTags }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    }
    val q = searchQuery.trim().lowercase()
    val filtered = remember(files, folderFilter, tagFilter, q) {
        files.values
            .filter { folderFilter == "All" || it.folder == folderFilter }
            .filter { tagFilter == null || tagFilter in it.allTags }
            .filter { f ->
                q.isEmpty() ||
                    f.relativePath.lowercase().contains(q) ||
                    f.displayTitle.lowercase().contains(q) ||
                    f.body.lowercase().contains(q) ||
                    f.allTags.any { "#$it".contains(q) }
            }
            .sortedByDescending { it.updatedAt }
    }

    @Composable
    fun NoteCard(note: NoteFile) {
        val snippet = note.body
            .lines()
            .firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("# ") }
            ?.replace(Regex("\\[\\[|\\]\\]"), "")
            ?.trim()
            .orEmpty()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outline),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = { onOpenNote(note.relativePath) },
                    onLongClick = if (longPressToDelete) { { confirmDeleteNote = note } } else null
                )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = note.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = note.folder,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                if (snippet.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = snippet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = note.date,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                    note.allTags.take(3).forEach { tag ->
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary
                        )
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column {
                Text("Vault", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${files.size} .md files · ${tagCounts.size} hashtags",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = { showRecycleBin = true }) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Recycle Bin",
                        tint = colors.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showTagManager = true }
                ) {
                    Text(
                        "# Tags",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Button(
                    onClick = onCreateNote,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Note")
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSetSearchQuery,
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Search notes or #hashtag…") },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            listOf("All", "Notes", "Tasks", "Daily", "Ideas").forEach { folder ->
                FilterChip(
                    selected = folderFilter == folder,
                    onClick = { onSetFolderFilter(folder) },
                    label = { Text(folder) }
                )
            }
        }

        if (tagCounts.isNotEmpty() || tagFilter != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp)
            ) {
                if (tagFilter != null) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primary,
                        modifier = Modifier.clip(CircleShape).clickable { onSetTagFilter(null) }
                    ) {
                        Text(
                            "× #$tagFilter",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                tagCounts.take(10).filter { it.key != tagFilter }.forEach { (tag, count) ->
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceVariant,
                        modifier = Modifier.clip(CircleShape).clickable { onSetTagFilter(tag) }
                    ) {
                        Text(
                            "#$tag $count",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.relativePath }) { note ->
                if (swipeRightToDelete) {
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.StartToEnd) {
                                onDeleteNote(note.relativePath)
                                true
                            } else false
                        }
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = true,
                        enableDismissFromEndToStart = false,
                        backgroundContent = {
                            if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                val active = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (active) colors.error else colors.error.copy(alpha = 0.2f))
                                        .padding(start = 20.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Move to Recycle Bin",
                                            tint = if (active) colors.surface else colors.error
                                        )
                                        Text(
                                            text = "Bin",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (active) colors.surface else colors.error
                                        )
                                    }
                                }
                            }
                        }
                    ) {
                        NoteCard(note)
                    }
                } else {
                    NoteCard(note)
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (confirmDeleteNote != null) {
        val target = confirmDeleteNote!!
        AlertDialog(
            onDismissRequest = { confirmDeleteNote = null },
            title = { Text("Move to Recycle Bin?") },
            text = { Text("\"${target.displayTitle}\" will be moved to the Recycle Bin. You can restore it anytime.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteNote(target.relativePath)
                    confirmDeleteNote = null
                }) { Text("Move to Bin", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteNote = null }) { Text("Cancel") }
            }
        )
    }

    if (showTagManager) {
        TagManagerSheet(
            tagCounts = tagCounts,
            onDismiss = { showTagManager = false },
            onFilter = { tag -> onSetTagFilter(tag); showTagManager = false },
            onRename = onRenameTagGlobally,
            onDelete = onDeleteTagGlobally
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TagManagerSheet(
    tagCounts: List<Map.Entry<String, Int>>,
    onDismiss: () -> Unit,
    onFilter: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    var renamingTag by remember { mutableStateOf<String?>(null) }
    var renameValue by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Manage Hashtags", style = MaterialTheme.typography.titleLarge)
            if (tagCounts.isEmpty()) {
                Text("No hashtags yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                tagCounts.forEach { (tag, count) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "#$tag  ·  $count",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onFilter(tag) }
                                    .padding(vertical = 6.dp)
                            )
                            TextButton(onClick = { renamingTag = tag; renameValue = tag }) {
                                Text("Rename")
                            }
                            TextButton(onClick = { onDelete(tag) }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (renamingTag != null) {
        AlertDialog(
            onDismissRequest = { renamingTag = null },
            title = { Text("Rename #$renamingTag") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text("New hashtag") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(renamingTag!!, renameValue)
                    renamingTag = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingTag = null }) { Text("Cancel") }
            }
        )
    }
}
