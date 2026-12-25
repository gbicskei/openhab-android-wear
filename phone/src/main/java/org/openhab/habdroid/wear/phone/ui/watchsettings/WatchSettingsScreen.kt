package org.openhab.habdroid.wear.phone.ui.watchsettings

import org.openhab.habdroid.wear.shared.SupportedLanguages
import org.openhab.habdroid.wear.phone.util.asString
import org.openhab.habdroid.wear.phone.R
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import org.openhab.habdroid.wear.phone.ui.settings.AssistantSetupSection
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchSettingsScreen(
    onBack: () -> Unit,
    viewModel: WatchSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val watchDisconnected by viewModel.watchDisconnected.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Track which sub-screen is showing (null = overview)
    var currentSection by remember { mutableStateOf<SettingsSection?>(null) }

    // Auto-navigate back if watch disconnects
    LaunchedEffect(watchDisconnected) {
        if (watchDisconnected) {
            Toast.makeText(context, context.getString(R.string.ws_disconnected), Toast.LENGTH_SHORT).show()
            onBack()
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val title = stringResource(when (currentSection) {
        SettingsSection.VOICE -> R.string.ws_voice
        SettingsSection.NOTIFICATIONS -> R.string.ws_notifications
        SettingsSection.MISC -> R.string.ws_misc
        SettingsSection.THEME -> R.string.ws_theme
        SettingsSection.LANGUAGE -> R.string.ws_language
        null -> R.string.home_watch_settings
    })

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.watchConnected) Color(0xFF4CAF50) else Color(0xFFF44336)
                                )
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentSection != null) currentSection = null else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { paddingValues ->
        when (state.loadState) {
            LoadState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(stringResource(R.string.ws_reading), textAlign = TextAlign.Center)
                    }
                }
            }

            LoadState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            state.errorMessage?.asString() ?: stringResource(R.string.ws_load_failed),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { viewModel.loadSettingsFromWatch() }) {
                            Text(stringResource(R.string.retry), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            LoadState.Loaded -> {
                when (currentSection) {
                    null -> SettingsOverview(
                        state = state,
                        onSectionSelected = { currentSection = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                    )
                    SettingsSection.VOICE -> VoiceSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState())
                    )
                    SettingsSection.NOTIFICATIONS -> NotificationSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState())
                    )
                    SettingsSection.MISC -> MiscSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState())
                    )
                    SettingsSection.LANGUAGE -> LanguageSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        onDone = { currentSection = null },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState())
                    )
                    SettingsSection.THEME -> ThemeSettingsContent(
                        state = state,
                        viewModel = viewModel,
                        onDone = { currentSection = null },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

private enum class SettingsSection { VOICE, NOTIFICATIONS, MISC, THEME, LANGUAGE }

@Composable
private fun SettingsOverview(
    state: WatchSettingsUiState,
    onSectionSelected: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(top = 8.dp)) {
        SettingsCategoryCard(
            title = stringResource(R.string.ws_voice),
            subtitle = stringResource(if (state.snapshot.voiceCommandsEnabled) R.string.ws_commands_enabled else R.string.ws_commands_disabled),
            onClick = { onSectionSelected(SettingsSection.VOICE) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCategoryCard(
            title = stringResource(R.string.ws_notifications),
            subtitle = stringResource(
                if (!state.bindingInstalled) R.string.ws_not_available
                else if (state.snapshot.notificationsEnabled) R.string.enabled else R.string.disabled
            ),
            onClick = { onSectionSelected(SettingsSection.NOTIFICATIONS) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCategoryCard(
            title = stringResource(R.string.ws_theme),
            subtitle = stringResource(themeNameRes(state.selectedTheme)),
            onClick = { onSectionSelected(SettingsSection.THEME) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCategoryCard(
            title = stringResource(R.string.ws_language),
            subtitle = stringResource(R.string.ws_language_subtitle),
            onClick = { onSectionSelected(SettingsSection.LANGUAGE) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCategoryCard(
            title = stringResource(R.string.ws_misc),
            subtitle = stringResource(if (state.snapshot.debugMode) R.string.ws_debug_on else R.string.ws_debug_off).let {
                if (state.backupEnabled) stringResource(R.string.ws_misc_backup_on, it) else it
            },
            onClick = { onSectionSelected(SettingsSection.MISC) }
        )
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VoiceSettingsContent(
    state: WatchSettingsUiState,
    viewModel: WatchSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val snapshot = state.snapshot
    val googleTtsAvailable = state.googleTtsAvailable
    val hasSpeaker = state.watchHasSpeaker

    Column(modifier = modifier) {
        Spacer(modifier = Modifier.height(8.dp))

        SettingSwitch(
            label = stringResource(R.string.ws_voice_commands),
            checked = snapshot.voiceCommandsEnabled,
            onCheckedChange = viewModel::setVoiceCommandsEnabled
        )
        if (hasSpeaker) {
            SettingSwitch(
                label = stringResource(R.string.ws_read_aloud),
                checked = snapshot.readAloudEnabled,
                onCheckedChange = viewModel::setReadAloudEnabled
            )
            SettingSwitch(
                label = stringResource(R.string.label_google_tts),
                checked = snapshot.useServerTts,
                enabled = snapshot.readAloudEnabled && googleTtsAvailable,
                onCheckedChange = viewModel::setUseServerTts
            )
            if (snapshot.useServerTts && googleTtsAvailable) {
                Spacer(modifier = Modifier.height(8.dp))
                VoicePickerDropdown(
                    selectedVoice = snapshot.serverTtsVoice,
                    voices = state.availableVoices,
                    loading = state.voicesLoading,
                    onVoiceSelected = viewModel::selectVoice
                )
            }
            if (!snapshot.useServerTts) {
                SettingSlider(
                    label = stringResource(R.string.ws_speech_rate),
                    value = snapshot.speechRate,
                    onValueChange = viewModel::setTtsSpeechRate,
                    valueRange = 0.5f..2.0f,
                    valueLabel = stringResource(R.string.ws_multiplier, snapshot.speechRate)
                )
                SettingSlider(
                    label = stringResource(R.string.ws_pitch),
                    value = snapshot.pitch,
                    onValueChange = viewModel::setTtsPitch,
                    valueRange = 0.5f..2.0f,
                    valueLabel = stringResource(R.string.ws_multiplier, snapshot.pitch)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { viewModel.testVoice() },
                enabled = !state.testPlaying && snapshot.readAloudEnabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (state.testPlaying) R.string.ws_playing else R.string.ws_test_voice), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.ws_no_speaker_voice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun NotificationSettingsContent(
    state: WatchSettingsUiState,
    viewModel: WatchSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val snapshot = state.snapshot
    val hasSpeaker = state.watchHasSpeaker

    Column(modifier = modifier) {
        Spacer(modifier = Modifier.height(8.dp))

        if (!state.bindingInstalled) {
            Text(
                stringResource(R.string.ws_notifications_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            SettingSwitch(
                label = stringResource(R.string.enabled),
                checked = snapshot.notificationsEnabled,
                onCheckedChange = viewModel::setNotificationsEnabled
            )
            if (hasSpeaker) {
                SettingSwitch(
                    label = stringResource(R.string.ws_read_aloud),
                    checked = snapshot.notificationReadAloudEnabled,
                    enabled = snapshot.notificationsEnabled,
                    onCheckedChange = viewModel::setNotificationReadAloud
                )
                SettingSwitch(
                    label = stringResource(R.string.ws_alert_sound),
                    checked = snapshot.chimeEnabled,
                    enabled = snapshot.notificationsEnabled && snapshot.notificationReadAloudEnabled,
                    onCheckedChange = viewModel::setChimeEnabled
                )
                PriorityDropdown(
                    label = stringResource(R.string.ws_read_priority),
                    selected = snapshot.minReadAloudPriority,
                    enabled = snapshot.notificationsEnabled && snapshot.notificationReadAloudEnabled,
                    onSelected = viewModel::setMinReadAloudPriority
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.ws_no_speaker_audio),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun MiscSettingsContent(
    state: WatchSettingsUiState,
    viewModel: WatchSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val snapshot = state.snapshot

    Column(modifier = modifier) {
        Spacer(modifier = Modifier.height(8.dp))

        SettingSwitch(
            label = stringResource(R.string.ws_debug_mode),
            checked = snapshot.debugMode,
            onCheckedChange = viewModel::setDebugMode
        )

        Spacer(modifier = Modifier.height(16.dp))

        SettingSwitch(
            label = stringResource(R.string.ws_server_backup),
            checked = state.backupEnabled,
            onCheckedChange = viewModel::setBackupEnabled
        )

        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = { viewModel.restoreFromBackup() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.ws_restore_backup))
        }
        Spacer(modifier = Modifier.height(24.dp))
        AssistantSetupSection()
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun ThemeSettingsContent(
    state: WatchSettingsUiState,
    viewModel: WatchSettingsViewModel,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themes = listOf("AMBER", "BLUE", "GREEN", "PURPLE", "RED")
    val colors = mapOf(
        "AMBER" to Color(0xFFFFB950),
        "BLUE" to Color(0xFFA8C8FF),
        "GREEN" to Color(0xFF8AD88E),
        "PURPLE" to Color(0xFFD4BBFF),
        "RED" to Color(0xFFFFB4AB)
    )

    Column(modifier = modifier.padding(top = 8.dp)) {
        themes.forEach { theme ->
            val isSelected = theme == state.selectedTheme
            ElevatedCard(
                onClick = {
                    viewModel.setTheme(theme)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                elevation = CardDefaults.elevatedCardElevation(
                    defaultElevation = if (isSelected) 4.dp else 1.dp
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        drawCircle(color = colors[theme] ?: Color.Gray)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(themeNameRes(theme)),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (isSelected) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "✓",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    enabled: Boolean = true
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                modifier = Modifier.weight(1f),
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
            Text(
                valueLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriorityDropdown(
    label: String,
    selected: String,
    enabled: Boolean,
    onSelected: (String) -> Unit
) {
    val options = listOf("low", "normal", "high")
    val displayLabels = mapOf(
        "low" to stringResource(R.string.priority_low),
        "normal" to stringResource(R.string.priority_normal),
        "high" to stringResource(R.string.priority_high)
    )
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { if (enabled) expanded = it }
        ) {
            OutlinedTextField(
                value = displayLabels[selected] ?: stringResource(R.string.priority_normal),
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                modifier = Modifier
                    .widthIn(min = 140.dp)
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                singleLine = true
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(displayLabels[option] ?: option) },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoicePickerDropdown(
    selectedVoice: String,
    voices: List<String>,
    loading: Boolean,
    onVoiceSelected: (String) -> Unit
) {
    if (loading) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.ws_loading_voices), style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    if (voices.isEmpty()) {
        Text(
            stringResource(R.string.ws_no_voices),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    var expanded by remember { mutableStateOf(false) }
    val displayLabel = selectedVoice.ifBlank { stringResource(R.string.ws_select_voice) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = displayLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.ws_voice_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            voices.forEach { voice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            voice,
                            fontWeight = if (voice == selectedVoice) androidx.compose.ui.text.font.FontWeight.Bold else null,
                            color = if (voice == selectedVoice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingIcon = if (voice == selectedVoice) {
                        { androidx.compose.material3.Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.primary
                        ) }
                    } else null,
                    onClick = {
                        onVoiceSelected(voice)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Names of the tile themes. The theme keys are also sent to the watch, so only the shown name is translated. */
private fun themeNameRes(theme: String): Int = when (theme.uppercase()) {
    "BLUE" -> R.string.theme_blue
    "GREEN" -> R.string.theme_green
    "PURPLE" -> R.string.theme_purple
    "RED" -> R.string.theme_red
    else -> R.string.theme_amber
}

/** The language of both apps: "System default" first, then every supported language in its own name. */
@Composable
private fun LanguageSettingsContent(
    state: WatchSettingsUiState,
    viewModel: WatchSettingsViewModel,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val choices = remember { listOf("") + SupportedLanguages.TAGS }
    Column(modifier = modifier.padding(top = 8.dp)) {
        choices.forEach { tag ->
            val isSelected = tag == state.appLanguage
            ElevatedCard(
                onClick = {
                    viewModel.selectLanguage(tag)
                    onDone()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                elevation = CardDefaults.elevatedCardElevation(
                    defaultElevation = if (isSelected) 4.dp else 1.dp
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (tag.isEmpty()) stringResource(R.string.ws_language_system) else SupportedLanguages.displayName(tag),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSelected) {
                        Text(
                            text = "\u2713",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
