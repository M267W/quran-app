package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.QuranUrlBuilder
import com.example.data.local.DownloadEntity
import com.example.ui.components.OctagonNumberBadge
import com.example.ui.components.TilawaArtworkBanner
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.StorageMode
import com.example.ui.theme.AmiriFontFamily

@Composable
fun ReciterDownloadsDetailScreen(
    reciterId: Int,
    reciterName: String,
    downloads: List<DownloadEntity>,
    currentPlayingKey: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlaySurah: (Int, String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDeleteAllForReciter: (Int) -> Unit,
    contentBottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current

    val sortedDownloads = remember(downloads) {
        downloads.sortedWith(compareBy({ it.surahId }, { it.moshafId }))
    }
    val totalBytes = remember(sortedDownloads) {
        sortedDownloads.sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) }
    }

    var pendingDeleteSurah by remember { mutableStateOf<DownloadEntity?>(null) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    // Return to reciters list once the last downloaded surah for this reciter is removed
    LaunchedEffect(sortedDownloads.isEmpty()) {
        if (sortedDownloads.isEmpty()) {
            onBack()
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
                top = 12.dp,
                bottom = contentBottomPadding + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "reciter_dl_header") {
                TilawaArtworkBanner {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("downloads_reciter_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = strings.back,
                                    tint = Color(0xFFF5E6B8)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { showDeleteAllConfirm = true },
                                modifier = Modifier.testTag("delete_all_reciter_downloads_$reciterId")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = strings.deleteAllForReciter,
                                    tint = Color(0xFFF5E6B8)
                                )
                            }
                        }

                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text(
                                text = reciterName,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color(0xFFF5E6B8)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${strings.surahCount(sortedDownloads.size)} • ${QuranUrlBuilder.formatBytes(totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            items(items = sortedDownloads, key = { "reciter_done_${it.key}" }) { dl ->
                val isCurrent = currentPlayingKey == dl.key
                val locationLabel = if (dl.storageMode == StorageMode.PHONE_MUSIC.code) {
                    strings.storagePhone
                } else {
                    strings.storageInternal
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlaySurah(reciterId, dl.key) }
                        .testTag("downloaded_item_${dl.key}"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        if (isCurrent) 1.5.dp else 1.dp,
                        if (isCurrent) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        }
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
                            size = 42.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (dl.surahId >= 1000) {
                                    "${strings.multiSurahPrefix} ${dl.surahName}"
                                } else {
                                    "${strings.surahNumberPrefix} ${dl.surahName}"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = if (dl.surahId >= 1000) 2 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$locationLabel • ${dl.moshafName} • ${QuranUrlBuilder.formatBytes(dl.totalBytes.coerceAtLeast(dl.downloadedBytes))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { pendingDeleteSurah = dl },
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

    pendingDeleteSurah?.let { dl ->
        val label = if (dl.surahId >= 1000) {
            "${strings.multiSurahPrefix} ${dl.surahName} ($reciterName)"
        } else {
            "${strings.surahNumberPrefix} ${dl.surahName} ($reciterName)"
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteSurah = null },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteConfirmMessage(label)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDownload(dl.key)
                        pendingDeleteSurah = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSurah = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteReciterConfirmMessage(reciterName)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAllForReciter(reciterId)
                        showDeleteAllConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
