package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.QuranUrlBuilder
import com.example.ui.MainUiState
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.EqualizerPreset
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.StorageMode
import com.example.ui.i18n.ThemeMode

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectEqualizerPreset: (EqualizerPreset) -> Unit,
    onSelectStorageMode: (StorageMode) -> Unit,
    onSafFolderPicked: (Uri) -> Unit,
    onRefreshCatalog: () -> Unit,
    contentBottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val settings = uiState.settings

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            onSafFolderPicked(uri)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = contentBottomPadding + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "settings_header") {
                Text(
                    text = strings.navSettings,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Language Card
            item(key = "settings_language") {
                SettingsSectionCard(
                    title = strings.settingsLanguage,
                    icon = Icons.Filled.Language
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppLanguage.entries.forEachIndexed { idx, lang ->
                            SegmentedButton(
                                selected = settings.language == lang,
                                onClick = { onSelectLanguage(lang) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = AppLanguage.entries.size
                                ),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = MaterialTheme.colorScheme.primary,
                                    activeContentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("lang_option_${lang.code}")
                            ) {
                                Text(lang.displayName, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Theme Card (Light / Night / System)
            item(key = "settings_theme") {
                SettingsSectionCard(
                    title = strings.settingsTheme,
                    icon = Icons.Filled.DarkMode
                ) {
                    val options = listOf(
                        ThemeMode.SYSTEM to strings.themeSystem,
                        ThemeMode.LIGHT to strings.themeLight,
                        ThemeMode.DARK to strings.themeDark
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        options.forEachIndexed { idx, (mode, label) ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onSelectTheme(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = options.size
                                ),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = MaterialTheme.colorScheme.primary,
                                    activeContentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("theme_option_${mode.code}")
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Equalizer Card (Optional — Default: Off)
            item(key = "settings_equalizer") {
                SettingsSectionCard(
                    title = strings.settingsEqualizer,
                    icon = Icons.Filled.GraphicEq
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.equalizerDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val eqOptions = listOf(
                            EqualizerPreset.OFF to strings.eqOff,
                            EqualizerPreset.NORMAL to strings.eqNormal,
                            EqualizerPreset.CLEAR_VOICE to strings.eqClearVoice,
                            EqualizerPreset.WARM_VOICE to strings.eqWarmVoice
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            eqOptions.forEachIndexed { idx, (preset, label) ->
                                SegmentedButton(
                                    selected = settings.equalizerPreset == preset,
                                    onClick = { onSelectEqualizerPreset(preset) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = eqOptions.size
                                    ),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.primary,
                                        activeContentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("eq_option_${preset.code}")
                                ) {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Download Storage Card (Internal vs User Folder via SAF)
            item(key = "settings_storage") {
                SettingsSectionCard(
                    title = strings.settingsStorage,
                    icon = Icons.Outlined.Storage
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Internal storage option
                        StorageOptionRow(
                            title = strings.storageInternal,
                            subtitle = strings.storageInternalDesc,
                            selected = settings.storageMode == StorageMode.INTERNAL,
                            icon = Icons.Filled.PhoneAndroid,
                            onClick = { onSelectStorageMode(StorageMode.INTERNAL) },
                            testTag = "storage_internal_option"
                        )
                        // SAF Custom Folder option
                        StorageOptionRow(
                            title = strings.storageSaf,
                            subtitle = if (!settings.safFolderName.isNullOrBlank()) {
                                "${strings.folderSelected(settings.safFolderName)}\n${strings.folderPerReciterNote}"
                            } else {
                                strings.storageSafDesc
                            },
                            selected = settings.storageMode == StorageMode.SAF,
                            icon = Icons.Filled.FolderOpen,
                            onClick = {
                                if (settings.safTreeUri.isNullOrBlank()) {
                                    folderPickerLauncher.launch(null)
                                } else {
                                    onSelectStorageMode(StorageMode.SAF)
                                }
                            },
                            testTag = "storage_saf_option"
                        )

                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.downloadedSpaceUsed(QuranUrlBuilder.formatBytes(uiState.totalDownloadedBytes)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { folderPickerLauncher.launch(null) },
                                modifier = Modifier.testTag("choose_saf_folder_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.chooseFolder)
                            }
                        }
                    }
                }
            }

            // Offline Cache Card
            item(key = "settings_cache") {
                SettingsSectionCard(
                    title = strings.settingsCache,
                    icon = Icons.Filled.Refresh
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.cachedCountSummary(uiState.reciters.size, uiState.suwar.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(
                            onClick = onRefreshCatalog,
                            enabled = !uiState.isRefreshingCatalog && !uiState.isLoadingCatalog,
                            modifier = Modifier.testTag("refresh_catalog_button")
                        ) {
                            if (uiState.isRefreshingCatalog) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.refreshCatalog)
                        }
                    }
                }
            }

            // About & Data Source
            item(key = "settings_about") {
                SettingsSectionCard(
                    title = strings.aboutTitle,
                    icon = Icons.Outlined.Info
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.aboutDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.audioSourceNote,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun StorageOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
