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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.MoshafItem
import com.example.data.QuranUrlBuilder
import com.example.data.ReciterItem
import com.example.data.SurahInfo
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.player.PlaybackUiState
import com.example.ui.DownloadAllPreview
import com.example.ui.components.OctagonNumberBadge
import com.example.ui.components.SurahDownloadControl
import com.example.ui.components.TilawaArtworkBanner
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.StorageMode
import com.example.ui.theme.AmiriFontFamily

@Composable
fun ReciterDetailScreen(
    reciter: ReciterItem?,
    suwarMap: Map<Int, SurahInfo>,
    downloads: List<DownloadEntity>,
    playback: PlaybackUiState,
    storageMode: StorageMode,
    safFolderName: String?,
    downloadAllPreview: DownloadAllPreview?,
    onBack: () -> Unit,
    onToggleFavorite: (Int) -> Unit,
    onPlaySurah: (ReciterItem, MoshafItem, Int) -> Unit,
    onDownloadSurah: (ReciterItem, MoshafItem, SurahInfo) -> Unit,
    onRequestDownloadAll: (ReciterItem, MoshafItem) -> Unit,
    onDismissDownloadAll: () -> Unit,
    onConfirmDownloadAll: () -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    contentBottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current

    if (reciter == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    var selectedMoshafIndex by rememberSaveable(reciter.id) { mutableIntStateOf(0) }
    val safeIndex = selectedMoshafIndex.coerceIn(0, (reciter.moshafs.size - 1).coerceAtLeast(0))
    val selectedMoshaf = reciter.moshafs.getOrNull(safeIndex)
    var surahSearch by rememberSaveable(reciter.id) { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }

    val downloadsBySurah = remember(downloads, reciter.id, selectedMoshaf?.id) {
        downloads
            .filter { it.reciterId == reciter.id && it.moshafId == selectedMoshaf?.id }
            .associateBy { it.surahId }
    }

    val filteredSurahIds = remember(selectedMoshaf, suwarMap, surahSearch) {
        val sortedIds = selectedMoshaf?.surahIds?.sorted().orEmpty()
        val q = QuranUrlBuilder.normalizeForSearch(surahSearch)
        if (q.isEmpty()) sortedIds
        else sortedIds.filter { id ->
            val s = suwarMap[id]
            val customTitle = selectedMoshaf?.displayTitles?.get(id)
            id.toString().contains(q) ||
                (s != null && QuranUrlBuilder.normalizeForSearch(s.name).contains(q)) ||
                (customTitle != null && QuranUrlBuilder.normalizeForSearch(customTitle).contains(q))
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
            // Header Banner with Reciter Info
            item(key = "reciter_header") {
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
                                modifier = Modifier.testTag("reciter_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = strings.back,
                                    tint = Color(0xFFF5E6B8)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { onToggleFavorite(reciter.id) },
                                modifier = Modifier.testTag("reciter_detail_favorite")
                            ) {
                                Icon(
                                    imageVector = if (reciter.isFavorite) {
                                        Icons.Filled.Favorite
                                    } else {
                                        Icons.Outlined.FavoriteBorder
                                    },
                                    contentDescription = if (reciter.isFavorite) {
                                        strings.removeFromFavorites
                                    } else {
                                        strings.addToFavorites
                                    },
                                    tint = if (reciter.isFavorite) Color(0xFFE5C45E) else Color.White
                                )
                            }
                        }

                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text(
                                text = reciter.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color(0xFFF5E6B8)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append(strings.riwayatCount(reciter.moshafs.size))
                                    selectedMoshaf?.let {
                                        append(" • ")
                                        append(strings.surahCount(it.surahIds.size))
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // Download All Button
                            selectedMoshaf?.let { moshaf ->
                                val completedCount = moshaf.surahIds.count {
                                    downloadsBySurah[it]?.status == DownloadStatus.COMPLETED
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Button(
                                        onClick = { onRequestDownloadAll(reciter, moshaf) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD4AF37),
                                            contentColor = Color(0xFF072D22)
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("download_all_surahs_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = strings.downloadAll,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (completedCount > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color.White.copy(alpha = 0.16f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.CloudDone,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = Color(0xFFF5E6B8)
                                                )
                                                Text(
                                                    text = "$completedCount / ${moshaf.surahIds.size}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White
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

            // Riwayat (Moshaf) selector
            if (reciter.moshafs.size > 1) {
                item(key = "riwayat_selector") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(reciter.moshafs.size) { index ->
                            val m = reciter.moshafs[index]
                            val selected = index == safeIndex
                            FilterChip(
                                selected = selected,
                                onClick = { selectedMoshafIndex = index },
                                label = {
                                    Text(
                                        text = "${m.name} (${m.surahIds.size})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("moshaf_chip_${m.id}")
                            )
                        }
                    }
                }
            } else if (selectedMoshaf != null) {
                item(key = "single_riwaya_badge") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = selectedMoshaf.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Search inside this reciter's surahs
            item(key = "surah_search") {
                OutlinedTextField(
                    value = surahSearch,
                    onValueChange = { surahSearch = it },
                    placeholder = { Text(strings.searchSurahsHint) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        if (surahSearch.isNotEmpty()) {
                            IconButton(onClick = { surahSearch = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = strings.clearSearch)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_surahs_input")
                )
            }

            // Surahs 1..114 strictly for selected reciter + moshaf
            if (selectedMoshaf != null) {
                items(
                    items = filteredSurahIds,
                    key = { id -> "surah_${reciter.id}_${selectedMoshaf.id}_$id" }
                ) { surahId ->
                    val isMulti = surahId in selectedMoshaf.multiSurahIds
                    val customTitle = selectedMoshaf.displayTitles[surahId]
                    val info = if (isMulti && !customTitle.isNullOrBlank()) {
                        SurahInfo(surahId, customTitle, 0, 0, false)
                    } else {
                        suwarMap[surahId] ?: SurahInfo(surahId, customTitle ?: "#$surahId", 0, 0, false)
                    }
                    val dl = downloadsBySurah[surahId]
                    val key = QuranUrlBuilder.downloadKey(reciter.id, selectedMoshaf.id, surahId)
                    val isCurrent = playback.currentTrack?.key == key

                    SurahRow(
                        surah = info,
                        isMultiSurah = isMulti,
                        fileSizeBytes = selectedMoshaf.fileSizes[surahId],
                        download = dl,
                        isCurrentTrack = isCurrent,
                        isPlaying = isCurrent && playback.isPlaying,
                        onPlay = { onPlaySurah(reciter, selectedMoshaf, surahId) },
                        onDownload = { onDownloadSurah(reciter, selectedMoshaf, info) },
                        onPause = { dl?.key?.let(onPauseDownload) },
                        onResume = { dl?.key?.let(onResumeDownload) },
                        onDeleteRequest = { pendingDelete = dl }
                    )
                }
            }
        }
    }

    // Confirm Download All Dialog
    downloadAllPreview?.let { preview ->
        val destLabel = if (storageMode == StorageMode.SAF && !safFolderName.isNullOrBlank()) {
            "$safFolderName / ${QuranUrlBuilder.sanitizeFileName(preview.reciter.name)}"
        } else {
            "${strings.storageInternal} / ${QuranUrlBuilder.sanitizeFileName(preview.reciter.name)}"
        }
        AlertDialog(
            onDismissRequest = onDismissDownloadAll,
            title = { Text(strings.downloadAllConfirmTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (preview.isEstimating) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text(strings.estimatingSize)
                        }
                    } else {
                        Text(
                            text = strings.downloadAllConfirmMessage(
                                preview.missingCount,
                                strings.approxSizeLabel(QuranUrlBuilder.formatBytes(preview.estimatedBytes)),
                                destLabel
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDownloadAll,
                    enabled = !preview.isEstimating,
                    modifier = Modifier.testTag("confirm_download_all_button")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDownloadAll) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Confirm Delete Downloaded Surah Dialog
    pendingDelete?.let { dl ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteConfirmMessage("${strings.surahNumberPrefix} ${dl.surahName}")) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDownload(dl.key)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun SurahRow(
    surah: SurahInfo,
    isMultiSurah: Boolean,
    fileSizeBytes: Long?,
    download: DownloadEntity?,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val strings = LocalAppStrings.current
    val borderColor = if (isCurrentTrack) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val containerColor = if (isCurrentTrack) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .testTag("surah_row_${surah.id}"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (isCurrentTrack) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OctagonNumberBadge(
                    number = surah.id,
                    isPlaying = isPlaying,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMultiSurah) {
                            "${strings.multiSurahPrefix} ${surah.name}"
                        } else {
                            "${strings.surahNumberPrefix} ${surah.name}"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = AmiriFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = if (isCurrentTrack) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = if (isMultiSurah) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isMultiSurah) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = strings.multiSurahBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        } else {
                            Text(
                                text = if (surah.makkia) strings.makkia else strings.madania,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (fileSizeBytes != null && fileSizeBytes > 0L) {
                            Text(
                                text = QuranUrlBuilder.formatBytes(fileSizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        if (download?.status == DownloadStatus.COMPLETED) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = strings.offlineBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        } else if (download?.status == DownloadStatus.DOWNLOADING && download.totalBytes > 0L) {
                            val pct = ((download.downloadedBytes * 100L) / download.totalBytes).toInt().coerceIn(0, 100)
                            Text(
                                text = "$pct% • ${QuranUrlBuilder.formatBytes(download.downloadedBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        } else if (download?.status == DownloadStatus.PAUSED) {
                            Text(
                                text = strings.paused,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (download?.status == DownloadStatus.FAILED) {
                            Text(
                                text = strings.failed,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                SurahDownloadControl(
                    download = download,
                    onDownload = onDownload,
                    onPause = onPause,
                    onResume = onResume,
                    onDelete = onDeleteRequest
                )
            }
            if (download?.status == DownloadStatus.DOWNLOADING) {
                val p = if (download.totalBytes > 0L) {
                    (download.downloadedBytes.toFloat() / download.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else -1f
                if (p >= 0f) {
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}
