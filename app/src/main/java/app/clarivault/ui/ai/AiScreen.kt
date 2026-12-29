package app.clarivault.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.clarivault.data.AiMessage
import app.clarivault.data.AiSaveMode
import app.clarivault.data.ProposedActionStatus
import app.clarivault.data.ProposedVaultAction
import app.clarivault.ui.components.MarkdownView

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScreen(
    modelName: String,
    isLoaded: Boolean,
    isLoading: Boolean,
    isGenerating: Boolean,
    useVaultContext: Boolean,
    saveMode: AiSaveMode,
    messages: List<AiMessage>,
    onToggleModel: () -> Unit,
    onClearChat: () -> Unit,
    onToggleContext: () -> Unit,
    onOpenSettings: () -> Unit,
    onSend: (String) -> Unit,
    onConfirmAction: (String) -> Unit,
    onDismissAction: (String) -> Unit,
    onUndoAction: (String) -> Unit,
    onOpenSavedPath: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isImeVisible = WindowInsets.isImeVisible

    LaunchedEffect(messages.size, isImeVisible) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Calm AI header
        Surface(color = colors.surface) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local Companion", style = MaterialTheme.typography.titleLarge)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isLoaded) colors.primary else colors.outline)
                            )
                            Text(
                                text = when {
                                    isLoading -> "Loading GGUF into RAM…"
                                    isLoaded -> "$modelName · Loaded"
                                    else -> "$modelName · Unloaded"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = onClearChat) {
                            Icon(
                                imageVector = Icons.Outlined.AddComment,
                                contentDescription = "New chat",
                                tint = colors.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = onToggleModel, shape = CircleShape) {
                            Text(if (isLoading) "Loading…" else if (isLoaded) "Unload" else "Load")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = if (useVaultContext) colors.primaryContainer else colors.surface,
                        border = BorderStroke(1.dp, if (useVaultContext) colors.primary else colors.outline),
                        modifier = Modifier.clip(CircleShape).clickable(onClick = onToggleContext)
                    ) {
                        Text(
                            text = if (useVaultContext) "Context: Smart vault" else "Context: Off",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (useVaultContext) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier.clip(CircleShape).clickable(onClick = onOpenSettings)
                    ) {
                        Text(
                            text = saveMode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(messages, key = { it.id }) { msg ->
                if (msg.isUser) {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
                            color = colors.primary,
                            modifier = Modifier.widthIn(max = 290.dp)
                        ) {
                            Text(
                                text = msg.text,
                                color = colors.onPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.widthIn(max = 330.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outline)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (msg.text.isEmpty() && isGenerating) {
                                    Text("Thinking offline…", color = colors.onSurfaceVariant)
                                } else {
                                    MarkdownView(markdown = msg.text, fontSizeSp = 14f, lineHeightMult = 1.6f)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    msg.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                        msg.proposedAction?.let { action ->
                            ProposedActionCard(
                                action = action,
                                onSave = { onConfirmAction(msg.id) },
                                onDismiss = { onDismissAction(msg.id) },
                                onUndo = { onUndoAction(msg.id) },
                                onOpen = { onOpenSavedPath(action.relativePath) }
                            )
                        }
                    }
                }
            }
        }

        // Quick prompt chips (hidden while typing to maximize visible space)
        if (!isImeVisible) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                listOf(
                    "Summarize week" to "Summarize this week from my journal",
                    "Suggestions" to "Spot patterns and give improvement suggestions",
                    "Note an idea" to "Note - Add offline search improvements. add a hashtag of project"
                ).forEach { (label, prompt) ->
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier.clip(CircleShape).clickable { onSend(prompt) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Composer
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask offline or say \"Note - …\"") },
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.primary,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = input.isNotBlank() && !isGenerating) {
                        val toSend = input
                        input = ""
                        onSend(toSend)
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposedActionCard(
    action: ProposedVaultAction,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
    onOpen: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = action.relativePath,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline)
                ) {
                    Text(
                        text = if (action.isAppend) "Append" else "New .md",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = action.body.trim(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(10.dp)
                )
            }
            when (action.status) {
                ProposedActionStatus.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSave, modifier = Modifier.weight(1f)) { Text("Save to Vault") }
                    OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
                }
                ProposedActionStatus.SAVED -> Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Saved to vault", color = colors.primary, style = MaterialTheme.typography.labelMedium)
                    Row {
                        TextButton(onClick = onOpen) { Text("Open") }
                        TextButton(onClick = onUndo) { Text("Undo") }
                    }
                }
                ProposedActionStatus.DISMISSED -> Text("Dismissed.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                ProposedActionStatus.REVERTED -> Text("Reverted.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
