package app.clarivault.ui.journal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.clarivault.data.Mood
import app.clarivault.data.NoteFile
import app.clarivault.ui.components.MarkdownView
import app.clarivault.ui.components.WriteReadToggle
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun JournalScreen(
    today: String,
    selectedDate: String,
    files: Map<String, NoteFile>,
    isEditMode: Boolean,
    fontSizeSp: Float,
    lineHeightMult: Float,
    onSelectDate: (String) -> Unit,
    onStartJournaling: () -> Unit,
    onToggleMode: () -> Unit,
    onSelectMood: (String) -> Unit,
    onUpdateBody: (String) -> Unit,
    onCheckboxToggle: (path: String, index: Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val path = "Daily/$selectedDate.md"
    val entry = files[path]
    var showCalendar by remember { mutableStateOf(false) }

    val prettyDate = remember(selectedDate) {
        LocalDate.parse(selectedDate).format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
    }
    val isToday = selectedDate == today

    Column(modifier = Modifier.fillMaxSize()) {
        // Single-date top bar with Write/Read toggle and Calendar icon button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isToday) "Today" else "Journal Entry",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = prettyDate,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onBackground
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry != null) {
                    WriteReadToggle(isEditMode = isEditMode, onToggle = onToggleMode)
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable { showCalendar = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = "Calendar view",
                            tint = colors.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)

        if (entry == null) {
            // Calm empty state when nothing is written yet for the selected date
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (isToday) "Nothing written yet today" else "No entry for this day",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Saved as plain Markdown at $path in your vault folder.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                Button(onClick = onStartJournaling, shape = CircleShape) {
                    Text(if (isToday) "Start today's journaling" else "Start journaling")
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showCalendar = true }) {
                    Text("Browse past entries in calendar")
                }
            }
        } else {
            // Mood chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text("Mood:", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Mood.entries.forEach { mood ->
                    val selected = entry.mood == mood.id
                    Surface(
                        shape = CircleShape,
                        color = if (selected) colors.primaryContainer else colors.surface,
                        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outline),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSelectMood(mood.id) }
                    ) {
                        Text(
                            text = mood.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Relaxed editor / reader
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 8.dp)
            ) {
                if (isEditMode) {
                    BasicTextField(
                        value = entry.body,
                        onValueChange = onUpdateBody,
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
                } else {
                    MarkdownView(
                        markdown = entry.body,
                        fontSizeSp = fontSizeSp,
                        lineHeightMult = lineHeightMult,
                        onCheckboxToggle = { idx -> onCheckboxToggle(path, idx) }
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant)
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(path, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                val words = entry.body.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                Text("$words words", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }

    if (showCalendar) {
        JournalCalendarDialog(
            today = today,
            selectedDate = selectedDate,
            existingDates = files.keys
                .filter { it.startsWith("Daily/") && it.endsWith(".md") }
                .map { it.removePrefix("Daily/").removeSuffix(".md") }
                .toSet(),
            onDismiss = { showCalendar = false },
            onPickDate = { iso ->
                onSelectDate(iso)
                showCalendar = false
            }
        )
    }
}

@Composable
private fun JournalCalendarDialog(
    today: String,
    selectedDate: String,
    existingDates: Set<String>,
    onDismiss: () -> Unit,
    onPickDate: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var month by remember { mutableStateOf(YearMonth.from(LocalDate.parse(selectedDate))) }
    val firstDayOffset = month.atDay(1).dayOfWeek.value % 7 // Sun = 0
    val daysInMonth = month.lengthOfMonth()

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPickDate(today) }) { Text("Jump to Today") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month")
                }
                Text(
                    text = month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa").forEach { d ->
                        Text(
                            text = d,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
                for (week in 0 until totalCells / 7) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (dow in 0..6) {
                            val cellIndex = week * 7 + dow
                            val dayNum = cellIndex - firstDayOffset + 1
                            if (dayNum < 1 || dayNum > daysInMonth) {
                                Spacer(Modifier.weight(1f).height(40.dp))
                            } else {
                                val iso = month.atDay(dayNum).toString()
                                val hasEntry = iso in existingDates
                                val isSel = iso == selectedDate
                                val isTod = iso == today
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSel) colors.primary else colors.surface)
                                        .then(
                                            if (!isSel && isTod) Modifier.border(1.dp, colors.primary, RoundedCornerShape(10.dp))
                                            else Modifier
                                        )
                                        .clickable { onPickDate(iso) }
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSel || isTod) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSel) colors.onPrimary else if (isTod) colors.primary else colors.onSurface
                                        )
                                        if (hasEntry) {
                                            Box(
                                                Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSel) colors.onPrimary else colors.primary)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}
