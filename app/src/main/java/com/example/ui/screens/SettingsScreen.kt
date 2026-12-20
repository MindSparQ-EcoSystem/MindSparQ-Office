package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.auth.UserProfileState
import com.example.core.brand.BrandConfig
import com.example.core.model.AiPrivacyMode
import com.example.core.model.AppPreferences
import com.example.core.model.ReaderThemeMode
import com.example.core.model.ThemePreference
import com.example.engine.ai.AiProviderHubState
import com.example.engine.ai.AiProviderType
import com.example.engine.ai.KeyValidationStatus
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDate

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    userProfile: UserProfileState,
    aiProviderHub: AiProviderHubState,
    indexedDocCount: Int,
    cacheSizeKb: Int,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onSelectAiProvider: (AiProviderType) -> Unit,
    onSelectAiModel: (AiProviderType, String) -> Unit,
    onValidateGeminiKey: (String) -> Unit,
    onClearGeminiKey: () -> Unit,
    onValidateOpenRouterKey: (String) -> Unit,
    onClearOpenRouterKey: () -> Unit,
    onToggleOpenRouterFreeOnly: (Boolean) -> Unit,
    onToggleAutoDailyUpdate: (Boolean) -> Unit,
    onRefreshModelsNow: () -> Unit,
    onOpenAboutSupport: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onSelectReaderTheme: (ReaderThemeMode) -> Unit,
    onSelectAiPrivacy: (AiPrivacyMode) -> Unit,
    onToggleHighThinkingDefault: (Boolean) -> Unit,
    onClearRenderCache: () -> Unit,
    onClearAiHistory: () -> Unit,
    biometricLockEnabled: Boolean = false,
    onToggleBiometricLock: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var geminiKeyDraft by remember { mutableStateOf("") }
    var showGeminiKey by remember { mutableStateOf(false) }
    var openRouterKeyDraft by remember { mutableStateOf("") }
    var showOpenRouterKey by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Account · API Providers · Local-First Architecture",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. User Profile & Direct Google Sign-In Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_user_profile_card"),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (userProfile.isSignedIn) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (!userProfile.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = userProfile.photoUrl,
                                    contentDescription = "User profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = userProfile.initials,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = userProfile.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (userProfile.isSignedIn) {
                                        Icon(
                                            imageVector = Icons.Filled.VerifiedUser,
                                            contentDescription = "Google verified",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = userProfile.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (userProfile.isSignedIn) {
                                        "Google Authenticated · UID ${userProfile.uid.take(8)}…"
                                    } else {
                                        "Sign in with Google for verified identity (Local-first docs stay private)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (!userProfile.errorMessage.isNullOrBlank()) {
                            Text(
                                text = userProfile.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (userProfile.isSignedIn) {
                                OutlinedButton(
                                    onClick = onSignOutGoogle,
                                    enabled = !userProfile.isLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_google_signout_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Sign Out from Google")
                                }
                            } else {
                                Button(
                                    onClick = onSignInGoogle,
                                    enabled = !userProfile.isLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_google_signin_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    if (userProfile.isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Signing in with Google…")
                                    } else {
                                        Text("Sign in with Google")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. AI Providers, Encrypted API Key Vault & Everyday Model Updates
            item {
                SettingsCard(title = "AI Providers, API Keys & Daily Updates") {
                    Text(
                        text = "Active AI Engine",
                        style = MaterialTheme.typography.labelLarge
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AiProviderType.entries) { provider ->
                            val available = when (provider) {
                                AiProviderType.FIREBASE_AI_LOGIC -> true
                                AiProviderType.GEMINI_API -> aiProviderHub.hasGeminiKey
                                AiProviderType.OPENROUTER_API -> aiProviderHub.hasOpenRouterKey
                            }
                            FilterChip(
                                selected = aiProviderHub.activeProvider == provider,
                                onClick = { if (available) onSelectAiProvider(provider) },
                                enabled = available,
                                label = { Text(provider.badge) },
                                modifier = Modifier.testTag("setting_provider_${provider.name.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Google Gemini API Key + Validation + Latest Models
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Google Gemini API Key", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StatusPill(
                            text = aiProviderHub.geminiStatus.label,
                            containerColor = when (aiProviderHub.geminiStatus) {
                                KeyValidationStatus.VALID -> MaterialTheme.colorScheme.secondaryContainer
                                KeyValidationStatus.INVALID -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = when (aiProviderHub.geminiStatus) {
                                KeyValidationStatus.VALID -> MaterialTheme.colorScheme.onSecondaryContainer
                                KeyValidationStatus.INVALID -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Text(
                        text = aiProviderHub.geminiStatusDetail +
                            if (aiProviderHub.hasGeminiKey) " (${aiProviderHub.geminiKeyMasked})" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = geminiKeyDraft,
                        onValueChange = { geminiKeyDraft = it },
                        label = { Text("Paste Gemini API Key (AIza…)") },
                        singleLine = true,
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_gemini_key_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onValidateGeminiKey(geminiKeyDraft)
                                geminiKeyDraft = ""
                            },
                            enabled = geminiKeyDraft.trim().length >= 16 &&
                                aiProviderHub.geminiStatus != KeyValidationStatus.VALIDATING,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_validate_gemini_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Validate & Load", maxLines = 1)
                        }
                        if (aiProviderHub.hasGeminiKey) {
                            OutlinedButton(onClick = onClearGeminiKey, shape = RoundedCornerShape(12.dp)) {
                                Text("Remove")
                            }
                        }
                    }

                    if (aiProviderHub.hasGeminiKey && aiProviderHub.geminiModels.isNotEmpty()) {
                        Text("Latest Gemini Models (tap to select):", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(aiProviderHub.geminiModels.take(12), key = { it.id }) { model ->
                                FilterChip(
                                    selected = aiProviderHub.activeProvider == AiProviderType.GEMINI_API &&
                                        aiProviderHub.activeModelId == model.id,
                                    onClick = { onSelectAiModel(AiProviderType.GEMINI_API, model.id) },
                                    label = { Text(model.displayName, maxLines = 1) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // OpenRouter API Key + Validation + Latest Free Open-Source Models
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("OpenRouter API Key", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StatusPill(
                            text = aiProviderHub.openRouterStatus.label,
                            containerColor = when (aiProviderHub.openRouterStatus) {
                                KeyValidationStatus.VALID -> MaterialTheme.colorScheme.secondaryContainer
                                KeyValidationStatus.INVALID -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = when (aiProviderHub.openRouterStatus) {
                                KeyValidationStatus.VALID -> MaterialTheme.colorScheme.onSecondaryContainer
                                KeyValidationStatus.INVALID -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Text(
                        text = aiProviderHub.openRouterStatusDetail +
                            if (aiProviderHub.hasOpenRouterKey) " (${aiProviderHub.openRouterKeyMasked})" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = openRouterKeyDraft,
                        onValueChange = { openRouterKeyDraft = it },
                        label = { Text("Paste OpenRouter Key (sk-or-v1-…)") },
                        singleLine = true,
                        visualTransformation = if (showOpenRouterKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showOpenRouterKey = !showOpenRouterKey }) {
                                Icon(
                                    imageVector = if (showOpenRouterKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle OpenRouter key visibility"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_openrouter_key_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onValidateOpenRouterKey(openRouterKeyDraft)
                                openRouterKeyDraft = ""
                            },
                            enabled = openRouterKeyDraft.trim().length >= 16 &&
                                aiProviderHub.openRouterStatus != KeyValidationStatus.VALIDATING,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_validate_openrouter_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Validate & Load Free OSS", maxLines = 1)
                        }
                        if (aiProviderHub.hasOpenRouterKey) {
                            OutlinedButton(onClick = onClearOpenRouterKey, shape = RoundedCornerShape(12.dp)) {
                                Text("Remove")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Free Open-Source Models Only", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = aiProviderHub.openRouterFreeOnly,
                            onCheckedChange = onToggleOpenRouterFreeOnly
                        )
                    }

                    if (aiProviderHub.visibleOpenRouterModels.isNotEmpty()) {
                        Text(
                            text = if (aiProviderHub.hasOpenRouterKey) {
                                "Select Latest OpenRouter Model:"
                            } else {
                                "Latest Free Open-Source Models (validate key to activate):"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(aiProviderHub.visibleOpenRouterModels.take(15), key = { it.id }) { model ->
                                FilterChip(
                                    selected = aiProviderHub.activeProvider == AiProviderType.OPENROUTER_API &&
                                        aiProviderHub.activeModelId == model.id,
                                    enabled = aiProviderHub.hasOpenRouterKey,
                                    onClick = { onSelectAiModel(AiProviderType.OPENROUTER_API, model.id) },
                                    label = {
                                        Text(
                                            text = if (model.isFree) "${model.displayName} (Free)" else model.displayName,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Everyday Auto-Update Control across all APIs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Auto-Update Models (All APIs)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (aiProviderHub.lastCatalogSyncMs > 0L) {
                                    "Last synced: ${formatShortDate(aiProviderHub.lastCatalogSyncMs)}"
                                } else {
                                    "Auto-refreshes Gemini & OpenRouter catalogs every 24h"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = aiProviderHub.autoDailyUpdateEnabled,
                            onCheckedChange = onToggleAutoDailyUpdate
                        )
                    }
                    FilledTonalButton(
                        onClick = onRefreshModelsNow,
                        enabled = !aiProviderHub.isSyncingCatalogs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_refresh_models_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (aiProviderHub.isSyncingCatalogs) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Syncing Latest Models…")
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sync All APIs Now")
                        }
                    }
                }
            }

            // 3. MindSparQ Brand, Support & Dual-Channel Updates Card
            item {
                val brand = BrandConfig.current
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_about_support_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = onOpenAboutSupport)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_mindsparq_icon_1797680838372),
                            contentDescription = brand.organizationName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = brand.organizationName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "About Us · Channels · Voluntary Support · Dual-Channel Updates",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open About & Support",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Appearance & Reader Defaults
            item {
                SettingsCard(title = stringResource(R.string.settings_appearance)) {
                    Text("App Theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = preferences.themePreference == pref,
                                onClick = { onSelectTheme(pref) },
                                label = { Text(pref.label) },
                                modifier = Modifier.testTag("setting_theme_${pref.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.settings_reader_defaults), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.readerThemeMode == mode,
                                onClick = { onSelectReaderTheme(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }

            // 5. Local-First AI Privacy Controls
            item {
                SettingsCard(title = stringResource(R.string.settings_privacy_ai)) {
                    AiPrivacyMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAiPrivacy(mode) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.aiPrivacyMode == mode,
                                onClick = { onSelectAiPrivacy(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default to Deep Thinking", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Start AI Office sessions with Deep Thinking enabled",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.highThinkingDefault,
                            onCheckedChange = onToggleHighThinkingDefault
                        )
                    }
                }
            }

            // 6. Storage & Cache Management
            item {
                SettingsCard(title = "Local Storage & Cache") {
                    Text(
                        text = "$indexedDocCount document(s) indexed in Room SQLite · Render cache: ${cacheSizeKb} KB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric App Lock", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Require Fingerprint, Face, or Device PIN on app launch",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = biometricLockEnabled,
                            onCheckedChange = onToggleBiometricLock,
                            modifier = Modifier.testTag("settings_biometric_lock_switch")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onClearRenderCache,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_cache_button")
                        ) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                        OutlinedButton(
                            onClick = onClearAiHistory,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Clear AI History")
                        }
                    }
                }
            }

            // 7. Complete Phase 1–3 Active Engine Matrix
            item {
                SettingsCard(title = stringResource(R.string.settings_engines)) {
                    EngineRow("PDF Suite (PDFBox-Android)", "Lossless Vector Markup · Split/Merge · Password Unlock · Text Extract", "Active", true)
                    EngineRow("Rich Word & Notes Engine", "DOCX / DOC / ODT / RTF / MD · Formatting Toolbar · Tables · Images", "Active", true)
                    EngineRow("Enterprise Sheets & SAV", "XLSX / XLS / CSV / ODS / SAV · 35+ Formulas · Live Bar Charts", "Active", true)
                    EngineRow("Slides & Presenter Engine", "PPTX / PPT / ODP · 16:9 Canvas · Themes · Embedded Images · PPTX Save", "Active", true)
                    EngineRow("AI Multi-Provider Copilot", "Firebase Gemini 4 · SSE Streaming · Safe Diff Preview & Rollback", "Active", true)
                    EngineRow("Enterprise Security", "SQLCipher AES-256 DB · Fail-Closed Keystore · Biometric App Lock", "Active", true)
                }
            }

            // 8. Official Brand Footer
            item {
                Text(
                    text = BrandConfig.current.footerNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun EngineRow(
    layer: String,
    tech: String,
    badge: String,
    active: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(layer, style = MaterialTheme.typography.titleSmall)
            Text(tech, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StatusPill(
            text = badge,
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
