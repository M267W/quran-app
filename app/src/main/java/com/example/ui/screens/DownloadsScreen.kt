package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.QuranUrlBuilder
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.ui.MainUiState
import com.example.ui.components.OctagonNumberBadge
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.StorageMode
import com.example.ui.theme.AmiriFontFamily

@Composable
fun DownloadsScreen(
    uiState: MainUiState,
    currentPlayingKey: String?,
    isPlaying: Boolean,
    onPlayDownloaded: (List<DownloadEntity>, String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDeleteReciterDownloads: (Int) -> Unit,
    contentBottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val active = uiState.activeDownloads
    val completedGroups = uiState.completedDownloadsGrouped

    var pendingDeleteItem by remember { mutableStateOf<DownloadEntity?>(null) }
    var pendingDeleteReciter by remember { mutableStateOf<Pair<Int, String>?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (active.isEmpty() && completedGroups.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .padding(horizontal = 32.dp)
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.DownloadForOffline,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = strings.emptyDownloadsTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = strings.emptyDownloadsSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = contentBottomPadding + 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "downloads_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.navDownloads,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        // Storage summary card
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.downloadsLocationSummary(
                                            uiState.internalCompletedCount,
                                            uiState.phoneCompletedCount
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = strings.downloadedSpaceUsed(QuranUrlBuilder.formatBytes(uiState.totalDownloadedBytes)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Active queue
                if (active.isNotEmpty()) {
                    item(key = "active_section_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.activeDownloadsSection} (${active.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val hasRunning = active.any {
                                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                            }
                            TextButton(
                                onClick = { if (hasRunning) onPauseAll() else onResumeAll() },
                                modifier = Modifier.testTag("pause_resume_all_button")
                            ) {
                                Icon(
                                    imageVector = if (hasRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (hasRunning) strings.pauseAll else strings.resumeAll)
                            }
                        }
                    }

                    items(items = active, key = { "act_${it.key}" }) { dl ->
                        ActiveDownloadCard(
                            download = dl,
                            onPause = { onPauseDownload(dl.key) },
                            onResume = { onResumeDownload(dl.key) },
                            onDelete = { pendingDeleteItem = dl }
                        )
                    }
                }

                // Completed Downloads grouped per reciter
                if (completedGroups.isNotEmpty()) {
                    item(key = "completed_section_header") {
                        Text(
                            text = strings.completedDownloadsSection,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }

                    completedGroups.forEach { (reciterId, list) ->
                        val reciterName = list.firstOrNull()?.reciterName ?: strings.unknownReciter
                        val totalBytes = list.sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) }

                        item(key = "group_header_$reciterId") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudDone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = reciterName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${strings.surahCount(list.size)} • ${QuranUrlBuilder.formatBytes(totalBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteReciter = reciterId to reciterName },
                                        modifier = Modifier.testTag("delete_reciter_downloads_$reciterId")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = strings.deleteAllForReciter,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        items(items = list, key = { "done_${it.key}" }) { dl ->
                            val isCurrent = currentPlayingKey == dl.key
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayDownloaded(list, dl.key) }
                                    .testTag("downloaded_item_${dl.key}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OctagonNumberBadge(
                                        number = dl.surahId,
                                        isPlaying = isCurrent && isPlaying,
                                        size = 40.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (dl.surahId >= 1000) {
                                                "${strings.multiSurahPrefix} ${dl.surahName}"
                                            } else {
                                                "${strings.surahNumberPrefix} ${dl.surahName}"
                                            },
                                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = AmiriFontFamily),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val locationLabel = if (dl.storageMode == StorageMode.PHONE_MUSIC.code) {
                                            strings.storagePhone
                                        } else {
                                            strings.storageInternal
                                        }
                                        Text(
                                            text = "$locationLabel • ${dl.moshafName} • ${QuranUrlBuilder.formatBytes(dl.totalBytes.coerceAtLeast(dl.downloadedBytes))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteItem = dl },
                                        modifier = Modifier.testTag("delete_download_${dl.key}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = strings.delete,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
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

    pendingDeleteItem?.let { dl ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteConfirmMessage("${strings.surahNumberPrefix} ${dl.surahName} (${dl.reciterName})")) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDownload(dl.key)
                        pendingDeleteItem = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) { Text(strings.cancel) }
            }
        )
    }

    pendingDeleteReciter?.let { (rid, name) ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReciter = null },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteReciterConfirmMessage(name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteReciterDownloads(rid)
                        pendingDeleteReciter = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteReciter = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun ActiveDownloadCard(
    download: DownloadEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val progress = if (download.totalBytes > 0L) {
        (download.downloadedBytes.toFloat() / download.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else -1f
    val statusText = when (download.status) {
        DownloadStatus.DOWNLOADING -> strings.downloading
        DownloadStatus.QUEUED -> strings.queued
        DownloadStatus.PAUSED -> strings.paused
        else -> strings.failed
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (download.surahId >= 1000) {
                            "${strings.multiSurahPrefix} ${download.surahName} — ${download.reciterName}"
                        } else {
                            "${strings.surahNumberPrefix} ${download.surahName} — ${download.reciterName}"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(statusText)
                            if (download.downloadedBytes > 0L) {
                                append(" • ")
                                append(QuranUrlBuilder.formatBytes(download.downloadedBytes))
                                if (download.totalBytes > 0L) {
                                    append(" / ")
                                    append(QuranUrlBuilder.formatBytes(download.totalBytes))
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (download.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                when (download.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause) {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = strings.pause,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = strings.resume,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    else -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = strings.retry,
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = strings.delete,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED) {
                if (progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = if (download.status == DownloadStatus.PAUSED) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}
