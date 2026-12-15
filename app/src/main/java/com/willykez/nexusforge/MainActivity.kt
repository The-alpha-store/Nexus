package com.willykez.nexusforge

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.willykez.nexusforge.ui.components.NexusMark
import com.willykez.nexusforge.ui.theme.SuccessGreen
import android.content.Intent
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import com.willykez.nexusforge.data.AppTab
import com.willykez.nexusforge.data.SettingsStore
import com.willykez.nexusforge.data.ThemeMode
import com.willykez.nexusforge.ui.components.FileTreeBottomSheet
import com.willykez.nexusforge.ui.components.NewProjectSheet
import com.willykez.nexusforge.data.organizer.WizardPhase
import com.willykez.nexusforge.ui.screens.OrganizerActions
import com.willykez.nexusforge.viewmodel.AppUiState
import com.willykez.nexusforge.ui.components.HistorySidebarContent
import com.willykez.nexusforge.ui.components.ProjectPickerSheet
import com.willykez.nexusforge.ui.components.ModelPickerSheet
import com.willykez.nexusforge.ui.components.ProviderEditorSheet
import com.willykez.nexusforge.ui.screens.ChatScreen
import com.willykez.nexusforge.ui.screens.HistoryScreen
import com.willykez.nexusforge.ui.screens.OrganizerScreen
import com.willykez.nexusforge.ui.screens.SettingsScreen
import com.willykez.nexusforge.ui.screens.WorkspaceScreen
import com.willykez.nexusforge.ui.theme.NexusForgeTheme
import com.willykez.nexusforge.viewmodel.AppViewModel
import kotlinx.coroutines.launch

/** Width, in dp, past which we treat the device as wide enough for a side-by-side layout. */
private const val WIDE_LAYOUT_BREAKPOINT_DP = 840

/** Two back-presses within this window on the Chat tab exits the app. */
private const val EXIT_CONFIRM_WINDOW_MS = 2000L

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        viewModel.recheckFullAccess() // picks up the All files access switch right after the user flips it
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // True edge-to-edge: content (and TopAppBar/NavigationBar's own background) draws under
        // the system bars instead of the window auto-resizing around a separate black status-bar
        // strip. This is also what makes Modifier.imePadding() below do real work.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val state by viewModel.state.collectAsState()
            val useDarkTheme = when (state.settings?.themeMode ?: ThemeMode.SYSTEM) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
            NexusForgeTheme(themeMode = state.settings?.themeMode ?: ThemeMode.SYSTEM) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NexusForgeApp(viewModel)
                }
            }
        }
    }
}

/** Opens Android's "All files access" screen for this app. */
private fun openAllFilesAccess(context: android.content.Context) {
    try {
        context.startActivity(com.willykez.nexusforge.data.workspace.FullAccess.settingsIntent(context))
    } catch (e: Exception) {
        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }
}

/** Hands text (the exported chat) to the system share sheet. */
private fun shareText(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
        putExtra(android.content.Intent.EXTRA_SUBJECT, "Nexus chat")
    }
    context.startActivity(android.content.Intent.createChooser(send, "Share chat"))
}

/** Wires what interactive reply elements (tapped choices, submitted forms) can do: send a user message. */
@Composable
private fun NexusForgeApp(viewModel: AppViewModel) {
    val st by viewModel.state.collectAsState()
    val liveState = androidx.compose.runtime.remember(viewModel.componentStore) {
        com.willykez.nexusforge.ui.richcontent.LiveState(viewModel.componentStore)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        com.willykez.nexusforge.ui.markdown.LocalChatActions provides com.willykez.nexusforge.ui.markdown.ChatActions(
            send = { text -> viewModel.sendMessage(text) },
            canSend = !st.isAgentRunning
        ),
        com.willykez.nexusforge.ui.richcontent.LocalLiveState provides liveState
    ) { NexusForgeAppBody(viewModel) }
}

@Composable
private fun NexusForgeAppBody(viewModel: AppViewModel) {
    val shareContext = androidx.compose.ui.platform.LocalContext.current
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val isWide = LocalConfiguration.current.screenWidthDp >= WIDE_LAYOUT_BREAKPOINT_DP
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { message -> if (message.isNotBlank()) snackbarHostState.showSnackbar(message) }
    }

    // Keep the drawer and the ViewModel's notion of "sidebar open" in sync in both directions —
    // a swipe-to-close or scrim tap changes drawerState directly without going through us.
    LaunchedEffect(state.showHistorySidebar) {
        if (state.showHistorySidebar) drawerState.open() else drawerState.close()
    }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == DrawerValue.Closed && state.showHistorySidebar) viewModel.dismissHistorySidebar()
    }

    // Back priority, most-specific first: close the drawer, then leave a non-Chat tab, then
    // require a confirming second press to actually exit from Chat.
    if (drawerState.isOpen) {
        BackHandler { scope.launch { drawerState.close() } }
    } else if (state.currentTab == AppTab.WORKSPACE && state.browseProject != null) {
        // Inside a project folder: back closes the open file first, then the folder.
        BackHandler { viewModel.browseBack() }
    } else if (state.currentTab == AppTab.ORGANIZER && state.wizard.phase in setOf(WizardPhase.INTRO, WizardPhase.STEP, WizardPhase.REVIEW)) {
        // Mid-wizard: back steps backwards (and leaves the wizard from the first screen).
        BackHandler { if (state.wizard.phase == WizardPhase.INTRO) viewModel.closeWizard() else viewModel.wizardBack() }
    } else if (state.currentTab != AppTab.CHAT) {
        BackHandler { viewModel.selectTab(AppTab.CHAT) }
    } else {
        var lastBackPressAt by remember { mutableLongStateOf(0L) }
        val activity = context as? Activity
        BackHandler {
            val now = System.currentTimeMillis()
            if (now - lastBackPressAt < EXIT_CONFIRM_WINDOW_MS) {
                activity?.finish()
            } else {
                lastBackPressAt = now
                scope.launch { snackbarHostState.showSnackbar("Press back again to exit") }
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importZip(uri)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Attached folder"
            viewModel.attachFolderAsProject(uri, name)
        }
    }

    val tabs = listOf(
        AppTab.CHAT to Icons.Default.Chat,
        AppTab.WORKSPACE to Icons.Default.Folder,
        AppTab.ORGANIZER to Icons.Default.MergeType,
        AppTab.HISTORY to Icons.Default.History,
        AppTab.SETTINGS to Icons.Default.Settings
    )

    val activeProfile = state.activeProviderProfile
    val providerStatusLabel = activeProfile?.let { "${it.name} · ${it.model}" } ?: "No provider configured"
    val isProviderReady = activeProfile != null && (activeProfile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(activeProfile.baseUrl))

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            HistorySidebarContent(
                sessions = state.sessionSummaries,
                providerStatusLabel = providerStatusLabel,
                isProviderReady = isProviderReady,
                onNewChat = { viewModel.newChat(); viewModel.selectTab(AppTab.CHAT); scope.launch { drawerState.close() } },
                onOpenSession = { id -> viewModel.loadSession(id); scope.launch { drawerState.close() } },
                onDeleteSession = viewModel::deleteSession,
                onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS); scope.launch { drawerState.close() } },
                activeSessionId = state.sessionId
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.imePadding(), // keeps the chat input bar (and message list) above the keyboard
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    // A slim pill instead of the stock full-width inverse box: short status notes only.
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = 6.dp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                    ) {
                        androidx.compose.material3.Text(
                            data.visuals.message.take(90),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            Modifier.clip(RoundedCornerShape(10.dp)).then(
                                if (state.currentTab == AppTab.CHAT) Modifier.clickable { viewModel.openProjectPicker() } else Modifier
                            ),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NexusMark(size = 28.dp)
                            Column {
                                Text(
                                    if (state.currentTab == AppTab.CHAT) "Nexus Forge" else state.currentTab.label,
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                                )
                                if (state.currentTab == AppTab.CHAT) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            state.activeProject?.name ?: "Pick a project",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                                        )
                                        Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Chat history")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background
                    ),
                    actions = {
                        if (state.currentTab == AppTab.CHAT) {
                            if (state.messages.isNotEmpty()) {
                                IconButton(onClick = {
                                    val markdown = com.willykez.nexusforge.data.ChatExport.toMarkdown(state.messages, state.activeProject?.name)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, markdown)
                                        putExtra(Intent.EXTRA_SUBJECT, "Nexus Forge conversation")
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share conversation"))
                                }) { Icon(Icons.Default.Share, contentDescription = "Share conversation") }
                            }
                            IconButton(onClick = { viewModel.newChat() }) {
                                Icon(Icons.Default.Add, contentDescription = "New chat")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWide) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                            tabs.forEach { (tab, icon) ->
                                NavigationBarItem(
                                    selected = state.currentTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Row(Modifier.padding(padding).fillMaxSize()) {
                if (isWide) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.background) {
                        tabs.forEach { (tab, icon) ->
                            NavigationRailItem(
                                selected = state.currentTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }

                if (isWide && state.currentTab == AppTab.CHAT) {
                    Row(Modifier.fillMaxSize()) {
                        Row(Modifier.weight(0.58f)) {
                            ChatScreen(
                                state = state, onSend = viewModel::sendMessage, onStop = viewModel::stopAgent, onRetry = viewModel::retryLastTurn, onAnswerQuestion = viewModel::answerQuestion, onEditResend = viewModel::editAndResend,
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onOpenProviderPicker = viewModel::openProviderPicker,
                                onOpenFileTree = viewModel::openFileTreeSheet,
                                onContinue = viewModel::continueTurn, onUndo = viewModel::undoRun,
                                onSetMode = viewModel::setAgentMode, onSetThinking = viewModel::setThinkingLevel,
                                onShareChat = { shareText(shareContext, viewModel.exportChatMarkdown()) },
                                onAttachImages = viewModel::attachImages, onRemovePendingImage = viewModel::removePendingImage,
                                onAttachFiles = viewModel::attachFiles, onRemovePendingFile = viewModel::removePendingFile
                            )
                        }
                        Row(Modifier.weight(0.42f)) {
                            WorkspaceHost(state, viewModel, onAttachFolder = { folderPicker.launch(null) }, onImportZip = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) })
                        }
                    }
                } else {
                    Row(Modifier.fillMaxSize()) {
                        when (state.currentTab) {
                            AppTab.CHAT -> ChatScreen(
                                state = state, onSend = viewModel::sendMessage, onStop = viewModel::stopAgent, onRetry = viewModel::retryLastTurn, onAnswerQuestion = viewModel::answerQuestion, onEditResend = viewModel::editAndResend,
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onOpenProviderPicker = viewModel::openProviderPicker,
                                onOpenFileTree = viewModel::openFileTreeSheet,
                                onContinue = viewModel::continueTurn, onUndo = viewModel::undoRun,
                                onSetMode = viewModel::setAgentMode, onSetThinking = viewModel::setThinkingLevel,
                                onShareChat = { shareText(shareContext, viewModel.exportChatMarkdown()) },
                                onAttachImages = viewModel::attachImages, onRemovePendingImage = viewModel::removePendingImage,
                                onAttachFiles = viewModel::attachFiles, onRemovePendingFile = viewModel::removePendingFile
                            )
                            AppTab.WORKSPACE -> WorkspaceHost(state, viewModel, onAttachFolder = { folderPicker.launch(null) }, onImportZip = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) })
                            AppTab.ORGANIZER -> OrganizerHost(state, viewModel)
                            AppTab.HISTORY -> HistoryScreen(
                                sessions = state.sessionSummaries, onOpen = viewModel::loadSession, onDelete = viewModel::deleteSession,
                                activeSessionId = state.sessionId
                            )
                            AppTab.SETTINGS -> SettingsScreen(
                                settings = state.settings,
                                activeProject = state.activeProject,
                                providers = state.providers,
                                activeProviderId = state.activeProviderProfile?.id,
                                activeModelId = state.activeProviderProfile?.model,
                                onSaveCapabilities = viewModel::saveCapabilities,
                                onSaveGeneration = viewModel::saveGenerationParams,
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSelectModel = viewModel::selectModel,
                                onAddProvider = { viewModel.requestAddProvider() },
                                onEditProvider = viewModel::requestEditProvider,
                                onDeleteProvider = viewModel::deleteProvider,
                                onToggleProvider = viewModel::setProviderEnabled,
                                onToggleModel = viewModel::setModelEnabled,
                                onSaveInstructions = viewModel::saveCustomInstructions,
                                fullAccessGranted = state.fullAccessGranted,
                                onRequestFullAccess = { openAllFilesAccess(shareContext) },
                                onSetAgentMode = viewModel::setAgentMode,
                                onSetThinking = viewModel::setThinkingLevel
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showProjectPicker) {
        ProjectPickerSheet(
            projects = state.projects,
            activeProjectId = state.activeProject?.id,
            onSelect = { project -> viewModel.selectProject(project) },
            onCreateSandbox = viewModel::createSandboxProject,
            onAttachFolder = { folderPicker.launch(null) },
            onRename = viewModel::renameProject,
            onDelete = viewModel::deleteProject,
            onDismiss = viewModel::dismissProjectPicker
        )
    }

    if (state.showNewProject) {
        NewProjectSheet(
            onCreate = { name, template -> viewModel.createProjectFromTemplate(name, template) },
            onDismiss = viewModel::dismissNewProject
        )
    }

    if (state.showProviderPicker) {
        ModelPickerSheet(
            providers = state.providers,
            activeProviderId = state.activeProviderProfile?.id,
            activeModelId = state.activeProviderProfile?.model,
            onSelect = viewModel::selectModel,
            onManage = { viewModel.dismissProviderPicker(); viewModel.selectTab(AppTab.SETTINGS) },
            onAddProvider = { viewModel.requestAddProvider() },
            onDismiss = viewModel::dismissProviderPicker
        )
    }

    if (state.showProviderForm) {
        ProviderEditorSheet(
            editing = state.providerFormEditing,
            presetIndex = state.providerFormPreset,
            discovering = state.discoveringModels,
            discovered = state.discoveredModels,
            discoveryError = state.discoveryError,
            latencyMs = state.discoveryLatencyMs,
            onFetchModels = viewModel::fetchModels,
            onSave = viewModel::saveProvider,
            onDismiss = viewModel::dismissProviderForm
        )
    }

    if (state.showFileTreeSheet) {
        FileTreeBottomSheet(
            root = state.fileTree,
            onReadFile = { path -> viewModel.readFileContent(path) },
            onDismiss = viewModel::dismissFileTreeSheet
        )
    }
}


/** Connects the Workspace screen to the view model. */
@Composable
private fun WorkspaceHost(state: AppUiState, viewModel: AppViewModel, onAttachFolder: () -> Unit, onImportZip: () -> Unit) {
    WorkspaceScreen(
        state = state,
        onOpenProject = viewModel::openProjectInWorkspace,
        onCloseProject = viewModel::closeProjectInWorkspace,
        onUseInChat = { project -> viewModel.selectProject(project) },
        onOrganize = { project -> viewModel.selectOrganizerProject(project); viewModel.selectTab(AppTab.ORGANIZER) },
        onNewProject = viewModel::openNewProject,
        onAttachFolder = onAttachFolder,
        onRenameProject = viewModel::renameProject,
        onDeleteProject = viewModel::deleteProject,
        onRefresh = viewModel::refreshBrowse,
        onOpenFile = viewModel::openFile,
        onClosePreview = viewModel::closeFilePreview,
        onRename = viewModel::renameFile,
        onDelete = viewModel::deleteFile,
        onZip = viewModel::zipWorkspace,
        onNavigate = viewModel::setBrowsePath,
        onExport = viewModel::exportProject,
        onImportZip = onImportZip
    )
}

/** Connects the Organizer screen (overview, Cleanup Wizard, import) to the view model. */
@Composable
private fun OrganizerHost(state: AppUiState, viewModel: AppViewModel) {
    OrganizerScreen(
        state = state,
        actions = OrganizerActions(
            selectProject = viewModel::selectOrganizerProject,
            rescan = viewModel::analyzeOrganizerProject,
            aiReview = viewModel::runAiReview,
            startWizard = viewModel::startWizard,
            wizardBegin = viewModel::wizardBegin,
            wizardDecide = viewModel::wizardDecide,
            wizardBack = viewModel::wizardBack,
            wizardToggle = viewModel::wizardToggle,
            closeWizard = viewModel::closeWizard,
            applyWizard = viewModel::applyWizard,
            undo = viewModel::undoCleanup,
            importDump = viewModel::organizeDump,
            viewWorkspace = { project -> viewModel.openProjectInWorkspace(project); viewModel.selectTab(AppTab.WORKSPACE) },
            startReorganize = viewModel::startAiReorganize,
            stopReorganize = viewModel::stopAiReorganize,
            resetReorganize = viewModel::resetAiReorganize,
            answerQuestion = viewModel::answerQuestion,
            detectDump = viewModel::detectDump,
            updateImportPath = viewModel::updateImportPath,
            toggleImport = viewModel::toggleImportFile,
            arrangeImport = viewModel::arrangeImportByPackage,
            clearImport = viewModel::clearImport,
            confirmImport = viewModel::confirmImport
        )
    )
}
