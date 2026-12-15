package com.willykez.nexusforge.ui.screens

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.foundation.BorderStroke
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.background
import com.willykez.nexusforge.ui.components.SlashCommand
import com.willykez.nexusforge.ui.components.SLASH_COMMANDS
import com.willykez.nexusforge.data.AgentMode
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.data.ProjectSource
import com.willykez.nexusforge.data.SettingsStore
import com.willykez.nexusforge.ui.components.AssistantGroup
import com.willykez.nexusforge.ui.components.AssistantTurn
import com.willykez.nexusforge.ui.components.UserBubble
import com.willykez.nexusforge.ui.components.UserTurn
import com.willykez.nexusforge.ui.components.groupTurns
import com.willykez.nexusforge.ui.components.ChatInputBar
import com.willykez.nexusforge.ui.components.MentionPopup
import com.willykez.nexusforge.ui.components.ProviderBadge
import com.willykez.nexusforge.viewmodel.AppUiState
import kotlinx.coroutines.launch

private data class HeroSuggestion(val icon: ImageVector, val title: String, val subtitle: String, val prompt: String)

private val HERO_SUGGESTIONS = listOf(
    HeroSuggestion(Icons.Default.Search, "Explain the codebase", "Map structure & flow", "/explain"),
    HeroSuggestion(Icons.Default.BugReport, "Review & find bugs", "Ranked by impact", "/review"),
    HeroSuggestion(Icons.Default.AutoAwesome, "Add a feature", "Planned, then built", "Plan this feature first, then implement it end to end: "),
    HeroSuggestion(Icons.Default.Edit, "Write tests", "Match your tooling", "/tests")
)

private data class QuickChip(val label: String, val prompt: String)

private val QUICK_CHIPS = listOf(
    QuickChip("🔎 Review", SLASH_COMMANDS[0].prompt),
    QuickChip("🐞 Fix a bug", SLASH_COMMANDS[1].prompt),
    QuickChip("🧪 Tests", SLASH_COMMANDS[2].prompt),
    QuickChip("📖 README", SLASH_COMMANDS[5].prompt),
    QuickChip("🧹 Refactor", SLASH_COMMANDS[4].prompt)
)

/** Where an active "@" mention starts and what's been typed after it, or null if none is active. */
private data class MentionState(val atIndex: Int, val query: String)

private fun findActiveMention(value: TextFieldValue): MentionState? {
    val cursor = value.selection.end
    if (cursor <= 0) return null
    val upto = value.text.substring(0, cursor)
    val at = upto.lastIndexOf('@')
    if (at < 0) return null
    if (at > 0 && !upto[at - 1].isWhitespace()) return null
    val query = upto.substring(at + 1)
    if (query.contains(' ') || query.contains('\n')) return null
    return MentionState(at, query)
}

@Composable
fun ChatScreen(
    state: AppUiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onAnswerQuestion: (String) -> Unit = {},
    onEditResend: (String, String) -> Unit = { _, _ -> },
    onOpenProjectPicker: () -> Unit,
    onOpenProviderPicker: () -> Unit,
    onOpenFileTree: () -> Unit,
    onContinue: () -> Unit = {},
    onUndo: (String) -> Unit = {},
    onSetMode: (AgentMode) -> Unit = {},
    onSetThinking: (String) -> Unit = {},
    onShareChat: () -> Unit = {},
    onAttachImages: (List<android.net.Uri>) -> Unit = {},
    onRemovePendingImage: (String) -> Unit = {},
    onAttachFiles: (List<android.net.Uri>) -> Unit = {},
    onRemovePendingFile: (String) -> Unit = {}
) {
    var showAttachSheet by remember { mutableStateOf(false) }
    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> onAttachFiles(uris) }
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(com.willykez.nexusforge.attachments.ImageRules.MAX_IMAGES)
    ) { uris -> onAttachImages(uris) }
    if (showAttachSheet) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            AttachOption(androidx.compose.material.icons.Icons.Default.AddPhotoAlternate, "Photos", "Pictures the model can look at") {
                showAttachSheet = false
                imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            AttachOption(androidx.compose.material.icons.Icons.Default.AttachFile, "Files & ZIP", "Code, XML, Gradle, text — or a .zip opened as a project") {
                showAttachSheet = false
                filePicker.launch(arrayOf("*/*"))
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
        }
    }
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // One "turn" = a user message, or ALL consecutive assistant rounds merged into one reply.
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    val turns = remember(state.messages) { groupTurns(state.messages) }
    val pendingAssistant = state.isAgentRunning && turns.lastOrNull() is UserTurn
    val bottomIndex = turns.size + if (pendingAssistant) 1 else 0 // index of the 1dp spacer at the end

    // Follow the stream only while the user hasn't scrolled away from the bottom.
    var follow by remember { mutableStateOf(true) }
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> { follow = false }
                is DragInteraction.Stop, is DragInteraction.Cancel -> { if (!listState.canScrollForward) follow = true }
                else -> Unit
            }
        }
    }
    LaunchedEffect(atBottom) { if (atBottom) follow = true }

    // Changes whenever the newest message grows: more text, or more code streamed into a file card.
    val tailSignature = state.messages.lastOrNull()?.let { m ->
        m.text.length + m.reasoning.length + m.toolChips.sumOf { (it.content?.length ?: 0) + (it.detail?.length ?: 0) + it.status.ordinal + 1 }
    } ?: 0
    LaunchedEffect(state.messages.size, tailSignature, state.isAgentRunning, pendingAssistant) {
        if (state.messages.isEmpty()) return@LaunchedEffect
        if (state.messages.last().role == "user") follow = true // sending always jumps to the bottom
        if (follow) listState.scrollToItem(bottomIndex)
    }

    // Like Claude: when the keyboard opens (or the input grows to several lines) the list area gets shorter.
    // If the reader was at the bottom, slide the content up so the newest message stays right above the input.
    val latestBottomIndex by rememberUpdatedState(bottomIndex)
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.viewportSize.height }
            .drop(1)
            .collect {
                if (follow && latestBottomIndex > 0) {
                    listState.scrollToItem(latestBottomIndex)
                    listState.scrollBy(1_000_000f)
                }
            }
    }

    // Opening a saved chat (or switching to another) lands on the NEWEST reply, not the top of the conversation.
    // Item heights aren't known until they're laid out, so settle in a few passes: jump to the end, then push
    // past whatever the first estimate missed.
    LaunchedEffect(state.sessionId) {
        follow = true
        if (turns.isEmpty()) return@LaunchedEffect
        repeat(4) {
            listState.scrollToItem(bottomIndex)
            listState.scrollBy(1_000_000f)
            delay(70)
        }
    }

    val mention = remember(draft.text, draft.selection) { findActiveMention(draft) }
    val mentionResults = remember(mention, state.projectFilePaths) {
        if (mention == null) emptyList()
        else state.projectFilePaths.filter { it.contains(mention.query, ignoreCase = true) }.take(8)
    }

    fun pickMention(path: String) {
        val m = mention ?: return
        val newText = draft.text.substring(0, m.atIndex) + "@" + path + " " + draft.text.substring(draft.selection.end)
        val newCursor = m.atIndex + path.length + 2
        draft = TextFieldValue(newText, TextRange(newCursor))
    }

    Column(Modifier.fillMaxSize()) {
        if (state.messages.isEmpty()) {
            EmptyChatHint(modifier = Modifier.weight(1f), projectName = state.activeProject?.name, modelLabel = state.activeProviderProfile?.model, onSuggestionSelected = { p -> val t = SLASH_COMMANDS.firstOrNull { it.command == p }?.prompt ?: p; draft = TextFieldValue(t, TextRange(t.length)) })
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // Spacing lives on the items (top padding), not in the arrangement: an arrangement gap would also
                    // sit in front of the end anchor and leave ~35dp of dead space under the newest message.
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.Top
                ) {
                    items(turns, key = { it.key }) { turn ->
                      Box(Modifier.padding(top = if (turn.key == turns.first().key) 0.dp else 20.dp)) {
                        when (turn) {
                            is UserTurn -> UserBubble(
                                turn.message.text,
                                attachments = turn.message.attachments, files = turn.message.files,
                                onEdit = if (state.isAgentRunning) null else ({ editing = turn.message.id to turn.message.text }),
                                showEditButton = turn.key == turns.lastOrNull { it is UserTurn }?.key
                            )
                            is AssistantGroup -> {
                                val isLastTurn = turn.key == turns.last().key
                                AssistantTurn(
                                    messages = turn.messages,
                                    isActive = isLastTurn && state.isAgentRunning,
                                    canRetry = isLastTurn && !state.isAgentRunning,
                                    onRetry = onRetry,
                                    onAnswer = onAnswerQuestion,
                                    runInfo = state.runInfos[turn.messages.first().id],
                                    onUndo = { onUndo(turn.messages.first().id) },
                                    canContinue = isLastTurn && !state.isAgentRunning,
                                    onContinue = onContinue,
                                    progressText = if (state.agentFilesTouched > 0) "step ${state.agentStep} · ${state.agentFilesTouched} file${if (state.agentFilesTouched == 1) "" else "s"}" else "step ${state.agentStep}"
                                )
                            }
                        }
                      }
                    }
                    if (pendingAssistant) {
                        item(key = "pending") {
                            Box(Modifier.padding(top = 20.dp)) {
                                AssistantTurn(messages = emptyList(), isActive = true, canRetry = false, onRetry = onRetry, onAnswer = onAnswerQuestion)
                            }
                        }
                    }
                    item(key = "bottom") { Spacer(Modifier.height(1.dp)) }
                }

                // A plain `if`, not AnimatedVisibility: inside a Box that is itself inside a Column,
                // AnimatedVisibility resolves to the Column-scoped overload and fails to compile.
                if (!atBottom && !follow) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable {
                                follow = true
                                scope.launch { listState.animateScrollToItem(bottomIndex) }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Jump to latest", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        val profile = state.activeProviderProfile
        val providerLabel = profile?.let { SettingsStore.providerLabel(it.baseUrl) } ?: "No provider"
        val isReady = profile != null && (profile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(profile.baseUrl))

        val slash = remember(draft.text) {
            if (draft.text.startsWith("/") && !draft.text.contains(' ')) SLASH_COMMANDS.filter { it.command.startsWith(draft.text, ignoreCase = true) } else emptyList()
        }
        if (mention != null) {
            MentionPopup(query = mention.query, results = mentionResults, onPick = ::pickMention)
        } else if (slash.isNotEmpty()) {
            SlashRow(slash) { cmd -> draft = TextFieldValue(cmd.prompt, TextRange(cmd.prompt.length)) }
        } else if (state.messages.isEmpty() && !state.isAgentRunning) {
            QuickChipsRow(onPick = { draft = TextFieldValue(it, TextRange(it.length)) })
        }

        ChatInputBar(
            value = draft,
            onValueChange = { draft = it },
            onSend = { onSend(draft.text); draft = TextFieldValue("") },
            onStop = onStop,
            isRunning = state.isAgentRunning,
            mode = state.settings?.agentMode ?: AgentMode.AUTO,
            onMode = onSetMode,
            thinking = state.settings?.thinkingLevel ?: "auto",
            onThinking = onSetThinking,
            modelLabel = profile?.model ?: "Add a model",
            modelReady = isReady,
            onPickModel = onOpenProviderPicker,
            contextTokens = state.contextTokens,
            onAttach = { showAttachSheet = true },
            hasAttachments = state.pendingImages.isNotEmpty() || state.pendingFiles.isNotEmpty(),
            onMention = {
                val t = draft.text
                val ins = if (t.isEmpty() || t.last().isWhitespace()) "@" else " @"
                draft = TextFieldValue(t + ins, TextRange((t + ins).length))
            },
            topStrip = {
                if (state.pendingImages.isNotEmpty()) com.willykez.nexusforge.ui.components.PendingImageStrip(state.pendingImages, onRemovePendingImage)
                com.willykez.nexusforge.ui.components.PendingFileStrip(state.pendingFiles, onRemovePendingFile)
                Row(Modifier.padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProjectChip(
                        name = state.activeProject?.name ?: "Pick a project",
                        isAttached = state.activeProject?.source is ProjectSource.AttachedFolder,
                        onClick = onOpenProjectPicker
                    )
                    IconButton(onClick = onOpenFileTree, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.AccountTree, contentDescription = "Project files", modifier = Modifier.size(18.dp))
                    }
                }
            }
        )
    }

    editing?.let { (id, original) ->
        var draft by remember(id) { mutableStateOf(original) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit & resend") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Everything after this message is removed from the chat. Files already written stay as they are.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = draft.isNotBlank(), onClick = { editing = null; onEditResend(id, draft) }) { Text("Resend") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SlashRow(commands: List<SlashCommand>, onPick: (SlashCommand) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (c in commands) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.clickable { onPick(c) }
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(c.command, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(c.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun QuickChipsRow(onPick: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (chip in QUICK_CHIPS) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.clickable { onPick(chip.prompt) }
            ) {
                Text(
                    chip.label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ProjectChip(name: String, isAttached: Boolean, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                if (isAttached) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
            Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, contentDescription = "Switch project", modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun EmptyChatHint(modifier: Modifier = Modifier, projectName: String?, modelLabel: String?, onSuggestionSelected: (String) -> Unit) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        com.willykez.nexusforge.ui.components.NexusMark(size = 60.dp)
        Text("What are we building?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 14.dp))
        Text(
            buildString {
                append(projectName ?: "No project selected")
                if (!modelLabel.isNullOrBlank()) append("  ·  ").append(modelLabel)
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        Text(
            "Ask in plain language, type @ to point at a file, or / for ready-made prompts.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(bottom = 18.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(HERO_SUGGESTIONS) { suggestion ->
                HeroCard(suggestion) { onSuggestionSelected(suggestion.prompt) }
            }
        }
    }
}

@Composable
private fun HeroCard(suggestion: HeroSuggestion, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp)) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(suggestion.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            Text(
                suggestion.title, style = MaterialTheme.typography.bodyMedium,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                suggestion.subtitle, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}


@Composable
private fun AttachOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp).testTag("attach-option-$title"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
