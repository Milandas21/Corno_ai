package com.example.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.GoogleAuthClient
import com.example.data.model.Conversation
import com.example.data.model.OpenAiModelPreset
import com.example.data.model.SyncStatus
import com.example.data.model.UiState
import com.example.speech.DictationEngine
import com.example.speech.ReadAloudEngine
import com.example.ui.components.ChatComposerBar
import com.example.ui.components.ChatMessageStream
import com.example.ui.components.EditorialWelcomeCanvas
import com.example.ui.components.HistorySidebarContent
import com.example.ui.components.ImageLightboxDialog
import kotlinx.coroutines.launch

@Composable
fun ConversationWorkspaceScreen(
    viewModel: ChatViewModel,
    userDisplayName: String?,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val composerState by viewModel.composerState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()

    // Voice-to-Text & Read-Aloud Engines scoped cleanly to this authenticated screen
    val dictationEngine = remember(context) {
        DictationEngine(
            appContext = context.applicationContext,
            onCommitTranscript = { spoken -> viewModel.appendVoiceTranscript(spoken) }
        )
    }
    val readAloudEngine = remember(context) { ReadAloudEngine(context.applicationContext) }
    val dictationState by dictationEngine.state.collectAsStateWithLifecycle()
    val speakingMessageId by readAloudEngine.activeMessageId.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose {
            dictationEngine.release()
            readAloudEngine.release()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.autoReadEvents.collect { (messageId, text) ->
            readAloudEngine.speak(messageId, text)
        }
    }

    LaunchedEffect(dictationState.statusError) {
        val msg = dictationState.statusError
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            dictationEngine.clearError()
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachPhotoUri(context, uri)
        }
    }

    // Runtime RECORD_AUDIO permission for SpeechRecognizer
    val micRationale = stringResource(R.string.voice_permission_rationale)
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            readAloudEngine.stop()
            dictationEngine.startListening()
        } else {
            scope.launch { snackbarHostState.showSnackbar(micRationale) }
        }
    }

    val triggerVoiceDictation = {
        if (dictationState.listening) {
            dictationEngine.stopListening()
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                readAloudEngine.stop()
                dictationEngine.startListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val launchPhotoPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    var renamingConversation by remember { mutableStateOf<Conversation?>(null) }
    var deletingConversation by remember { mutableStateOf<Conversation?>(null) }
    var lightboxImageBase64 by remember { mutableStateOf<String?>(null) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val copiedLabel = stringResource(R.string.message_copied)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        val sidebarContent: @Composable (Boolean) -> Unit = { closeDrawerOnAction ->
            HistorySidebarContent(
                conversationsState = conversationsState,
                activeConversationId = activeConversationId,
                searchQuery = composerState.searchQuery,
                preferences = preferences,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onNewConversation = {
                    readAloudEngine.stop()
                    viewModel.startNewConversation()
                    if (closeDrawerOnAction) scope.launch { drawerState.close() }
                },
                onSelectConversation = { conv ->
                    readAloudEngine.stop()
                    viewModel.selectConversation(conv)
                    if (closeDrawerOnAction) scope.launch { drawerState.close() }
                },
                onRequestRename = { conv -> renamingConversation = conv },
                onTogglePin = viewModel::togglePin,
                onRequestDelete = { conv -> deletingConversation = conv },
                onToggleAutoRead = viewModel::setAutoReadResponses,
                onSelectTheme = viewModel::setThemePreference,
                onSignOut = {
                    readAloudEngine.stop()
                    dictationEngine.stopListening()
                    GoogleAuthClient.signOut(credentialManager, scope)
                },
                modifier = Modifier.width(308.dp)
            )
        }

        val workspaceBody: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    WorkspaceTopBar(
                        showMenuButton = !isExpandedLayout,
                        selectedModel = preferences.selectedModel,
                        syncStatus = syncStatus,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onSelectModel = viewModel::selectModelPreset,
                        onNewChat = {
                            readAloudEngine.stop()
                            viewModel.startNewConversation()
                        }
                    )
                },
                bottomBar = {
                    ChatComposerBar(
                        composerState = composerState,
                        dictationState = dictationState,
                        onInputChange = viewModel::updateInputText,
                        onAttachPhoto = launchPhotoPicker,
                        onRemoveAttachment = viewModel::clearPendingAttachment,
                        onToggleImageMode = viewModel::toggleImageGenerationMode,
                        onToggleVoiceDictation = triggerVoiceDictation,
                        onSend = { viewModel.sendMessage() },
                        onStop = viewModel::stopGeneration
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // API Key notice banner if key is still placeholder
                    AnimatedVisibility(visible = !composerState.isApiKeyConfigured) {
                        NoticeBanner(
                            text = stringResource(R.string.error_missing_openai_key),
                            isError = false,
                            onDismiss = null
                        )
                    }

                    // Transient error / offline notice banner
                    AnimatedVisibility(
                        visible = composerState.errorMessage != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        NoticeBanner(
                            text = composerState.errorMessage.orEmpty(),
                            isError = true,
                            onDismiss = viewModel::dismissError
                        )
                    }

                    // Main Chat Stream or Editorial Welcome Canvas
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (val msgState = messagesState) {
                            is UiState.Loading -> {
                                EditorialWelcomeCanvas(
                                    onStarterPrompt = { prompt -> viewModel.sendMessage(overridePrompt = prompt) },
                                    onStarterAttachPhoto = launchPhotoPicker,
                                    onStarterCreateImage = { prompt ->
                                        viewModel.sendMessage(overridePrompt = prompt, forceImageMode = true)
                                    },
                                    onStarterVoice = triggerVoiceDictation
                                )
                            }

                            is UiState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = msgState.message,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            is UiState.Success -> {
                                val hasContent = msgState.data.isNotEmpty() ||
                                    composerState.isStreaming ||
                                    composerState.isGeneratingImage
                                if (!hasContent) {
                                    EditorialWelcomeCanvas(
                                        onStarterPrompt = { prompt -> viewModel.sendMessage(overridePrompt = prompt) },
                                        onStarterAttachPhoto = launchPhotoPicker,
                                        onStarterCreateImage = { prompt ->
                                            viewModel.sendMessage(overridePrompt = prompt, forceImageMode = true)
                                        },
                                        onStarterVoice = triggerVoiceDictation
                                    )
                                } else {
                                    ChatMessageStream(
                                        messages = msgState.data,
                                        isStreaming = composerState.isStreaming,
                                        streamingText = composerState.streamingText,
                                        streamingModelId = composerState.streamingModelId,
                                        isGeneratingImage = composerState.isGeneratingImage,
                                        speakingMessageId = speakingMessageId,
                                        onToggleReadAloud = { id, text ->
                                            readAloudEngine.toggleSpeak(id, text)
                                        },
                                        onOpenImageLightbox = { b64 -> lightboxImageBase64 = b64 },
                                        onCopiedFeedback = {
                                            scope.launch { snackbarHostState.showSnackbar(copiedLabel) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isExpandedLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
                sidebarContent(false)
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    workspaceBody()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        sidebarContent(true)
                    }
                }
            ) {
                workspaceBody()
            }
        }
    }

    // Rename Conversation Dialog
    renamingConversation?.let { target ->
        var editedTitle by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingConversation = null },
            title = { Text(stringResource(R.string.dialog_rename_title)) },
            text = {
                OutlinedTextField(
                    value = editedTitle,
                    onValueChange = { editedTitle = it.take(150) },
                    label = { Text(stringResource(R.string.dialog_rename_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameConversation(target.id, editedTitle)
                        renamingConversation = null
                    },
                    enabled = editedTitle.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingConversation = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Delete Confirmation Dialog
    deletingConversation?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingConversation = null },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteConversation(target.id)
                        deletingConversation = null
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingConversation = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Full-screen Image Lightbox
    lightboxImageBase64?.let { b64 ->
        ImageLightboxDialog(
            imageBase64 = b64,
            onDismiss = { lightboxImageBase64 = null }
        )
    }
}

@Composable
private fun WorkspaceTopBar(
    showMenuButton: Boolean,
    selectedModel: OpenAiModelPreset,
    syncStatus: SyncStatus,
    onOpenDrawer: () -> Unit,
    onSelectModel: (OpenAiModelPreset) -> Unit,
    onNewChat: () -> Unit
) {
    var modelMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (showMenuButton) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_drawer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = stringResource(R.string.nav_open_drawer),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                // Switchable OpenAI Model Selector Pill
                Box {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { modelMenuExpanded = true }
                            .testTag("model_selector_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = selectedModel.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = modelMenuExpanded,
                        onDismissRequest = { modelMenuExpanded = false }
                    ) {
                        OpenAiModelPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = preset.displayName,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = preset.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                trailingIcon = if (preset == selectedModel) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else null,
                                onClick = {
                                    modelMenuExpanded = false
                                    onSelectModel(preset)
                                }
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SyncStatusPill(syncStatus = syncStatus)

                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("top_new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.nav_new_chat),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun SyncStatusPill(syncStatus: SyncStatus) {
    val (icon, labelRes, containerColor, contentColor) = when (syncStatus) {
        SyncStatus.SYNCED -> Quad(
            Icons.Rounded.CloudDone,
            R.string.sync_status_synced,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        SyncStatus.SYNCING -> Quad(
            Icons.Rounded.CloudSync,
            R.string.sync_status_syncing,
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        SyncStatus.OFFLINE_CACHED -> Quad(
            Icons.Rounded.CloudOff,
            R.string.sync_status_offline,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        modifier = Modifier.testTag("sync_status_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun NoticeBanner(
    text: String,
    isError: Boolean,
    onDismiss: (() -> Unit)?
) {
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer

    Surface(
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.error_dismiss),
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
