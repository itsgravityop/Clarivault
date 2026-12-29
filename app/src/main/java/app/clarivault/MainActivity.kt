package app.clarivault

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.clarivault.data.AppTab
import app.clarivault.data.CalmTheme
import app.clarivault.ui.MainViewModel
import app.clarivault.ui.ai.AiScreen
import app.clarivault.ui.journal.JournalScreen
import app.clarivault.ui.lock.PinLockScreen
import app.clarivault.ui.notes.NotesScreen
import app.clarivault.ui.settings.SettingsScreen
import app.clarivault.ui.tasks.TasksScreen
import app.clarivault.ui.theme.ClarivaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClarivaultRoot(activity = this)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClarivaultRoot(
    activity: ComponentActivity,
    vm: MainViewModel = viewModel()
) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as ClarivaultApp }
    var crashLog by remember { mutableStateOf(app.readAndClearCrashLog()) }
    val isImeVisible = WindowInsets.isImeVisible

    val isDark = when (state.settings.theme) {
        CalmTheme.NIGHT_INK -> true
        CalmTheme.SYSTEM -> isSystemInDarkTheme()
        else -> false
    }

    LaunchedEffect(isDark) {
        val style = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            kotlinx.coroutines.delay(2400L)
            vm.clearStatusMessage()
        }
    }

    ClarivaultTheme(calmTheme = state.settings.theme) {
        if (crashLog != null) {
            CrashLogScreen(
                log = crashLog!!,
                onDismiss = {
                    app.clearCrashLog()
                    crashLog = null
                }
            )
            return@ClarivaultTheme
        }

        if (state.isLocked) {
            PinLockScreen(onUnlock = { pin -> vm.tryUnlock(pin) })
            return@ClarivaultTheme
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    if (!isImeVisible) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            AppTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    AppTab.TASKS -> Icons.Outlined.CheckBox
                                    AppTab.JOURNAL -> Icons.Outlined.CalendarMonth
                                    AppTab.NOTES -> Icons.Outlined.Book
                                    AppTab.AI -> Icons.Outlined.AutoAwesome
                                    AppTab.SETTINGS -> Icons.Outlined.Settings
                                }
                                NavigationBarItem(
                                    selected = state.tab == tab,
                                    onClick = { vm.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    when (state.tab) {
                        AppTab.TASKS -> TasksScreen(
                            tasks = state.tasks,
                            today = state.today,
                            taskView = state.taskView,
                            swipeRightToDelete = state.settings.swipeRightToDelete,
                            longPressToDelete = state.settings.longPressToDelete,
                            onSwitchView = vm::setTaskView,
                            onToggleTask = vm::toggleTaskDone,
                            onAddTask = vm::addTask,
                            onUpdateTask = vm::updateTask,
                            onDeleteTask = vm::deleteTask
                        )
                        AppTab.JOURNAL -> JournalScreen(
                            today = state.today,
                            selectedDate = state.selectedJournalDate,
                            files = state.files,
                            isEditMode = state.journalEditMode,
                            fontSizeSp = state.settings.fontSizeSp,
                            lineHeightMult = state.settings.lineHeightMultiplier,
                            onSelectDate = vm::selectJournalDate,
                            onStartJournaling = vm::startJournalingForSelectedDate,
                            onToggleMode = vm::toggleJournalMode,
                            onSelectMood = vm::setJournalMood,
                            onUpdateBody = vm::updateJournalBody,
                            onCheckboxToggle = vm::toggleCheckboxInReadMode
                        )
                        AppTab.NOTES -> NotesScreen(
                            files = state.files,
                            trashFiles = state.trashFiles,
                            activeNotePath = state.activeNotePath,
                            isNewNoteDraft = state.isNewNoteDraft,
                            draftNoteTitle = state.draftNoteTitle,
                            draftNoteBody = state.draftNoteBody,
                            draftNoteTags = state.draftNoteTags,
                            isEditMode = state.noteEditMode,
                            folderFilter = state.notesFolderFilter,
                            tagFilter = state.notesTagFilter,
                            searchQuery = state.notesSearchQuery,
                            swipeRightToDelete = state.settings.swipeRightToDelete,
                            longPressToDelete = state.settings.longPressToDelete,
                            fontSizeSp = state.settings.fontSizeSp,
                            lineHeightMult = state.settings.lineHeightMultiplier,
                            onSetFolderFilter = vm::setNotesFolderFilter,
                            onSetTagFilter = vm::setNotesTagFilter,
                            onSetSearchQuery = vm::setNotesSearchQuery,
                            onOpenNote = { path -> vm.openNote(path, editMode = false) },
                            onCloseNote = vm::closeActiveNote,
                            onToggleMode = vm::toggleNoteMode,
                            onCreateNote = vm::createNewNote,
                            onUpdateDraftNote = vm::updateDraftNote,
                            onUpdateNoteTitleAndBody = vm::updateActiveNoteTitleAndBody,
                            onDeleteNote = vm::deleteNote,
                            onRestoreNote = vm::restoreNote,
                            onPermanentlyDeleteNote = vm::permanentlyDeleteNote,
                            onEmptyRecycleBin = vm::emptyRecycleBin,
                            onUpdateNoteBody = vm::updateActiveNoteBody,
                            onCheckboxToggle = vm::toggleCheckboxInReadMode,
                            onAddTagToActiveNote = vm::addTagToActiveNote,
                            onRenameTagGlobally = vm::renameTagGlobally,
                            onDeleteTagGlobally = vm::deleteTagGlobally
                        )
                        AppTab.AI -> AiScreen(
                            modelName = state.settings.modelDisplayName,
                            isLoaded = state.aiLoaded,
                            isLoading = state.aiLoading,
                            isGenerating = state.aiGenerating,
                            useVaultContext = state.aiUseVaultContext,
                            saveMode = state.settings.aiSaveMode,
                            messages = state.aiMessages,
                            onToggleModel = vm::toggleAiModelLoaded,
                            onClearChat = vm::clearAiChat,
                            onToggleContext = vm::toggleAiVaultContext,
                            onOpenSettings = { vm.selectTab(AppTab.SETTINGS) },
                            onSend = vm::sendAiMessage,
                            onConfirmAction = vm::confirmProposedAction,
                            onDismissAction = vm::dismissProposedAction,
                            onUndoAction = vm::undoProposedAction,
                            onOpenSavedPath = { rel ->
                                if (rel.startsWith("Daily/")) {
                                    vm.selectJournalDate(rel.removePrefix("Daily/").removeSuffix(".md"))
                                    vm.selectTab(AppTab.JOURNAL)
                                } else {
                                    vm.openNote(rel, editMode = false)
                                    vm.selectTab(AppTab.NOTES)
                                }
                            }
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            settings = state.settings,
                            defaultVaultPath = vm.defaultVaultPath,
                            onSetTheme = vm::setTheme,
                            onSetAiSaveMode = vm::setAiSaveMode,
                            onSetFontSize = vm::setFontSize,
                            onSetLineHeight = vm::setLineHeight,
                            onSetUseMmap = vm::setUseMmap,
                            onSetModelKeepAliveMinutes = vm::setModelKeepAliveMinutes,
                            onSetUserNickname = vm::setUserNickname,
                            onSetAiChatSystemPrompt = vm::setAiChatSystemPrompt,
                            onSetAiWriteSystemPrompt = vm::setAiWriteSystemPrompt,
                            onSetAiTemplateSystemPrompt = vm::setAiTemplateSystemPrompt,
                            onSetSwipeRightToDelete = vm::setSwipeRightToDelete,
                            onSetLongPressToDelete = vm::setLongPressToDelete,
                            onLinkVaultFolder = vm::linkVaultFolder,
                            onSelectModel = vm::selectModelUri,
                            onEnablePin = vm::enablePin,
                            onDisablePin = vm::disablePin,
                            onLockNow = vm::lockNow
                        )
                    }
                }
            }

            // Top status toast banner so bottom chat composer is never blocked
            androidx.compose.animation.AnimatedVisibility(
                visible = state.statusMessage != null,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it },
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 10.dp, start = 16.dp, end = 16.dp)
            ) {
                val msg = state.statusMessage.orEmpty()
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    shadowElevation = 6.dp,
                    onClick = vm::clearStatusMessage
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CrashLogScreen(log: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .padding(top = 28.dp)
    ) {
        Text("Previous Crash Log (Offline)", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Copy this report if you'd like to debug the issue.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = log,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(log)) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Copy log")
            }
            Button(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("Continue to App")
            }
        }
    }
}
