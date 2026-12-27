package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.NowPlayingSheet
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.StorageMode
import com.example.ui.i18n.ThemeMode
import com.example.ui.i18n.stringsFor
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.ReciterDetailScreen
import com.example.ui.screens.ReciterDownloadsDetailScreen
import com.example.ui.screens.RecitersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.TilawaTheme

enum class TilawaTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    RECITERS(Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_reciters"),
    FAVORITES(Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder, "nav_favorites"),
    DOWNLOADS(Icons.Filled.Download, Icons.Outlined.Download, "nav_downloads"),
    SETTINGS(Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

@Composable
fun TilawaApp(viewModel: TilawaViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()

    val language = uiState.settings.language
    val strings = remember(language) { stringsFor(language) }
    val darkTheme = when (uiState.settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    var currentTab by rememberSaveable { mutableStateOf(TilawaTab.RECITERS) }
    var selectedReciterId by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedDownloadReciterId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showPlayerSheet by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel, strings) {
        viewModel.events.collect { event ->
            when (event) {
                UiEvent.CatalogRefreshed -> snackbarHostState.showSnackbar(strings.catalogUpdated)
                UiEvent.AllSurahsAlreadyDownloaded -> snackbarHostState.showSnackbar(strings.downloadAllAlreadyDone)
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    // Android 13+ notification permission banner for playback & download notifications
    val context = LocalContext.current
    var showNotificationPrompt by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
        )
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        showNotificationPrompt = false
        if (!granted) {
            // Silently respect user's choice; app continues working normally
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.onDownloadDestinationSelected(StorageMode.PHONE_MUSIC)
        } else {
            viewModel.dismissDownloadDestination()
            coroutineScope.launch {
                snackbarHostState.showSnackbar(strings.storagePermissionDenied)
            }
        }
    }

    val activeDownloadCount = uiState.activeDownloads.size
    val currentDownloadForPlayer = remember(playback.currentTrack?.key, uiState.downloads) {
        val k = playback.currentTrack?.key
        if (k == null) null else uiState.downloads.firstOrNull { it.key == k }
    }

    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalAppStrings provides strings,
        LocalLayoutDirection provides language.layoutDirection
    ) {
        TilawaTheme(darkTheme = darkTheme) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 840.dp

                val navLabel: (TilawaTab) -> String = { tab ->
                    when (tab) {
                        TilawaTab.RECITERS -> strings.navReciters
                        TilawaTab.FAVORITES -> strings.navFavorites
                        TilawaTab.DOWNLOADS -> strings.navDownloads
                        TilawaTab.SETTINGS -> strings.navSettings
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            ) {
                                AnimatedVisibility(visible = playback.currentTrack != null) {
                                    MiniPlayerBar(
                                        playback = playback,
                                        onExpand = { showPlayerSheet = true },
                                        onTogglePlay = viewModel::togglePlayPause,
                                        onNext = viewModel::skipToNext,
                                        onStop = viewModel::stopPlayer
                                    )
                                }
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 4.dp,
                                    windowInsets = WindowInsets(0, 0, 0, 0)
                                ) {
                                    TilawaTab.entries.forEach { tab ->
                                        val selected = selectedReciterId == null && selectedDownloadReciterId == null && currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                selectedReciterId = null
                                                selectedDownloadReciterId = null
                                                currentTab = tab
                                            },
                                            icon = {
                                                NavTabIcon(
                                                    tab = tab,
                                                    selected = selected,
                                                    activeDownloadCount = activeDownloadCount
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = navLabel(tab),
                                                    maxLines = 1
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = if (useRail) 0.dp else innerPadding.calculateTopPadding(),
                                bottom = if (useRail) 0.dp else innerPadding.calculateBottomPadding()
                            )
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .statusBarsPadding()
                                    .navigationBarsPadding()
                            ) {
                                Spacer(modifier = Modifier.weight(1f))
                                TilawaTab.entries.forEach { tab ->
                                    val selected = selectedReciterId == null && selectedDownloadReciterId == null && currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            selectedReciterId = null
                                            selectedDownloadReciterId = null
                                            currentTab = tab
                                        },
                                        icon = {
                                            NavTabIcon(
                                                tab = tab,
                                                selected = selected,
                                                activeDownloadCount = activeDownloadCount
                                            )
                                        },
                                        label = { Text(navLabel(tab), maxLines = 1) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(if (useRail) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(visible = showNotificationPrompt) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Notifications,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = strings.notificationPermissionBanner,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                    } else {
                                                        showNotificationPrompt = false
                                                    }
                                                }
                                            ) {
                                                Text(strings.allow)
                                            }
                                        }
                                    }
                                }

                                val screenBottomPad = if (useRail && playback.currentTrack != null) 88.dp else 12.dp

                                Box(modifier = Modifier.weight(1f)) {
                                    val detailId = selectedReciterId
                                    val dlReciterId = selectedDownloadReciterId
                                    if (detailId != null) {
                                        val reciter = uiState.reciters.firstOrNull { it.id == detailId }
                                        ReciterDetailScreen(
                                            reciter = reciter,
                                            suwarMap = uiState.suwarMap,
                                            downloads = uiState.downloads,
                                            playback = playback,
                                            downloadAllPreview = uiState.downloadAllPreview,
                                            onBack = { selectedReciterId = null },
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onPlaySurah = viewModel::playSurahFromMoshaf,
                                            onDownloadSurah = viewModel::requestDownloadSurah,
                                            onRequestDownloadAll = viewModel::requestDownloadAllDestination,
                                            onDismissDownloadAll = viewModel::dismissDownloadAllPreview,
                                            onConfirmDownloadAll = viewModel::confirmDownloadAll,
                                            onPauseDownload = viewModel::pauseDownload,
                                            onResumeDownload = viewModel::resumeDownload,
                                            onDeleteDownload = viewModel::deleteDownload,
                                            contentBottomPadding = screenBottomPad
                                        )
                                    } else if (dlReciterId != null) {
                                        val reciterDownloads = uiState.completedDownloadsGrouped[dlReciterId].orEmpty()
                                        val reciterName = uiState.reciters.firstOrNull { it.id == dlReciterId }?.name
                                            ?: reciterDownloads.firstOrNull()?.reciterName
                                            ?: strings.unknownReciter
                                        ReciterDownloadsDetailScreen(
                                            reciterId = dlReciterId,
                                            reciterName = reciterName,
                                            downloads = reciterDownloads,
                                            currentPlayingKey = playback.currentTrack?.key,
                                            isPlaying = playback.isPlaying,
                                            onBack = { selectedDownloadReciterId = null },
                                            onPlaySurah = viewModel::playDownloadedForReciter,
                                            onDeleteDownload = viewModel::deleteDownload,
                                            onDeleteAllForReciter = viewModel::deleteAllForReciter,
                                            contentBottomPadding = screenBottomPad
                                        )
                                    } else {
                                        Crossfade(targetState = currentTab, label = "tab_fade") { tab ->
                                            when (tab) {
                                                TilawaTab.RECITERS -> RecitersScreen(
                                                    uiState = uiState,
                                                    isDarkTheme = darkTheme,
                                                    onReciterClick = { id -> selectedReciterId = id },
                                                    onToggleFavorite = viewModel::toggleFavorite,
                                                    onSearchChange = viewModel::updateSearchQuery,
                                                    onFilterChange = viewModel::setFavoritesOnlyOnHome,
                                                    onResumeLastPlayed = viewModel::resumeLastPlayed,
                                                    onRetryCatalog = viewModel::refreshCatalogManually,
                                                    onToggleThemeQuick = viewModel::setThemeMode,
                                                    onCycleLanguageQuick = viewModel::setLanguage,
                                                    contentBottomPadding = screenBottomPad
                                                )

                                                TilawaTab.FAVORITES -> FavoritesScreen(
                                                    favoriteReciters = uiState.favoriteReciters,
                                                    onReciterClick = { id -> selectedReciterId = id },
                                                    onToggleFavorite = viewModel::toggleFavorite,
                                                    contentBottomPadding = screenBottomPad
                                                )

                                                TilawaTab.DOWNLOADS -> DownloadsScreen(
                                                    uiState = uiState,
                                                    onOpenReciter = { id -> selectedDownloadReciterId = id },
                                                    onPauseDownload = viewModel::pauseDownload,
                                                    onResumeDownload = viewModel::resumeDownload,
                                                    onPauseAll = viewModel::pauseAllDownloads,
                                                    onResumeAll = viewModel::resumeAllDownloads,
                                                    onDeleteDownload = viewModel::deleteDownload,
                                                    contentBottomPadding = screenBottomPad
                                                )

                                                TilawaTab.SETTINGS -> SettingsScreen(
                                                    uiState = uiState,
                                                    onSelectLanguage = viewModel::setLanguage,
                                                    onSelectTheme = viewModel::setThemeMode,
                                                    onSelectEqualizerPreset = viewModel::setEqualizerPreset,
                                                    onRefreshCatalog = viewModel::refreshCatalogManually,
                                                    contentBottomPadding = screenBottomPad
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // On wide screens with rail, dock mini player nicely at the bottom
                            if (useRail && playback.currentTrack != null) {
                                MiniPlayerBar(
                                    playback = playback,
                                    onExpand = { showPlayerSheet = true },
                                    onTogglePlay = viewModel::togglePlayPause,
                                    onNext = viewModel::skipToNext,
                                    onStop = viewModel::stopPlayer,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 8.dp)
                                        .width(640.dp)
                                )
                            }
                        }
                    }
                }

                if (showPlayerSheet && playback.currentTrack != null) {
                    NowPlayingSheet(
                        playback = playback,
                        currentDownload = currentDownloadForPlayer,
                        equalizerPreset = uiState.settings.equalizerPreset,
                        onSelectEqualizerPreset = viewModel::setEqualizerPreset,
                        onDismiss = { showPlayerSheet = false },
                        onTogglePlay = viewModel::togglePlayPause,
                        onSeek = viewModel::seekTo,
                        onPrevious = viewModel::skipToPrevious,
                        onNext = viewModel::skipToNext,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onDownloadCurrent = viewModel::requestDownloadCurrentTrack,
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload
                    )
                }

                uiState.pendingDownloadTarget?.let { target ->
                    val subtitle = when (target) {
                        is PendingDownloadTarget.SingleSurah ->
                            if (target.surah.id >= 1000) {
                                "${strings.multiSurahPrefix} ${target.surah.name} — ${target.reciter.name}"
                            } else {
                                "${strings.surahNumberPrefix} ${target.surah.name} — ${target.reciter.name}"
                            }
                        is PendingDownloadTarget.AllSurahs ->
                            "${strings.downloadAll} — ${target.reciter.name} (${target.moshaf.name})"
                    }
                    DownloadDestinationSheet(
                        subtitle = subtitle,
                        onDismiss = viewModel::dismissDownloadDestination,
                        onSelectInternal = {
                            viewModel.onDownloadDestinationSelected(StorageMode.INTERNAL)
                        },
                        onSelectPhone = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                viewModel.onDownloadDestinationSelected(StorageMode.PHONE_MUSIC)
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.onDownloadDestinationSelected(StorageMode.PHONE_MUSIC)
                                } else {
                                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadDestinationSheet(
    subtitle: String,
    onDismiss: () -> Unit,
    onSelectInternal: () -> Unit,
    onSelectPhone: () -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings.downloadDestinationTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DestinationOptionCard(
                title = strings.storageInternal,
                description = strings.storageInternalDesc,
                icon = Icons.Filled.PhoneAndroid,
                onClick = onSelectInternal,
                testTag = "dest_option_internal"
            )
            DestinationOptionCard(
                title = strings.storagePhone,
                description = strings.storagePhoneDesc,
                icon = Icons.Filled.LibraryMusic,
                onClick = onSelectPhone,
                testTag = "dest_option_phone"
            )
        }
    }
}

@Composable
private fun DestinationOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NavTabIcon(
    tab: TilawaTab,
    selected: Boolean,
    activeDownloadCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == TilawaTab.DOWNLOADS && activeDownloadCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Text(activeDownloadCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null)
        }
    } else {
        Icon(imageVector = icon, contentDescription = null)
    }
}
