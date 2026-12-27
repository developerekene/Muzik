package com.devekene.muzik.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.devekene.muzik.R
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.PlaylistSummary
import com.devekene.muzik.data.model.SmartPlaylistSummary
import com.devekene.muzik.ui.components.AddToPlaylistBottomSheet
import com.devekene.muzik.ui.components.BluetoothSyncBottomSheet
import com.devekene.muzik.ui.components.CreatePlaylistDialog
import com.devekene.muzik.ui.components.CreateSmartPlaylistDialog
import com.devekene.muzik.ui.components.LyricsEditorDialog
import com.devekene.muzik.ui.components.MiniPlayerBar
import com.devekene.muzik.ui.components.QueueBottomSheet
import com.devekene.muzik.ui.components.RightSideMenuDrawer
import com.devekene.muzik.ui.components.SleepTimerAndBookmarksSheet
import com.devekene.muzik.ui.components.SmartDjBottomSheet
import com.devekene.muzik.ui.components.StemMixerBottomSheet
import com.devekene.muzik.ui.components.TagEditorDialog
import com.devekene.muzik.ui.components.TrackDetailsBottomSheet
import com.devekene.muzik.ui.navigation.AboutDeveloperRoute
import com.devekene.muzik.ui.navigation.AiStudioRoute
import com.devekene.muzik.ui.navigation.AudioTrimmerRoute
import com.devekene.muzik.ui.navigation.BackupRestoreRoute
import com.devekene.muzik.ui.navigation.CollectionDetailRoute
import com.devekene.muzik.ui.navigation.HomeRoute
import com.devekene.muzik.ui.navigation.LibraryHygieneRoute
import com.devekene.muzik.ui.navigation.LibraryRoute
import com.devekene.muzik.ui.navigation.ListenTogetherRoute
import com.devekene.muzik.ui.navigation.ListeningStatsRoute
import com.devekene.muzik.ui.navigation.MoodsRoute
import com.devekene.muzik.ui.navigation.PartyDjRoute
import com.devekene.muzik.ui.navigation.PlaylistsRoute
import com.devekene.muzik.ui.navigation.StudioRoute
import com.devekene.muzik.ui.screens.AboutDeveloperScreen
import com.devekene.muzik.ui.screens.AiStudioScreen
import com.devekene.muzik.ui.screens.AudioTrimmerScreen
import com.devekene.muzik.ui.screens.BackupRestoreScreen
import com.devekene.muzik.ui.screens.CollectionDetailScreen
import com.devekene.muzik.ui.screens.HomeScreen
import com.devekene.muzik.ui.screens.LibraryHygieneScreen
import com.devekene.muzik.ui.screens.LibraryScreen
import com.devekene.muzik.ui.screens.ListenTogetherScreen
import com.devekene.muzik.ui.screens.ListeningStatsScreen
import com.devekene.muzik.ui.screens.MoodsScreen
import com.devekene.muzik.ui.screens.NowPlayingScreen
import com.devekene.muzik.ui.screens.PartyDjScreen
import com.devekene.muzik.ui.screens.PlaylistsScreen
import com.devekene.muzik.ui.screens.StudioScreen
import com.devekene.muzik.ui.theme.MuzikTheme
import com.devekene.muzik.ui.viewmodel.AiStudioViewModel
import com.devekene.muzik.ui.viewmodel.MuzikViewModel

private data class TopLevelDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val tag: String
)

private val TOP_DESTINATIONS = listOf(
    TopLevelDestination(
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        route = HomeRoute,
        tag = "nav_home"
    ),
    TopLevelDestination(
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        route = LibraryRoute,
        tag = "nav_library"
    ),
    TopLevelDestination(
        labelRes = R.string.nav_playlists,
        selectedIcon = Icons.AutoMirrored.Rounded.QueueMusic,
        unselectedIcon = Icons.AutoMirrored.Outlined.QueueMusic,
        route = PlaylistsRoute,
        tag = "nav_playlists"
    ),
    TopLevelDestination(
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        route = AiStudioRoute,
        tag = "nav_studio"
    )
)

@Composable
fun MuzikApp(
    widgetDestination: String? = null,
    onConsumeWidgetDestination: () -> Unit = {},
    viewModel: MuzikViewModel = viewModel(),
    aiStudioViewModel: AiStudioViewModel = viewModel()
) {
    val context = LocalContext.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val losslessTracks by viewModel.losslessTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val smartPlaylists by viewModel.smartPlaylists.collectAsStateWithLifecycle()
    val folderSummaries by viewModel.folderSummaries.collectAsStateWithLifecycle()
    val duplicateGroups by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val tenBandEqState by viewModel.tenBandEqState.collectAsStateWithLifecycle()
    val moodScanProgress by viewModel.moodScanProgress.collectAsStateWithLifecycle()
    val bluetoothProfiles by viewModel.bluetoothProfiles.collectAsStateWithLifecycle()
    val listeningStats by viewModel.listeningStats.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val selectedLibraryTab by viewModel.selectedLibraryTab.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val equalizerState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val bluetoothState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val visualizerFrame by viewModel.visualizerFrame.collectAsStateWithLifecycle()
    val stemMixState by viewModel.stemMixState.collectAsStateWithLifecycle()
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val smartDjState by viewModel.smartDjState.collectAsStateWithLifecycle()
    val syncSessionState by viewModel.syncSessionState.collectAsStateWithLifecycle()
    val currentLyricsRaw by viewModel.currentTrackLyricsRaw.collectAsStateWithLifecycle()
    val currentLrcLines by viewModel.currentTrackLrcLines.collectAsStateWithLifecycle()
    val currentBookmarks by viewModel.currentTrackBookmarks.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[audioPermission] == true
        hasAudioPermission = granted
        if (granted) {
            viewModel.scanDeviceLibrary()
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshBluetoothDevices()
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.importDocumentUris(uris)
        }
    }

    val importLrcLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLrcFileForCurrentTrack(uri)
        }
    }

    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) {
            viewModel.scanDeviceLibrary()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    var isMenuDrawerOpen by remember { mutableStateOf(false) }
    var isNowPlayingOpen by remember { mutableStateOf(false) }
    var showBluetoothSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showCreateSmartRuleDialog by remember { mutableStateOf(false) }
    var trackPendingPlaylistAdd by remember { mutableStateOf<AudioTrack?>(null) }
    var trackPendingDetails by remember { mutableStateOf<AudioTrack?>(null) }
    var trackPendingTagEdit by remember { mutableStateOf<AudioTrack?>(null) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showStemMixerSheet by remember { mutableStateOf(false) }
    var showSleepBookmarksSheet by remember { mutableStateOf(false) }
    var showSmartDjSheet by remember { mutableStateOf(false) }
    var showLyricsEditorDialog by remember { mutableStateOf(false) }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun triggerAudioScanOrPermission() {
        if (hasAudioPermission) {
            viewModel.scanDeviceLibrary()
        } else {
            val perms = buildList {
                add(audioPermission)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            audioPermissionLauncher.launch(perms)
        }
    }

    fun openPlaylistDetail(playlist: PlaylistSummary) {
        navController.navigate(
            CollectionDetailRoute(
                title = playlist.name,
                subtitle = "Playlist",
                filterType = "PLAYLIST",
                playlistId = playlist.id
            )
        )
    }

    fun openSmartCollection(title: String, filterType: String) {
        navController.navigate(
            CollectionDetailRoute(
                title = title,
                subtitle = "Smart Collection",
                filterType = filterType
            )
        )
    }

    fun openSmartRuleDetail(summary: SmartPlaylistSummary) {
        navController.navigate(
            CollectionDetailRoute(
                title = summary.rule.name,
                subtitle = "Smart Dynamic Playlist",
                filterType = "SMART_RULE",
                filterKey = summary.rule.id.toString()
            )
        )
    }

    LaunchedEffect(widgetDestination) {
        when (widgetDestination) {
            "moods" -> {
                isNowPlayingOpen = false
                navController.navigate(MoodsRoute) { launchSingleTop = true }
                onConsumeWidgetDestination()
            }
            "smart_dj" -> {
                isNowPlayingOpen = false
                showSmartDjSheet = true
                onConsumeWidgetDestination()
            }
            "generate_music" -> {
                isNowPlayingOpen = false
                navigateTopLevel(AiStudioRoute)
                onConsumeWidgetDestination()
            }
        }
    }

    MuzikTheme(
        themeMode = preferences.themeMode,
        dynamicColor = preferences.useDynamicColor
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp
            val hasMiniPlayer = playerState.currentTrack != null
            val listBottomPadding = if (hasMiniPlayer) 96.dp else 20.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!isWideScreen) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            TOP_DESTINATIONS.forEach { dest ->
                                val selected = currentDestination?.hasRoute(dest.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isWideScreen) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.weight(0.2f))
                            TOP_DESTINATIONS.forEach { dest ->
                                val selected = currentDestination?.hasRoute(dest.route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 920.dp)
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = HomeRoute
                            ) {
                                composable<HomeRoute> {
                                    HomeScreen(
                                        allTracks = allTracks,
                                        recentlyPlayed = recentlyPlayed,
                                        favoriteTracks = favoriteTracks,
                                        losslessTracks = losslessTracks,
                                        playlists = playlists,
                                        genres = genres,
                                        searchQuery = searchQuery,
                                        searchResults = searchResults,
                                        playerState = playerState,
                                        bluetoothState = bluetoothState,
                                        isScanning = isScanning,
                                        hasAudioPermission = hasAudioPermission,
                                        bottomContentPadding = listBottomPadding,
                                        onSearchQueryChange = viewModel::updateSearchQuery,
                                        onOpenMenu = { isMenuDrawerOpen = true },
                                        onOpenBluetoothSheet = { showBluetoothSheet = true },
                                        onScanDeviceAudio = { triggerAudioScanOrPermission() },
                                        onImportFiles = { importFilesLauncher.launch(arrayOf("audio/*")) },
                                        onOpenSmartDj = { showSmartDjSheet = true },
                                        onOpenReplayStats = {
                                            navController.navigate(ListeningStatsRoute) { launchSingleTop = true }
                                        },
                                        onOpenListenTogether = {
                                            navController.navigate(ListenTogetherRoute) { launchSingleTop = true }
                                        },
                                        onOpenMoods = {
                                            navController.navigate(MoodsRoute) { launchSingleTop = true }
                                        },
                                        onPlayRandomMood = viewModel::playRandomTrackForMood,
                                        onOpenPartyDj = {
                                            navController.navigate(PartyDjRoute) { launchSingleTop = true }
                                        },
                                        onOpenLibraryHygiene = {
                                            navController.navigate(LibraryHygieneRoute) { launchSingleTop = true }
                                        },
                                        onEditTags = { trackPendingTagEdit = it },
                                        onTrimTrack = { track ->
                                            navController.navigate(AudioTrimmerRoute(track.id)) { launchSingleTop = true }
                                        },
                                        onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                                        onShuffleAll = { viewModel.playQueue(allTracks, 0, shuffle = true) },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onAddToQueue = viewModel::addToQueue,
                                        onAddToPlaylist = { trackPendingPlaylistAdd = it },
                                        onShowTrackDetails = { trackPendingDetails = it },
                                        onOpenPlaylistsTab = { navigateTopLevel(PlaylistsRoute) },
                                        onOpenSmartCollection = ::openSmartCollection,
                                        onOpenPlaylist = ::openPlaylistDetail,
                                        onOpenGenre = { genre ->
                                            navController.navigate(
                                                CollectionDetailRoute(
                                                    title = genre.name,
                                                    subtitle = "Genre",
                                                    filterType = "GENRE",
                                                    filterKey = genre.name
                                                )
                                            )
                                        },
                                        onOpenArtist = { artist ->
                                            navController.navigate(
                                                CollectionDetailRoute(
                                                    title = artist.name,
                                                    subtitle = "Artist",
                                                    filterType = "ARTIST",
                                                    filterKey = artist.name
                                                )
                                            )
                                        }
                                    )
                                }

                                composable<LibraryRoute> {
                                    LibraryScreen(
                                        selectedTab = selectedLibraryTab,
                                        allTracks = allTracks,
                                        losslessTracks = losslessTracks,
                                        artists = artists,
                                        albums = albums,
                                        genres = genres,
                                        playerState = playerState,
                                        bottomContentPadding = listBottomPadding,
                                        onSelectTab = viewModel::selectLibraryTab,
                                        onScanDeviceAudio = { triggerAudioScanOrPermission() },
                                        onImportFiles = { importFilesLauncher.launch(arrayOf("audio/*")) },
                                        onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                                        onPlayQueue = { tracks, shuffle -> viewModel.playQueue(tracks, 0, shuffle) },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onAddToQueue = viewModel::addToQueue,
                                        onAddToPlaylist = { trackPendingPlaylistAdd = it },
                                        onShowTrackDetails = { trackPendingDetails = it },
                                        onOpenArtist = { group ->
                                            navController.navigate(
                                                CollectionDetailRoute(
                                                    title = group.name,
                                                    subtitle = "Artist",
                                                    filterType = "ARTIST",
                                                    filterKey = group.name
                                                )
                                            )
                                        },
                                        onOpenAlbum = { group ->
                                            navController.navigate(
                                                CollectionDetailRoute(
                                                    title = group.name,
                                                    subtitle = "Album",
                                                    filterType = "ALBUM",
                                                    filterKey = group.name
                                                )
                                            )
                                        },
                                        onOpenGenre = { group ->
                                            navController.navigate(
                                                CollectionDetailRoute(
                                                    title = group.name,
                                                    subtitle = "Genre",
                                                    filterType = "GENRE",
                                                    filterKey = group.name
                                                )
                                            )
                                        },
                                        onOpenMoods = {
                                            navController.navigate(MoodsRoute) { launchSingleTop = true }
                                        },
                                        onOpenLibraryHygiene = {
                                            navController.navigate(LibraryHygieneRoute) { launchSingleTop = true }
                                        },
                                        onEditTags = { trackPendingTagEdit = it },
                                        onTrimTrack = { track ->
                                            navController.navigate(AudioTrimmerRoute(track.id)) { launchSingleTop = true }
                                        }
                                    )
                                }

                                composable<PlaylistsRoute> {
                                    PlaylistsScreen(
                                        playlists = playlists,
                                        smartPlaylists = smartPlaylists,
                                        favoritesCount = favoriteTracks.size,
                                        losslessCount = losslessTracks.size,
                                        offlineCount = allTracks.count { it.isOfflineAvailable },
                                        recentCount = recentlyPlayed.size,
                                        bottomContentPadding = listBottomPadding,
                                        onCreatePlaylist = { showCreatePlaylistDialog = true },
                                        onCreateSmartRule = { showCreateSmartRuleDialog = true },
                                        onDeleteSmartRule = viewModel::deleteSmartPlaylistRule,
                                        onOpenSmartRule = ::openSmartRuleDetail,
                                        onOpenSmartDj = { showSmartDjSheet = true },
                                        onDeletePlaylist = viewModel::deletePlaylist,
                                        onOpenPlaylist = ::openPlaylistDetail,
                                        onOpenSmartCollection = ::openSmartCollection
                                    )
                                }

                                composable<AiStudioRoute> {
                                    AiStudioScreen(
                                        bottomContentPadding = listBottomPadding,
                                        onPlayTrackInPlayer = { track ->
                                            viewModel.playTrack(track, listOf(track) + allTracks.filter { it.id != track.id })
                                        },
                                        onStatusMessage = viewModel::showStatusMessage,
                                        aiStudioViewModel = aiStudioViewModel
                                    )
                                }

                                composable<StudioRoute> {
                                    StudioScreen(
                                        eqState = equalizerState,
                                        bluetoothState = bluetoothState,
                                        preferences = preferences,
                                        bottomContentPadding = listBottomPadding,
                                        onToggleEqEnabled = viewModel::setEqEnabled,
                                        onChangeBandLevel = viewModel::setEqBandLevel,
                                        onChangeBassBoost = viewModel::setBassBoost,
                                        onChangeVirtualizer = viewModel::setVirtualizer,
                                        onApplyPreset = viewModel::applyEqPreset,
                                        onSaveCustomPreset = viewModel::saveCustomEqPreset,
                                        onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
                                        onToggleReplayGain = viewModel::setReplayGain,
                                        onSelectMasteringProfile = viewModel::setMasteringProfile,
                                        onSelectVisualizerMode = viewModel::setVisualizerMode,
                                        onToggleAlbumAdaptive = viewModel::setAlbumAdaptiveTheme,
                                        onSelectCrossfadeMs = viewModel::setCrossfadeDurationMs,
                                        onToggleGapless = viewModel::setGaplessPlayback,
                                        onOpenBluetoothSheet = { showBluetoothSheet = true },
                                        onToggleBluetoothAutoResume = viewModel::setBluetoothAutoResume,
                                        onToggleBluetoothAutoEq = viewModel::setBluetoothAutoEq,
                                        onSelectThemeMode = viewModel::setThemeMode,
                                        onToggleDynamicColor = viewModel::setUseDynamicColor,
                                        onScanAudio = { triggerAudioScanOrPermission() },
                                        onImportAudio = { importFilesLauncher.launch(arrayOf("audio/*")) },
                                        tenBandEqState = tenBandEqState,
                                        onToggleTenBandEq = viewModel::setTenBandEqEnabled,
                                        onChangeTenBandGain = viewModel::setTenBandGain,
                                        onApplyAutoEqProfile = viewModel::applyAutoEqProfile,
                                        onResetTenBandFlat = viewModel::resetTenBandEqFlat,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable<MoodsRoute> {
                                    MoodsScreen(
                                        allTracks = allTracks,
                                        currentTrackId = playerState.currentTrack?.id,
                                        isPlaying = playerState.isPlaying,
                                        scanProgress = moodScanProgress,
                                        onBack = { navController.popBackStack() },
                                        onPlayRandomForMood = viewModel::playRandomTrackForMood,
                                        onPlayTrackInMood = { track, queue -> viewModel.playTrack(track, queue) },
                                        onScanLocalMoods = viewModel::scanAllLocalMoods,
                                        onRefineMoodsWithAi = viewModel::refineMoodsWithAi,
                                        onReassignTrackMood = viewModel::reassignTrackMood,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onOpenTrackMenu = { trackPendingDetails = it },
                                        bottomPadding = listBottomPadding
                                    )
                                }

                                composable<LibraryHygieneRoute> {
                                    LibraryHygieneScreen(
                                        folders = folderSummaries,
                                        minDurationFilterSec = preferences.minDurationFilterSec,
                                        duplicateGroups = duplicateGroups,
                                        onBack = { navController.popBackStack() },
                                        onToggleFolderExcluded = viewModel::toggleFolderExcluded,
                                        onSelectMinDuration = viewModel::setMinDurationFilterSec,
                                        onRemoveDuplicateTracks = viewModel::removeDuplicateTracks,
                                        bottomPadding = listBottomPadding
                                    )
                                }

                                composable<PartyDjRoute> {
                                    PartyDjScreen(
                                        allTracks = allTracks,
                                        onPauseMainPlayer = viewModel::pausePlayback,
                                        onBack = { navController.popBackStack() },
                                        bottomPadding = listBottomPadding
                                    )
                                }

                                composable<BackupRestoreRoute> {
                                    BackupRestoreScreen(
                                        onLoadPreview = viewModel::getBackupPreview,
                                        onExportToUri = viewModel::exportBackupToUri,
                                        onImportFromUri = viewModel::importBackupFromUri,
                                        onBack = { navController.popBackStack() },
                                        bottomPadding = listBottomPadding
                                    )
                                }

                                composable<AudioTrimmerRoute> { entry ->
                                    val route = entry.toRoute<AudioTrimmerRoute>()
                                    val targetTrack = remember(allTracks, route.trackId) {
                                        allTracks.firstOrNull { it.id == route.trackId }
                                    }
                                    AudioTrimmerScreen(
                                        track = targetTrack,
                                        onBack = { navController.popBackStack() },
                                        onExportComplete = { result, title, isRingtone ->
                                            viewModel.addTrimmedClipToLibrary(result, title, isRingtone)
                                        },
                                        onSendLoopToStudio = { loopName, pcm22k ->
                                            aiStudioViewModel.attachSampledLoop(loopName, pcm22k)
                                            viewModel.showStatusMessage("Loaded \"$loopName\" into Generate Music Studio")
                                            navigateTopLevel(AiStudioRoute)
                                        },
                                        bottomPadding = listBottomPadding
                                    )
                                }

                                composable<AboutDeveloperRoute> {
                                    AboutDeveloperScreen(
                                        bottomContentPadding = listBottomPadding,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable<ListeningStatsRoute> {
                                    ListeningStatsScreen(
                                        stats = listeningStats,
                                        bottomContentPadding = listBottomPadding,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable<ListenTogetherRoute> {
                                    ListenTogetherScreen(
                                        syncState = syncSessionState,
                                        currentTrackTitle = playerState.currentTrack?.title,
                                        bottomContentPadding = listBottomPadding,
                                        onStartHost = viewModel::startHostSyncSession,
                                        onStartDiscovery = viewModel::startSyncDiscovery,
                                        onJoinRoom = viewModel::joinSyncSession,
                                        onStopSession = viewModel::stopSyncSession,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable<CollectionDetailRoute> { entry ->
                                    val route = entry.toRoute<CollectionDetailRoute>()
                                    val playlistTracks by if (route.filterType == "PLAYLIST" && route.playlistId > 0L) {
                                        viewModel.observePlaylistTracks(route.playlistId)
                                            .collectAsStateWithLifecycle(initialValue = emptyList())
                                    } else {
                                        remember { mutableStateOf(emptyList()) }
                                    }

                                    val resolvedTracks = when (route.filterType) {
                                        "PLAYLIST" -> playlistTracks
                                        "SMART_RULE" -> smartPlaylists.firstOrNull {
                                            it.rule.id.toString() == route.filterKey
                                        }?.tracks.orEmpty()
                                        "ARTIST" -> allTracks.filter { it.artist == route.filterKey }
                                        "ALBUM" -> allTracks.filter { it.album == route.filterKey }
                                        "GENRE" -> allTracks.filter { it.genre == route.filterKey }
                                        "FAVORITES" -> favoriteTracks
                                        "LOSSLESS" -> losslessTracks
                                        "OFFLINE" -> allTracks.filter { it.isOfflineAvailable }
                                        "RECENT" -> recentlyPlayed
                                        else -> allTracks
                                    }

                                    CollectionDetailScreen(
                                        title = route.title,
                                        subtitle = route.subtitle,
                                        tracks = resolvedTracks,
                                        playerState = playerState,
                                        isUserPlaylist = route.filterType == "PLAYLIST",
                                        bottomContentPadding = listBottomPadding,
                                        onBack = { navController.popBackStack() },
                                        onPlayTrack = { track -> viewModel.playTrack(track, resolvedTracks) },
                                        onPlayAll = { viewModel.playQueue(resolvedTracks, 0, shuffle = false) },
                                        onShuffleAll = { viewModel.playQueue(resolvedTracks, 0, shuffle = true) },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onAddToQueue = viewModel::addToQueue,
                                        onAddToPlaylist = { trackPendingPlaylistAdd = it },
                                        onShowDetails = { trackPendingDetails = it },
                                        onEditTags = { trackPendingTagEdit = it },
                                        onTrimTrack = { track ->
                                            navController.navigate(AudioTrimmerRoute(track.id)) { launchSingleTop = true }
                                        },
                                        onRemoveFromPlaylist = if (route.filterType == "PLAYLIST") {
                                            { track -> viewModel.removeTrackFromPlaylist(route.playlistId, track.id) }
                                        } else null
                                    )
                                }
                            }

                            // Floating Mini Player anchored above Bottom Navigation / bottom edge
                            if (hasMiniPlayer) {
                                MiniPlayerBar(
                                    playerState = playerState,
                                    onExpand = { isNowPlayingOpen = true },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onNext = viewModel::skipNext,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Full-Screen Immersive Now Playing Overlay
            AnimatedVisibility(
                visible = isNowPlayingOpen && playerState.currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                NowPlayingScreen(
                    playerState = playerState,
                    bluetoothState = bluetoothState,
                    visualizerFrame = visualizerFrame,
                    visualizerMode = preferences.visualizerMode,
                    albumAdaptiveEnabled = preferences.albumAdaptiveTheme,
                    stemMixState = stemMixState,
                    sleepTimerState = sleepTimerState,
                    lrcLines = currentLrcLines,
                    onCollapse = { isNowPlayingOpen = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onCycleVisualizerMode = viewModel::cycleVisualizerMode,
                    onToggleKaraoke = viewModel::toggleKaraokeMode,
                    onOpenStemMixer = { showStemMixerSheet = true },
                    onOpenSleepAndBookmarks = { showSleepBookmarksSheet = true },
                    onOpenLyricsEditor = { showLyricsEditorDialog = true },
                    onOpenBluetoothSheet = { showBluetoothSheet = true },
                    onOpenEqualizer = {
                        isNowPlayingOpen = false
                        navController.navigate(StudioRoute) { launchSingleTop = true }
                    },
                    onOpenQueue = { showQueueSheet = true },
                    onShowDetails = { trackPendingDetails = it }
                )
            }

            // Right-side Sliding Hamburger Menu Drawer
            RightSideMenuDrawer(
                visible = isMenuDrawerOpen,
                themeMode = preferences.themeMode,
                bluetoothDeviceName = bluetoothState.activeDevice?.name,
                onDismiss = { isMenuDrawerOpen = false },
                onToggleTheme = viewModel::cycleLightDarkTheme,
                onSelectThemeMode = viewModel::setThemeMode,
                onOpenSettings = { navController.navigate(StudioRoute) { launchSingleTop = true } },
                onOpenBluetoothSync = { showBluetoothSheet = true },
                onOpenReplayStats = {
                    navController.navigate(ListeningStatsRoute) { launchSingleTop = true }
                },
                onOpenListenTogether = {
                    navController.navigate(ListenTogetherRoute) { launchSingleTop = true }
                },
                onOpenMoods = {
                    navController.navigate(MoodsRoute) { launchSingleTop = true }
                },
                onOpenPartyDj = {
                    navController.navigate(PartyDjRoute) { launchSingleTop = true }
                },
                onOpenLibraryHygiene = {
                    navController.navigate(LibraryHygieneRoute) { launchSingleTop = true }
                },
                onOpenBackupRestore = {
                    navController.navigate(BackupRestoreRoute) { launchSingleTop = true }
                },
                onScanDeviceAudio = { triggerAudioScanOrPermission() },
                onImportAudioFiles = { importFilesLauncher.launch(arrayOf("audio/*")) },
                onOpenAboutDeveloper = {
                    navController.navigate(AboutDeveloperRoute) { launchSingleTop = true }
                }
            )
        }

        // Modals & Bottom Sheets
        if (showBluetoothSheet) {
            BluetoothSyncBottomSheet(
                bluetoothState = bluetoothState,
                eqPresets = equalizerState.presets,
                savedProfiles = bluetoothProfiles,
                currentBassBoost = equalizerState.bassBoostStrength,
                currentVirtualizer = equalizerState.virtualizerStrength,
                currentVolumePercent = viewModel.currentMediaVolumePercent(),
                deviceKeyProvider = viewModel::bluetoothDeviceKey,
                onSaveDeviceProfile = viewModel::saveBluetoothProfile,
                onDeleteDeviceProfile = viewModel::deleteBluetoothProfile,
                onDismiss = { showBluetoothSheet = false },
                onRequestBluetoothPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                },
                onOpenBluetoothSettings = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    }
                },
                onToggleAutoResume = viewModel::setBluetoothAutoResume,
                onToggleAutoEq = viewModel::setBluetoothAutoEq,
                onRefresh = viewModel::refreshBluetoothDevices
            )
        }

        if (showStemMixerSheet) {
            StemMixerBottomSheet(
                stemState = stemMixState,
                onGainChange = viewModel::updateStemGain,
                onToggleMute = viewModel::toggleStemMute,
                onToggleSolo = viewModel::toggleStemSolo,
                onApplyPreset = viewModel::applyStemPreset,
                onDismiss = { showStemMixerSheet = false }
            )
        }

        if (showSleepBookmarksSheet) {
            SleepTimerAndBookmarksSheet(
                currentTrack = playerState.currentTrack,
                currentPositionMs = playerState.positionMs,
                sleepTimerState = sleepTimerState,
                playbackSpeed = playerState.playbackSpeed,
                playbackPitch = playerState.playbackPitch,
                bookmarks = currentBookmarks,
                onStartSleepTimer = viewModel::startSleepTimer,
                onCancelSleepTimer = viewModel::cancelSleepTimer,
                onSpeedPitchChange = viewModel::setPlaybackSpeedAndPitch,
                onToggleRememberPosition = viewModel::toggleRememberPositionForCurrentTrack,
                onAddBookmark = viewModel::addBookmarkForCurrentTrack,
                onSeekToBookmark = { pos ->
                    viewModel.seekTo(pos)
                    showSleepBookmarksSheet = false
                },
                onDeleteBookmark = viewModel::deleteBookmark,
                onDismiss = { showSleepBookmarksSheet = false }
            )
        }

        if (showSmartDjSheet) {
            SmartDjBottomSheet(
                djState = smartDjState,
                onGenerateMix = viewModel::generateSmartDjMix,
                onPlayMix = { plan ->
                    viewModel.playSmartDjMix(plan)
                    showSmartDjSheet = false
                },
                onSaveMixAsPlaylist = viewModel::saveSmartDjMixAsPlaylist,
                onDismiss = { showSmartDjSheet = false }
            )
        }

        if (showLyricsEditorDialog && playerState.currentTrack != null) {
            LyricsEditorDialog(
                trackTitle = playerState.currentTrack!!.title,
                initialLrc = currentLyricsRaw.orEmpty(),
                onImportLrcFile = {
                    importLrcLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                    showLyricsEditorDialog = false
                },
                onSave = viewModel::saveLyricsForCurrentTrack,
                onDismiss = { showLyricsEditorDialog = false }
            )
        }

        if (showCreatePlaylistDialog) {
            CreatePlaylistDialog(
                onDismiss = { showCreatePlaylistDialog = false },
                onCreate = { name, desc ->
                    viewModel.createPlaylist(name, desc, trackPendingPlaylistAdd)
                    trackPendingPlaylistAdd = null
                }
            )
        }

        trackPendingPlaylistAdd?.let { track ->
            if (!showCreatePlaylistDialog) {
                AddToPlaylistBottomSheet(
                    track = track,
                    playlists = playlists,
                    onDismiss = { trackPendingPlaylistAdd = null },
                    onSelectPlaylist = { pl ->
                        viewModel.addTrackToPlaylist(pl.id, pl.name, track)
                        trackPendingPlaylistAdd = null
                    },
                    onCreateNewPlaylist = {
                        showCreatePlaylistDialog = true
                    }
                )
            }
        }

        trackPendingDetails?.let { track ->
            TrackDetailsBottomSheet(
                track = track,
                onDismiss = { trackPendingDetails = null },
                onPlay = { viewModel.playTrack(track, allTracks) },
                onEditTags = { trackPendingTagEdit = track },
                onTrimTrack = {
                    isNowPlayingOpen = false
                    navController.navigate(AudioTrimmerRoute(track.id)) { launchSingleTop = true }
                }
            )
        }

        trackPendingTagEdit?.let { track ->
            TagEditorDialog(
                track = track,
                onDismiss = { trackPendingTagEdit = null },
                onPickCustomArt = { uri -> viewModel.copyCustomAlbumArt(track.id, uri) },
                onAiCleanTags = { viewModel.aiCleanTrackTags(it) },
                onSave = { title, artist, album, genre, moodTag, bpm, year, trackNumber, customArtUri ->
                    viewModel.updateTrackMetadata(
                        trackId = track.id,
                        title = title,
                        artist = artist,
                        album = album,
                        genre = genre,
                        moodTag = moodTag,
                        bpm = bpm,
                        year = year,
                        trackNumber = trackNumber,
                        customArtUri = customArtUri
                    )
                    trackPendingTagEdit = null
                }
            )
        }

        if (showCreateSmartRuleDialog) {
            CreateSmartPlaylistDialog(
                onDismiss = { showCreateSmartRuleDialog = false },
                onCreate = { rule ->
                    viewModel.saveSmartPlaylistRule(rule)
                    showCreateSmartRuleDialog = false
                }
            )
        }

        if (showQueueSheet) {
            QueueBottomSheet(
                queue = playerState.queue,
                currentIndex = playerState.currentIndex,
                onDismiss = { showQueueSheet = false },
                onSelectIndex = viewModel::playQueueIndex
            )
        }
    }
}
