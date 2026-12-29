package app.clarivault.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.clarivault.data.TaskItem
import app.clarivault.data.TaskView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    tasks: List<TaskItem>,
    today: String,
    taskView: TaskView,
    swipeRightToDelete: Boolean,
    longPressToDelete: Boolean,
    onSwitchView: (TaskView) -> Unit,
    onToggleTask: (String) -> Unit,
    onAddTask: (text: String, date: String?, tag: String?) -> Unit,
    onUpdateTask: (id: String, text: String, date: String?, tag: String?) -> Unit,
    onDeleteTask: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showTaskSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var confirmDeleteTask by remember { mutableStateOf<TaskItem?>(null) }

    val todayItems = remember(tasks, today) {
        tasks.filter { it.date == null || it.date == today }
            .sortedBy { it.done }
    }
    val scheduledItems = remember(tasks, today) {
        tasks.filter { it.date != null && it.date != today }
            .sortedBy { it.date }
    }
    val scheduledGrouped = remember(scheduledItems) {
        scheduledItems.groupBy { it.date!! }
    }
    val openTodayCount = todayItems.count { !it.done }
    val prettyToday = remember(today) {
        LocalDate.parse(today).format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
    }

    @Composable
    fun TaskItemContainer(task: TaskItem) {
        if (swipeRightToDelete) {
            val dismissState = rememberSwipeToDismissBoxState(
                confirmValueChange = { value ->
                    if (value == SwipeToDismissBoxValue.StartToEnd) {
                        onDeleteTask(task.id)
                        true
                    } else false
                }
            )
            SwipeToDismissBox(
                state = dismissState,
                enableDismissFromStartToEnd = true,
                enableDismissFromEndToStart = false,
                backgroundContent = {
                    val direction = dismissState.dismissDirection
                    if (direction == SwipeToDismissBoxValue.StartToEnd) {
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
                                    contentDescription = "Delete",
                                    tint = if (active) colors.surface else colors.error
                                )
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) colors.surface else colors.error
                                )
                            }
                        }
                    }
                }
            ) {
                TaskRowCard(
                    task = task,
                    today = today,
                    onToggle = { onToggleTask(task.id) },
                    onEdit = { editingTask = task; showTaskSheet = true },
                    onLongPress = if (longPressToDelete) { { confirmDeleteTask = task } } else null,
                    onDelete = { onDeleteTask(task.id) }
                )
            }
        } else {
            TaskRowCard(
                task = task,
                today = today,
                onToggle = { onToggleTask(task.id) },
                onEdit = { editingTask = task; showTaskSheet = true },
                onLongPress = if (longPressToDelete) { { confirmDeleteTask = task } } else null,
                onDelete = { onDeleteTask(task.id) }
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top-middle Today / Scheduled switch
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    val isToday = taskView == TaskView.TODAY
                    Surface(
                        shape = CircleShape,
                        color = if (isToday) colors.primary else colors.surface,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSwitchView(TaskView.TODAY) }
                    ) {
                        Text(
                            text = if (openTodayCount > 0) "Today · $openTodayCount" else "Today",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isToday) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (!isToday) colors.primary else colors.surface,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSwitchView(TaskView.SCHEDULED) }
                    ) {
                        Text(
                            text = if (scheduledItems.isNotEmpty()) "Scheduled · ${scheduledItems.size}" else "Scheduled",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (!isToday) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Relaxed header + Add button
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column {
                Text(
                    text = if (taskView == TaskView.TODAY) prettyToday else "Upcoming dates",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (taskView == TaskView.TODAY) "Today's Tasks" else "Scheduled",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onBackground
                )
            }
            Button(
                onClick = { editingTask = null; showTaskSheet = true },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Task")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (taskView == TaskView.TODAY) {
                if (todayItems.isEmpty()) {
                    item { EmptyTasksHint("Clear slate for today. Tap + Task to add one.") }
                } else {
                    items(todayItems, key = { it.id }) { task -> TaskItemContainer(task) }
                }
            } else {
                if (scheduledGrouped.isEmpty()) {
                    item { EmptyTasksHint("No scheduled future tasks yet.") }
                } else {
                    scheduledGrouped.forEach { (dateIso, itemsForDate) ->
                        item(key = "hdr_$dateIso") {
                            val label = runCatching {
                                LocalDate.parse(dateIso).format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
                            }.getOrDefault(dateIso)
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                            )
                        }
                        items(itemsForDate, key = { it.id }) { task -> TaskItemContainer(task) }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (confirmDeleteTask != null) {
        val target = confirmDeleteTask!!
        AlertDialog(
            onDismissRequest = { confirmDeleteTask = null },
            title = { Text("Delete task?") },
            text = { Text("\"${target.text}\" will be removed from Tasks.md.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteTask(target.id)
                    confirmDeleteTask = null
                }) { Text("Delete", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTask = null }) { Text("Cancel") }
            }
        )
    }

    if (showTaskSheet) {
        TaskEditorSheet(
            today = today,
            initial = editingTask,
            onDismiss = { showTaskSheet = false; editingTask = null },
            onSave = { text, date, tag ->
                val cur = editingTask
                if (cur != null) onUpdateTask(cur.id, text, date, tag)
                else onAddTask(text, date, tag)
                showTaskSheet = false
                editingTask = null
            },
            onDelete = editingTask?.let { t ->
                {
                    onDeleteTask(t.id)
                    showTaskSheet = false
                    editingTask = null
                }
            }
        )
    }
}

@Composable
private fun EmptyTasksHint(text: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRowCard(
    task: TaskItem,
    today: String,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onLongPress: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (task.done) colors.surfaceVariant else colors.surface,
        border = BorderStroke(1.dp, if (task.done) colors.outlineVariant else colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = onLongPress
            )
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (task.done) colors.primary else colors.surface)
                    .border(
                        width = 1.4.dp,
                        color = if (task.done) colors.primary else colors.onSurfaceVariant,
                        shape = RoundedCornerShape(7.dp)
                    )
                    .clickable(onClick = onToggle)
            ) {
                if (task.done) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Completed",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.text,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.done) colors.onSurfaceVariant else colors.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dateLabel = when (task.date) {
                        null -> "No date"
                        today -> "Today"
                        else -> runCatching {
                            LocalDate.parse(task.date).format(DateTimeFormatter.ofPattern("MMM d"))
                        }.getOrDefault(task.date)
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (task.date != null) colors.primaryContainer else colors.surfaceVariant
                    ) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (task.date != null) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (!task.tag.isNullOrBlank()) {
                        Text(
                            text = "#${task.tag}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit task",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Delete task",
                    tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskEditorSheet(
    today: String,
    initial: TaskItem?,
    onDismiss: () -> Unit,
    onSave: (text: String, date: String?, tag: String?) -> Unit,
    onDelete: (() -> Unit)?
) {
    val tomorrow = remember(today) { LocalDate.parse(today).plusDays(1).toString() }
    var text by remember { mutableStateOf(initial?.text ?: "") }
    var pickedDate by remember { mutableStateOf(initial?.date) }
    var tag by remember { mutableStateOf(initial?.tag ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = if (initial != null) "Edit Task" else "New Task",
                style = MaterialTheme.typography.titleLarge
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Task") },
                singleLine = false,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = pickedDate == null,
                    onClick = { pickedDate = null },
                    label = { Text("No date") }
                )
                FilterChip(
                    selected = pickedDate == today,
                    onClick = { pickedDate = today },
                    label = { Text("Today") }
                )
                FilterChip(
                    selected = pickedDate == tomorrow,
                    onClick = { pickedDate = tomorrow },
                    label = { Text("Tomorrow") }
                )
            }
            TextButton(onClick = { showDatePicker = true }) {
                Text(pickedDate?.let { "Date: $it (Change)" } ?: "Pick custom date…")
            }
            OutlinedTextField(
                value = tag,
                onValueChange = { tag = it },
                label = { Text("Optional #tag") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (onDelete != null) {
                    OutlinedButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    enabled = text.isNotBlank(),
                    onClick = { onSave(text, pickedDate, tag.ifBlank { null }) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (initial != null) "Save Changes" else "Add Task")
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        pickedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}
