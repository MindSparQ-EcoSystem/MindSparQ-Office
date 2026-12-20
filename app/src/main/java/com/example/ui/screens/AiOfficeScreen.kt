package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.model.AiInteraction
import com.example.core.model.AiPrivacyMode
import com.example.engine.ai.AiDocumentDiffPreview
import com.example.engine.ai.AiProviderHubState
import com.example.engine.ai.AiProviderType
import com.example.engine.ai.DiffChangeType
import com.example.ui.AiChatMessage
import com.example.ui.AiGenerationState
import com.example.ui.AiOfficeState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDate
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.DeepThinkRose
import com.example.ui.theme.PdfCrimson
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiOfficeScreen(
    state: AiOfficeState,
    providerHub: AiProviderHubState,
    privacyMode: AiPrivacyMode,
    history: List<AiInteraction>,
    onToggleHighThinking: () -> Unit,
    onSelectProvider: (AiProviderType) -> Unit,
    onSelectModel: (AiProviderType, String) -> Unit,
    onRefreshModelsNow: () -> Unit,
    onSendPrompt: (prompt: String, modeLabel: String) -> Unit,
    onStartRecording: () -> Unit,
    onStopAndTranscribe: () -> Unit,
    onCancelRecording: () -> Unit,
    onPickAudioFile: () -> Unit,
    onClearAttachedDoc: () -> Unit,
    onExportResponseToPdf: (title: String, body: String) -> Unit,
    onClearChat: () -> Unit,
    onShowMessage: (String) -> Unit,
    onApproveAiEdit: () -> Unit = {},
    onRejectAiEdit: () -> Unit = {},
    onRollbackAiEdit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var promptInput by remember { mutableStateOf("") }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartRecording()
        else onShowMessage("Microphone permission is required for live voice transcription.")
    }

    LaunchedEffect(state.messages.size, state.generationState) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Clean Top Header + Model Switcher Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ai_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(CircleShape)
                                .clickable { showModelSheet = true }
                                .testTag("ai_model_selector_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${providerHub.activeProvider.badge} · ${providerHub.activeModelDisplayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Filled.ExpandMore,
                                    contentDescription = "Switch AI model",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                Row {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.testTag("ai_history_button")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = "AI history")
                    }
                    if (state.messages.isNotEmpty()) {
                        IconButton(
                            onClick = onClearChat,
                            modifier = Modifier.testTag("ai_clear_chat_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear conversation")
                        }
                    }
                }
            }

            // 2. Local-Only Privacy Banner
            if (privacyMode == AiPrivacyMode.LOCAL_ONLY) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = stringResource(R.string.ai_local_only_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // 3. Attached Document Context Pill + Rollback Action
            if (state.attachedDocName != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val versionTag = if (state.aiEditVersionNumber > 0) " · v${state.aiEditVersionNumber}" else ""
                        Text(
                            text = "Context: ${state.attachedDocName}$versionTag",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.canRollbackAiEdit) {
                            TextButton(
                                onClick = onRollbackAiEdit,
                                modifier = Modifier.testTag("ai_rollback_edit_button")
                            ) {
                                Text("Rollback")
                            }
                        }
                        IconButton(onClick = onClearAttachedDoc) {
                            Icon(Icons.Filled.Close, contentDescription = "Detach document")
                        }
                    }
                }
            }

            // 3b. AI Document Edit Diff Preview & Explicit Approval Card (AI-002)
            state.pendingEditPreview?.let { preview ->
                AiEditDiffPreviewCard(
                    preview = preview,
                    onApprove = onApproveAiEdit,
                    onReject = onRejectAiEdit
                )
            }

            // 4. Quick Workflow Prompt Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val quickPrompts = buildList {
                    if (state.attachedDocName != null) {
                        add(
                            Triple(
                                "AI Auto-Edit (Diff)",
                                "Structured Edit",
                                "Improve grammar, clarity, and structure of the attached document. Reply ONLY with valid JSON matching: {\"version\":1,\"summary\":\"...\",\"operations\":[{\"type\":\"replace_paragraph\",\"paragraphIndex\":0,\"newText\":\"...\",\"reason\":\"...\"}]}"
                            )
                        )
                    }
                    add(Triple("EN ↔ नेपाली", "Translate", "Translate this formal update into crisp Nepali Devanagari (नेपाली) and provide an English summary:\n"))
                    add(Triple("Excel Formula", "Spreadsheet", "Write an Excel formula using XLOOKUP / SUMIFS and explain each argument step-by-step for: "))
                    add(Triple("APA 7 Thesis", "Academic", "Create an APA 7 structured research outline with citation format examples for topic: "))
                    add(Triple("Meeting Minutes", "Writer", "Draft professional meeting minutes with action items, owners, and deadlines based on: "))
                    add(Triple("Slide Outline", "Slides", "Generate a 6-slide executive presentation outline with concise speaker notes for: "))
                }
                items(quickPrompts) { (label, _, template) ->
                    SuggestionChip(
                        onClick = { promptInput = template },
                        label = { Text(label) }
                    )
                }
            }

            // 5. Chat Messages Area (fills remaining vertical space cleanly)
            if (state.messages.isEmpty() && state.generationState is AiGenerationState.Idle) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = AiIndigo,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "Ready for Documents, Formulas & Voice",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Switch between Built-in Gemini 4, your Custom Gemini API key, or OpenRouter Free Open-Source models anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        AiMessageBubble(
                            message = msg,
                            onCopy = {
                                clipboard.setText(AnnotatedString(msg.text))
                                onShowMessage("Copied to clipboard")
                            },
                            onExportPdf = {
                                onExportResponseToPdf("MindSparQ AI Output", msg.text)
                            }
                        )
                    }

                    when (val gen = state.generationState) {
                        is AiGenerationState.Loading -> {
                            item(key = "ai_loading") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(gen.statusLabel, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        is AiGenerationState.Streaming -> {
                            item(key = "ai_streaming") {
                                AiMessageBubble(
                                    message = AiChatMessage(
                                        id = "streaming",
                                        isUser = false,
                                        text = gen.partialText,
                                        badge = if (gen.isHighThinking) "Deep Thinking…" else "Streaming…",
                                        isHighThinking = gen.isHighThinking
                                    ),
                                    onCopy = {},
                                    onExportPdf = null
                                )
                            }
                        }
                        is AiGenerationState.Error -> {
                            item(key = "ai_error") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = gen.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                        AiGenerationState.Idle -> Unit
                    }
                }
            }

            // 6. REDESIGNED COMPOSER SYSTEM — Zero Overlap Between Deep Thinking & Audio Recording!
            AnimatedContent(
                targetState = state.isRecording,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "composer_mode_transition"
            ) { recording ->
                if (recording) {
                    DedicatedAudioRecordingPanel(
                        recordingSeconds = state.recordingSeconds,
                        onCancel = onCancelRecording,
                        onFinishAndTranscribe = onStopAndTranscribe
                    )
                } else {
                    NormalAiComposerPanel(
                        promptInput = promptInput,
                        onPromptChange = { promptInput = it },
                        useHighThinking = state.useHighThinking,
                        isBusy = state.generationState is AiGenerationState.Loading ||
                            state.generationState is AiGenerationState.Streaming,
                        onToggleHighThinking = onToggleHighThinking,
                        onPickAudioFile = onPickAudioFile,
                        onRecordMicClick = {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) onStartRecording()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onSend = {
                            if (promptInput.isNotBlank()) {
                                onSendPrompt(promptInput, "Assistant")
                                promptInput = ""
                            }
                        }
                    )
                }
            }
        }

        // Model & Provider Quick Selector Bottom Sheet
        if (showModelSheet) {
            ModalBottomSheet(onDismissRequest = { showModelSheet = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(480.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Select AI Engine & Model", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Configure custom API keys in Settings → AI Providers & Keys",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onRefreshModelsNow) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh live models")
                        }
                    }

                    // Provider Tabs
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AiProviderType.entries) { p ->
                            val enabled = when (p) {
                                AiProviderType.FIREBASE_AI_LOGIC -> true
                                AiProviderType.GEMINI_API -> providerHub.hasGeminiKey
                                AiProviderType.OPENROUTER_API -> providerHub.hasOpenRouterKey
                            }
                            FilterChip(
                                selected = providerHub.activeProvider == p,
                                onClick = {
                                    if (enabled) onSelectProvider(p)
                                    else onShowMessage("Enter & validate your ${p.label} key in Settings first.")
                                },
                                label = { Text(p.badge) }
                            )
                        }
                    }

                    HorizontalDivider()

                    val modelsToShow = when (providerHub.activeProvider) {
                        AiProviderType.FIREBASE_AI_LOGIC -> emptyList()
                        AiProviderType.GEMINI_API -> providerHub.geminiModels
                        AiProviderType.OPENROUTER_API -> providerHub.visibleOpenRouterModels
                    }

                    if (providerHub.activeProvider == AiProviderType.FIREBASE_AI_LOGIC) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Built-In Gemini 4 Cloud AI Active", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Automatically switches between Gemini 4 Hydrogen (Fast), Gemini 4 Carbon (Deep Thinking), and Gemini 3.5 Flash-Lite fallback with Firebase App Check.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(modelsToShow, key = { it.id }) { m ->
                                val selected = providerHub.activeModelId == m.id
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectModel(providerHub.activeProvider, m.id)
                                            showModelSheet = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = m.displayName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (m.isFree) {
                                                    StatusPill(
                                                        text = "FREE OSS",
                                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                }
                                            }
                                            Text(
                                                text = m.id,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (selected) {
                                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Saved History Bottom Sheet
        if (showHistorySheet) {
            ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Saved AI Office History", style = MaterialTheme.typography.titleMedium)
                    if (history.isEmpty()) {
                        Text(
                            text = "No AI interactions saved locally yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(history, key = { it.id }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${item.mode}${if (item.usedHighThinking) " · Deep Think" else ""}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = formatShortDate(item.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = item.prompt,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.response,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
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
}

/**
 * Independent Normal Composer Component:
 * Vertically separates the Deep Thinking pill + Audio Action Buttons (Row 1) from the Text Input + Send (Row 2).
 * Uses `weight()` constraints and `48.dp` touch targets so controls NEVER overlap or clip on small screens.
 */
@Composable
private fun NormalAiComposerPanel(
    promptInput: String,
    onPromptChange: (String) -> Unit,
    useHighThinking: Boolean,
    isBusy: Boolean,
    onToggleHighThinking: () -> Unit,
    onPickAudioFile: () -> Unit,
    onRecordMicClick: () -> Unit,
    onSend: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (useHighThinking) DeepThinkRose.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Independent Deep Thinking Control + Audio Controls (Zero overlap!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = useHighThinking,
                    onClick = onToggleHighThinking,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Psychology,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (useHighThinking) "Deep Thinking: ON" else "Deep Thinking",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DeepThinkRose.copy(alpha = 0.14f),
                        selectedLabelColor = DeepThinkRose,
                        selectedLeadingIconColor = DeepThinkRose
                    ),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("ai_high_thinking_switch")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onPickAudioFile,
                        modifier = Modifier.testTag("ai_import_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AudioFile,
                            contentDescription = "Transcribe audio file",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRecordMicClick,
                        modifier = Modifier.testTag("ai_record_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.cd_record_audio),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Row 2: Text Input + Circular Send Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = onPromptChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.ai_prompt_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                Button(
                    onClick = onSend,
                    enabled = promptInput.isNotBlank() && !isBusy,
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.cd_send_prompt)
                    )
                }
            }
        }
    }
}

/**
 * Independent Audio Recording Mode Panel:
 * Replaces the normal composer completely during active recording so Deep Thinking NEVER overlaps it.
 */
@Composable
private fun DedicatedAudioRecordingPanel(
    recordingSeconds: Int,
    onCancel: () -> Unit,
    onFinishAndTranscribe: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_alpha"
    )
    val formattedTime = String.format(Locale.US, "%02d:%02d", recordingSeconds / 60, recordingSeconds % 60)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_recording_panel"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.2.dp, PdfCrimson.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(PdfCrimson.copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = "Recording Voice Note",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = PdfCrimson
                    )
                }
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("ai_cancel_record_button")
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onFinishAndTranscribe,
                    colors = ButtonDefaults.buttonColors(containerColor = PdfCrimson),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_stop_record_button")
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Finish & Transcribe", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AiMessageBubble(
    message: AiChatMessage,
    onCopy: () -> Unit,
    onExportPdf: (() -> Unit)?
) {
    val container = if (message.isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val border = if (message.isUser) {
        null
    } else {
        BorderStroke(
            1.dp,
            if (message.isHighThinking) DeepThinkRose.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = container,
        border = border
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (message.isUser) "You" else "MindSparQ AI",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (message.isUser) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.primary
                )
                if (!message.badge.isNullOrBlank()) {
                    StatusPill(
                        text = message.badge,
                        containerColor = if (message.isHighThinking) DeepThinkRose.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (message.isHighThinking) DeepThinkRose
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.isUser) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface
            )
            if (!message.isUser && onExportPdf != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onCopy) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                    TextButton(onClick = onExportPdf) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save as PDF")
                    }
                }
            }
        }
    }
}

@Composable
private fun AiEditDiffPreviewCard(
    preview: AiDocumentDiffPreview,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_edit_diff_preview_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Proposed AI Edit",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "~${preview.modifiedCount}  +${preview.insertedCount}  -${preview.deletedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = preview.plan.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            val changedItems = preview.items.filter { it.changeType != DiffChangeType.UNCHANGED }.take(4)
            changedItems.forEach { item ->
                when (item.changeType) {
                    DiffChangeType.DELETED -> {
                        Text(
                            text = "- ${item.beforeText.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DiffChangeType.INSERTED -> {
                        Text(
                            text = "+ ${item.afterText.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DiffChangeType.MODIFIED -> {
                        Text(
                            text = "- ${item.beforeText.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "+ ${item.afterText.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DiffChangeType.UNCHANGED -> Unit
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_reject_edit_button")
                ) {
                    Text("Reject")
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_approve_edit_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Approve & Apply")
                }
            }
        }
    }
}
