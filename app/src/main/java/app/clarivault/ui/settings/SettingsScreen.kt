package app.clarivault.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.clarivault.ai.LocalAiController
import app.clarivault.data.AiSaveMode
import app.clarivault.data.AppSettings
import app.clarivault.data.CalmTheme
import app.clarivault.ui.lock.PinSetupDialog

@Composable
fun SettingsScreen(
    settings: AppSettings,
    defaultVaultPath: String,
    onSetTheme: (CalmTheme) -> Unit,
    onSetAiSaveMode: (AiSaveMode) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onSetLineHeight: (Float) -> Unit,
    onSetUseMmap: (Boolean) -> Unit,
    onSetModelKeepAliveMinutes: (Int) -> Unit,
    onSetUserNickname: (String) -> Unit,
    onSetAiChatSystemPrompt: (String) -> Unit,
    onSetAiWriteSystemPrompt: (String) -> Unit,
    onSetAiTemplateSystemPrompt: (String) -> Unit,
    onSetSwipeRightToDelete: (Boolean) -> Unit,
    onSetLongPressToDelete: (Boolean) -> Unit,
    onLinkVaultFolder: (Uri) -> Unit,
    onSelectModel: (Uri, String) -> Unit,
    onEnablePin: (String) -> Unit,
    onDisablePin: () -> Unit,
    onLockNow: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showPinSetup by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var nicknameDraft by remember(settings.userNickname) { mutableStateOf(settings.userNickname) }
    var chatPromptDraft by remember(settings.aiChatSystemPrompt) {
        mutableStateOf(settings.aiChatSystemPrompt.ifBlank { LocalAiController.DEFAULT_CHAT_SYSTEM_PROMPT })
    }
    var writePromptDraft by remember(settings.aiWriteSystemPrompt) {
        mutableStateOf(settings.aiWriteSystemPrompt.ifBlank { LocalAiController.DEFAULT_WRITE_SYSTEM_PROMPT })
    }
    var templatePromptDraft by remember(settings.aiTemplateSystemPrompt) {
        mutableStateOf(settings.aiTemplateSystemPrompt.ifBlank { LocalAiController.DEFAULT_TEMPLATE_SYSTEM_PROMPT })
    }

    val vaultPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onLinkVaultFolder(uri)
        }
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val resolvedName = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            val name = resolvedName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Custom GGUF"
            onSelectModel(uri, name)
        }
    }

    val vaultDisplayPath = remember(settings.vaultTreeUri, defaultVaultPath) {
        formatVaultPath(settings.vaultTreeUri, defaultVaultPath)
    }

    val saveNicknameAndDismiss: () -> Unit = {
        onSetUserNickname(nicknameDraft)
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Column {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Nickname, delete gestures, offline AI, vault folder & reading comfort.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Nickname for AI
        SettingsCard(title = "Your Nickname") {
            Text(
                "Let the local AI address you by a nickname instead of a date.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = nicknameDraft,
                    onValueChange = { nicknameDraft = it },
                    singleLine = true,
                    placeholder = { Text("e.g. Alex") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveNicknameAndDismiss() }),
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = saveNicknameAndDismiss) {
                    Text("Save")
                }
            }
        }

        // Delete Gestures (Notes & Tasks)
        SettingsCard(title = "Delete Gestures (Notes & Tasks)") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Swipe right to delete", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Quickly remove a note or task by swiping right",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = settings.swipeRightToDelete, onCheckedChange = onSetSwipeRightToDelete)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Long press to delete", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Show a confirmation popup on long press",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = settings.longPressToDelete, onCheckedChange = onSetLongPressToDelete)
            }
        }

        // 4-Digit PIN Lock
        SettingsCard(title = "4-Digit PIN Lock") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (settings.pinEnabled) "PIN required when opening Clarivault" else "Lock the app with a 4-digit PIN",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = settings.pinEnabled,
                    onCheckedChange = { enable ->
                        if (enable) showPinSetup = true else onDisablePin()
                    }
                )
            }
            if (settings.pinEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showPinSetup = true }, modifier = Modifier.weight(1f)) {
                        Text("Change PIN")
                    }
                    Button(onClick = onLockNow, modifier = Modifier.weight(1f)) {
                        Text("Lock Now")
                    }
                }
            }
        }

        // AI Save Mode
        SettingsCard(title = "When AI saves a note") {
            Text(
                "Choose whether to preview proposed .md edits first or save immediately with Undo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiSaveMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.aiSaveMode == mode,
                        onClick = { onSetAiSaveMode(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
        }

        // Offline GGUF Model
        SettingsCard(title = "Offline GGUF Model (llama.cpp)") {
            Text(
                "Selected: ${settings.modelDisplayName}",
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedButton(
                onClick = { modelPicker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Pick .gguf model file from phone…")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Memory-map weights (useMmap)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = settings.useMmap, onCheckedChange = onSetUseMmap)
            }
            Text(
                "Keep model loaded after leaving AI tab",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                listOf(
                    0 to "On leave",
                    2 to "2 min",
                    5 to "5 min",
                    15 to "15 min",
                    -1 to "Always"
                ).forEach { (minutes, label) ->
                    FilterChip(
                        selected = settings.modelKeepAliveMinutes == minutes,
                        onClick = { onSetModelKeepAliveMinutes(minutes) },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Vault Folder (plain .md folder with visible path!)
        SettingsCard(title = "Vault Folder") {
            Text(
                if (settings.vaultTreeUri != null) "Selected folder path:" else "Using app-private vault folder:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = vaultDisplayPath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            OutlinedButton(
                onClick = { vaultPicker.launch(null) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Choose Vault Folder…")
            }
        }

        // Theme
        SettingsCard(title = "Theme") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalmTheme.entries.take(2).forEach { theme ->
                    FilterChip(
                        selected = settings.theme == theme,
                        onClick = { onSetTheme(theme) },
                        label = { Text(theme.label) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalmTheme.entries.drop(2).forEach { theme ->
                    FilterChip(
                        selected = settings.theme == theme,
                        onClick = { onSetTheme(theme) },
                        label = { Text(theme.label) }
                    )
                }
            }
        }

        // Reading Comfort
        SettingsCard(title = "Reading Comfort") {
            Text("Font size: ${settings.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.bodyMedium)
            Slider(value = settings.fontSizeSp, onValueChange = onSetFontSize, valueRange = 13f..18f)
            Text(
                "Line spacing: ${"%.2f".format(settings.lineHeightMultiplier)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(value = settings.lineHeightMultiplier, onValueChange = onSetLineHeight, valueRange = 1.45f..1.95f)
        }

        // Advanced (collapsible so Settings stays calm)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 2.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Advanced", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Customize AI system prompts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showAdvanced) "Collapse Advanced" else "Expand Advanced",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (showAdvanced) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        "Edit how the local AI behaves. Your nickname, today's date, and vault context are appended automatically.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    PromptEditorBlock(
                        label = "Chat Prompt (normal conversation)",
                        value = chatPromptDraft,
                        onValueChange = { chatPromptDraft = it },
                        onSave = {
                            onSetAiChatSystemPrompt(chatPromptDraft)
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                        onReset = {
                            chatPromptDraft = LocalAiController.DEFAULT_CHAT_SYSTEM_PROMPT
                            onSetAiChatSystemPrompt("")
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    PromptEditorBlock(
                        label = "Note-Saving Prompt (JSON extraction)",
                        value = writePromptDraft,
                        onValueChange = { writePromptDraft = it },
                        onSave = {
                            onSetAiWriteSystemPrompt(writePromptDraft)
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                        onReset = {
                            writePromptDraft = LocalAiController.DEFAULT_WRITE_SYSTEM_PROMPT
                            onSetAiWriteSystemPrompt("")
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    PromptEditorBlock(
                        label = "Template Generation Prompt",
                        value = templatePromptDraft,
                        onValueChange = { templatePromptDraft = it },
                        onSave = {
                            onSetAiTemplateSystemPrompt(templatePromptDraft)
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                        onReset = {
                            templatePromptDraft = LocalAiController.DEFAULT_TEMPLATE_SYSTEM_PROMPT
                            onSetAiTemplateSystemPrompt("")
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showPinSetup) {
        PinSetupDialog(
            onDismiss = { showPinSetup = false },
            onPinConfirmed = { pin ->
                onEnablePin(pin)
                showPinSetup = false
            }
        )
    }
}

private fun formatVaultPath(treeUriString: String?, defaultPath: String): String {
    if (treeUriString.isNullOrBlank()) return defaultPath
    return runCatching {
        val decoded = Uri.decode(treeUriString)
        val afterTree = decoded.substringAfter("/tree/", missingDelimiterValue = decoded)
        when {
            afterTree.startsWith("primary:") -> "/storage/emulated/0/" + afterTree.removePrefix("primary:")
            afterTree.contains(":") -> afterTree.replace(":", "/")
            else -> afterTree
        }
    }.getOrDefault(treeUriString)
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun PromptEditorBlock(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextButton(onClick = onReset) { Text("Reset default") }
            Button(onClick = onSave) { Text("Save") }
        }
    }
}
