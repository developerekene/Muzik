package com.devekene.muzik.ui.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.devekene.muzik.ai.AiDjMixPlan
import com.devekene.muzik.ai.AiSmartDjEngine
import com.devekene.muzik.ai.CleanedTrackTags
import com.devekene.muzik.ai.MoodScannerEngine
import com.devekene.muzik.data.local.UserAudioPreferences
import com.devekene.muzik.data.model.AudioOutputDevice
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.model.BluetoothDeviceProfile
import com.devekene.muzik.data.model.BluetoothSyncState
import com.devekene.muzik.data.model.CategoryGroup
import com.devekene.muzik.data.model.DuplicateTrackGroup
import com.devekene.muzik.data.model.EqPreset
import com.devekene.muzik.data.model.EqualizerState
import com.devekene.muzik.data.model.FolderSummary
import com.devekene.muzik.data.model.HeadphoneAutoEqProfile
import com.devekene.muzik.data.model.LibraryTab
import com.devekene.muzik.data.model.ListeningStatsSummary
import com.devekene.muzik.data.model.MasteringProfile
import com.devekene.muzik.data.model.MoodScanProgress
import com.devekene.muzik.data.model.MuzikMood
import com.devekene.muzik.data.model.PlayerState
import com.devekene.muzik.data.model.PlaylistSummary
import com.devekene.muzik.data.model.RepeatModeState
import com.devekene.muzik.data.model.SleepTimerState
import com.devekene.muzik.data.model.SmartPlaylistRule
import com.devekene.muzik.data.model.SmartPlaylistSummary
import com.devekene.muzik.data.model.StemMixState
import com.devekene.muzik.data.model.TenBandEqState
import com.devekene.muzik.data.model.ThemeMode
import com.devekene.muzik.data.model.TrackBookmark
import com.devekene.muzik.data.model.VisualizerFrame
import com.devekene.muzik.data.model.VisualizerMode
import com.devekene.muzik.data.repository.BackupRestoreSummary
import com.devekene.muzik.data.repository.SmartPlaylistEngine
import com.devekene.muzik.playback.AudioEngineLocator
import com.devekene.muzik.playback.HeadphoneAutoEqCatalog
import com.devekene.muzik.playback.LrcLine
import com.devekene.muzik.playback.LrcParser
import com.devekene.muzik.playback.MuzikPlaybackService
import com.devekene.muzik.playback.TrimmedClipResult
import com.devekene.muzik.sync.SyncPlaybackCommand
import com.devekene.muzik.sync.SyncRole
import com.devekene.muzik.sync.SyncSessionState
import com.devekene.muzik.widget.MuzikWidgetUpdater
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class SearchResultsUi(
    val tracks: List<AudioTrack> = emptyList(),
    val artists: List<CategoryGroup> = emptyList(),
    val genres: List<CategoryGroup> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
)

data class SmartDjUiState(
    val isLoading: Boolean = false,
    val plan: AiDjMixPlan? = null,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class MuzikViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = AudioEngineLocator.getRepository(appContext)
    private val equalizerManager = AudioEngineLocator.getEqualizerManager()
    private val bluetoothManager = AudioEngineLocator.getBluetoothAudioManager(appContext)
    private val dspAudioProcessor = AudioEngineLocator.getDspAudioProcessor()
    private val localSyncManager = AudioEngineLocator.getLocalSyncManager(appContext)
    private val smartDjEngine = AiSmartDjEngine()
    private val moodScannerEngine = MoodScannerEngine(appContext)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var eqHydrated = false

    // Real playback session time accumulator for Muzik Replay analytics
    private var activeSessionTrack: AudioTrack? = null
    private var activeSessionAccumulatedMs: Long = 0L
    private var lastTickWallMs: Long = 0L

    val preferences: StateFlow<UserAudioPreferences> = repository.userPreferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserAudioPreferences())

    val rawAllTracks: StateFlow<List<AudioTrack>> = repository.rawAllTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTracks: StateFlow<List<AudioTrack>> = repository.allTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<AudioTrack>> = repository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteTracks: StateFlow<List<AudioTrack>> = repository.favoriteTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val losslessTracks: StateFlow<List<AudioTrack>> = repository.losslessTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smartPlaylists: StateFlow<List<SmartPlaylistSummary>> = repository.smartPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folderSummaries: StateFlow<List<FolderSummary>> = combine(rawAllTracks, preferences) { tracks, prefs ->
        SmartPlaylistEngine.computeFolderSummaries(tracks, prefs.excludedFolders)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val duplicateGroups: StateFlow<List<DuplicateTrackGroup>> = rawAllTracks
        .map { SmartPlaylistEngine.findDuplicateGroups(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tenBandEqState: StateFlow<TenBandEqState> = preferences
        .map { prefs ->
            TenBandEqState(
                isTenBandEnabled = prefs.tenBandEqEnabled,
                bandGainsDb = prefs.tenBandGainsDb,
                activeAutoEqId = prefs.activeAutoEqId
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TenBandEqState())

    private val _moodScanProgress = MutableStateFlow(MoodScanProgress())
    val moodScanProgress: StateFlow<MoodScanProgress> = _moodScanProgress.asStateFlow()

    val bluetoothProfiles: StateFlow<List<BluetoothDeviceProfile>> = repository.bluetoothProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val listeningStats: StateFlow<ListeningStatsSummary> = repository.listeningStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListeningStatsSummary())

    val equalizerState: StateFlow<EqualizerState> = equalizerManager.state
    val bluetoothState: StateFlow<BluetoothSyncState> = bluetoothManager.state
    val visualizerFrame: StateFlow<VisualizerFrame> = dspAudioProcessor.visualizerFrame
    val syncSessionState: StateFlow<SyncSessionState> = localSyncManager.state

    val artists: StateFlow<List<CategoryGroup>> = allTracks.map { tracks ->
        tracks.groupBy { it.artist }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (artist, list) ->
                val albumCount = list.map { it.album }.distinct().size
                CategoryGroup(
                    name = artist,
                    subtitle = "$albumCount ${if (albumCount == 1) "album" else "albums"} • ${list.size} ${if (list.size == 1) "track" else "tracks"}",
                    trackCount = list.size,
                    coverArtUri = list.firstNotNullOfOrNull { it.effectiveAlbumArtUri },
                    hasLossless = list.any { it.isLossless }
                )
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<CategoryGroup>> = allTracks.map { tracks ->
        tracks.groupBy { it.album }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (album, list) ->
                val primaryArtist = list.firstOrNull()?.artist ?: "Various Artists"
                CategoryGroup(
                    name = album,
                    subtitle = "$primaryArtist • ${list.size} ${if (list.size == 1) "track" else "tracks"}",
                    trackCount = list.size,
                    coverArtUri = list.firstNotNullOfOrNull { it.effectiveAlbumArtUri },
                    hasLossless = list.any { it.isLossless }
                )
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val genres: StateFlow<List<CategoryGroup>> = allTracks.map { tracks ->
        tracks.groupBy { it.genre }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (genre, list) ->
                CategoryGroup(
                    name = genre,
                    subtitle = "${list.size} ${if (list.size == 1) "track" else "tracks"}",
                    trackCount = list.size,
                    coverArtUri = list.firstNotNullOfOrNull { it.effectiveAlbumArtUri },
                    hasLossless = list.any { it.isLossless }
                )
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedLibraryTab = MutableStateFlow(LibraryTab.TRACKS)
    val selectedLibraryTab: StateFlow<LibraryTab> = _selectedLibraryTab.asStateFlow()

    val searchResults: StateFlow<SearchResultsUi> = combine(
        _searchQuery,
        allTracks,
        artists,
        genres,
        playlists
    ) { query, trackList, artistList, genreList, plList ->
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            SearchResultsUi()
        } else {
            SearchResultsUi(
                tracks = trackList.filter {
                    it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.album.lowercase().contains(q) ||
                        it.genre.lowercase().contains(q) ||
                        it.formatLabel.lowercase().contains(q)
                },
                artists = artistList.filter { it.name.lowercase().contains(q) },
                genres = genreList.filter { it.name.lowercase().contains(q) },
                playlists = plList.filter { it.name.lowercase().contains(q) }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SearchResultsUi())

    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private val _stemMixState = MutableStateFlow(StemMixState())
    val stemMixState: StateFlow<StemMixState> = _stemMixState.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private val _smartDjState = MutableStateFlow(SmartDjUiState())
    val smartDjState: StateFlow<SmartDjUiState> = _smartDjState.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val currentTrackLyricsRaw: StateFlow<String?> = _playerState
        .map { it.currentTrack?.id }
        .distinctUntilChanged()
        .flatMapLatest { trackId ->
            if (trackId == null) flowOf(null) else repository.observeLyricsForTrack(trackId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val currentTrackLrcLines: StateFlow<List<LrcLine>> = combine(
        currentTrackLyricsRaw,
        _playerState.map { it.durationMs }.distinctUntilChanged()
    ) { raw, durationMs ->
        LrcParser.parse(raw, durationMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentTrackBookmarks: StateFlow<List<TrackBookmark>> = _playerState
        .map { it.currentTrack?.id }
        .distinctUntilChanged()
        .flatMapLatest { trackId ->
            if (trackId == null) flowOf(emptyList()) else repository.observeBookmarksForTrack(trackId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        connectMediaController()
        observeSettingsAndPresets()
        observeBluetoothSyncEvents()
        observeLocalSyncCommands()
    }

    private fun observeSettingsAndPresets() {
        viewModelScope.launch {
            repository.eqPresets.collect { presets ->
                equalizerManager.setPresets(presets)
            }
        }
        viewModelScope.launch {
            repository.userPreferences.collect { prefs ->
                AudioEngineLocator.crossfadeDurationMs = prefs.crossfadeDurationMs
                dspAudioProcessor.updateReplayGain(prefs.replayGainEnabled, prefs.targetLufs)
                dspAudioProcessor.updateMasteringProfile(prefs.masteringProfile)
                dspAudioProcessor.updateTenBandEq(prefs.tenBandEqEnabled, prefs.tenBandGainsDb)
                bluetoothManager.updateSyncPreferences(
                    autoResumeOnConnect = prefs.bluetoothAutoResume,
                    autoEqOnBluetooth = prefs.bluetoothAutoEq,
                    bluetoothEqPresetName = prefs.bluetoothEqPresetName
                )
                _playerState.update {
                    it.copy(
                        crossfadeDurationMs = prefs.crossfadeDurationMs,
                        gaplessPlayback = prefs.gaplessPlayback
                    )
                }
                if (!eqHydrated) {
                    eqHydrated = true
                    equalizerManager.hydrateFromPreferences(
                        enabled = prefs.eqEnabled,
                        presetName = prefs.activeEqPresetName,
                        bandLevelsMb = prefs.customBandLevelsMb,
                        bassBoostStrength = prefs.bassBoostStrength,
                        virtualizerStrength = prefs.virtualizerStrength
                    )
                }
            }
        }
    }

    private fun observeBluetoothSyncEvents() {
        viewModelScope.launch {
            bluetoothManager.bluetoothConnectedEvents.collect { device ->
                val deviceKey = bluetoothManager.deviceKey(device)
                val profile = repository.getBluetoothProfile(deviceKey)
                val prefs = preferences.value

                if (profile != null) {
                    val preset = equalizerState.value.presets.firstOrNull { it.name == profile.eqPresetName }
                    if (preset != null) {
                        equalizerManager.applyPreset(preset)
                    }
                    equalizerManager.setBassBoost(profile.bassBoostStrength)
                    equalizerManager.setVirtualizer(profile.virtualizerStrength)
                    persistCurrentEqState()
                    bluetoothManager.applySafeVolumePercent(profile.targetVolumePercent)

                    if (profile.autoResume) {
                        val controller = mediaController
                        if (controller != null && controller.mediaItemCount > 0 && !controller.isPlaying) {
                            controller.play()
                        }
                    }
                    _statusBanner.value = "Applied ${device.name} profile (${profile.eqPresetName} • ${profile.targetVolumePercent}% vol)"
                } else {
                    val autoEqMatch = HeadphoneAutoEqCatalog.findBestMatchForDeviceName(device.name)
                    if (prefs.bluetoothAutoEq && autoEqMatch != null) {
                        applyAutoEqProfile(autoEqMatch)
                    } else if (prefs.bluetoothAutoEq) {
                        val targetPreset = equalizerState.value.presets
                            .firstOrNull { it.name == prefs.bluetoothEqPresetName }
                        if (targetPreset != null) {
                            applyEqPreset(targetPreset)
                        }
                    }
                    if (prefs.bluetoothAutoResume) {
                        val controller = mediaController
                        if (controller != null && controller.mediaItemCount > 0 && !controller.isPlaying) {
                            controller.play()
                        }
                    }
                    _statusBanner.value = if (autoEqMatch != null && prefs.bluetoothAutoEq) {
                        "AutoEQ calibrated for ${autoEqMatch.name}"
                    } else {
                        "Bluetooth synced with ${device.name}"
                    }
                }
            }
        }
    }

    private fun observeLocalSyncCommands() {
        viewModelScope.launch {
            localSyncManager.commands.collect { cmd ->
                val controller = mediaController ?: return@collect
                when (cmd) {
                    is SyncPlaybackCommand.LoadAndSyncTrack -> {
                        val syncedTrack = AudioTrack(
                            id = -9_000_000L - abs(cmd.localFile.name.hashCode().toLong()),
                            uriString = Uri.fromFile(cmd.localFile).toString(),
                            title = cmd.title,
                            artist = cmd.artist,
                            album = "Listen Together (Wi-Fi)",
                            genre = "Shared Session",
                            durationMs = cmd.durationMs,
                            albumArtUri = null,
                            mimeType = "audio/*",
                            formatLabel = cmd.formatLabel,
                            sampleRateHz = 44100,
                            bitrateKbps = 0,
                            isLossless = cmd.formatLabel.equals("FLAC", true) || cmd.formatLabel.equals("WAV", true),
                            isOfflineAvailable = true,
                            isFavorite = false,
                            lastPlayedAt = null,
                            playCount = 0,
                            dateAdded = System.currentTimeMillis()
                        )
                        val metadata = MediaMetadata.Builder()
                            .setTitle(syncedTrack.title)
                            .setArtist(syncedTrack.artist)
                            .setAlbumTitle(syncedTrack.album)
                            .build()
                        val item = MediaItem.Builder()
                            .setMediaId(syncedTrack.id.toString())
                            .setUri(syncedTrack.uriString)
                            .setMediaMetadata(metadata)
                            .build()

                        _playerState.update {
                            it.copy(
                                queue = listOf(syncedTrack),
                                currentTrack = syncedTrack,
                                currentIndex = 0,
                                playbackSpeed = cmd.playbackSpeed
                            )
                        }
                        controller.playbackParameters = PlaybackParameters(cmd.playbackSpeed, 1f)
                        controller.setMediaItems(listOf(item), 0, cmd.positionMs)
                        controller.prepare()
                        if (cmd.isPlaying) controller.play() else controller.pause()
                    }

                    is SyncPlaybackCommand.SyncTransport -> {
                        val drift = abs(controller.currentPosition - cmd.positionMs)
                        if (drift > 250L) {
                            controller.seekTo(cmd.positionMs)
                        }
                        if (abs(controller.playbackParameters.speed - cmd.playbackSpeed) > 0.02f) {
                            controller.playbackParameters = PlaybackParameters(cmd.playbackSpeed, 1f)
                        }
                        if (cmd.isPlaying && !controller.isPlaying) {
                            controller.play()
                        } else if (!cmd.isPlaying && controller.isPlaying) {
                            controller.pause()
                        }
                    }
                }
            }
        }
    }

    private fun connectMediaController() {
        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, MuzikPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val controller = future.get()
                    mediaController = controller
                    attachPlayerListener(controller)
                    syncPlayerStateFromController(controller)
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    private fun attachPlayerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncPlayerStateFromController(controller)
                if (isPlaying) {
                    lastTickWallMs = System.currentTimeMillis()
                    activeSessionTrack = _playerState.value.currentTrack
                    startPositionTicker()
                    val currentTrack = _playerState.value.currentTrack
                    if (currentTrack != null) {
                        viewModelScope.launch {
                            repository.recordTrackPlayed(currentTrack.id)
                        }
                    }
                } else {
                    positionTickerJob?.cancel()
                    flushListeningSession()
                    persistResumePositionIfNeeded()
                    dspAudioProcessor.resetVisualizerToIdle()
                }
                broadcastHostSyncIfActive()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                flushListeningSession()
                persistResumePositionIfNeeded()

                if (_sleepTimerState.value.isActive && _sleepTimerState.value.stopAtEndOfTrack &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                ) {
                    controller.pause()
                    _sleepTimerState.value = SleepTimerState()
                    _statusBanner.value = "Sleep timer paused playback at end of track"
                }

                syncPlayerStateFromController(controller)
                activeSessionTrack = _playerState.value.currentTrack
                lastTickWallMs = System.currentTimeMillis()

                val trackId = mediaItem?.mediaId?.toLongOrNull()
                if (trackId != null) {
                    viewModelScope.launch {
                        repository.recordTrackPlayed(trackId)
                    }
                }
                broadcastHostSyncIfActive()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncPlayerStateFromController(controller)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncPlayerStateFromController(controller)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncPlayerStateFromController(controller)
            }
        })
    }

    private fun flushListeningSession() {
        val track = activeSessionTrack
        val elapsed = activeSessionAccumulatedMs
        activeSessionAccumulatedMs = 0L
        if (track != null && elapsed >= 3000L) {
            viewModelScope.launch {
                repository.recordListeningSession(track, elapsed)
            }
        }
    }

    private fun persistResumePositionIfNeeded() {
        val state = _playerState.value
        val track = state.currentTrack ?: return
        if (track.rememberPosition || track.durationMs >= 10 * 60 * 1000L) {
            val pos = if (state.durationMs > 0L && state.positionMs > state.durationMs - 5000L) {
                0L
            } else {
                state.positionMs
            }
            viewModelScope.launch {
                repository.updateResumePosition(track.id, pos)
            }
        }
    }

    private fun syncPlayerStateFromController(controller: MediaController) {
        val mediaId = controller.currentMediaItem?.mediaId?.toLongOrNull()
        val currentQueue = _playerState.value.queue
        val matchedTrack = allTracks.value.firstOrNull { it.id == mediaId }
            ?: currentQueue.firstOrNull { it.id == mediaId }
            ?: _playerState.value.currentTrack

        val repeatModeState = when (controller.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatModeState.ALL
            Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
            else -> RepeatModeState.OFF
        }

        val controllerDuration = controller.duration.takeIf { it > 0L }
            ?: matchedTrack?.durationMs
            ?: 0L

        _playerState.update { state ->
            state.copy(
                currentTrack = matchedTrack,
                currentIndex = controller.currentMediaItemIndex,
                isPlaying = controller.isPlaying,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controllerDuration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = repeatModeState,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                playbackSpeed = controller.playbackParameters.speed,
                playbackPitch = controller.playbackParameters.pitch
            )
        }
        MuzikWidgetUpdater.updateWidgets(
            context = appContext,
            title = matchedTrack?.title,
            artist = matchedTrack?.artist,
            isPlaying = controller.isPlaying
        )
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                mediaController?.let { controller ->
                    if (controller.isPlaying) {
                        val delta = (now - lastTickWallMs).coerceIn(0L, 1500L)
                        activeSessionAccumulatedMs += delta
                        if (activeSessionAccumulatedMs >= 15_000L) {
                            flushListeningSession()
                        }
                    }
                    lastTickWallMs = now

                    val dur = controller.duration.takeIf { it > 0L }
                        ?: _playerState.value.currentTrack?.durationMs
                        ?: 0L
                    _playerState.update {
                        it.copy(
                            positionMs = controller.currentPosition.coerceAtLeast(0L),
                            durationMs = dur,
                            isPlaying = controller.isPlaying
                        )
                    }
                }
                delay(250L)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectLibraryTab(tab: LibraryTab) {
        _selectedLibraryTab.value = tab
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun showStatusMessage(message: String) {
        _statusBanner.value = message
    }

    fun scanDeviceLibrary() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            val count = runCatching { repository.scanDeviceLibrary() }.getOrDefault(0)
            _isScanning.value = false
            _statusBanner.value = if (count > 0) {
                "Synced $count local offline audio tracks"
            } else {
                "No local audio files found in MediaStore. Import files from device storage."
            }
        }
    }

    fun importDocumentUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isScanning.value = true
            val imported = repository.importDocumentUris(uris)
            _isScanning.value = false
            if (imported.isNotEmpty()) {
                _statusBanner.value = "Imported ${imported.size} offline audio ${if (imported.size == 1) "file" else "files"}"
                if (_playerState.value.currentTrack == null) {
                    playQueue(imported, 0)
                }
            }
        }
    }

    fun playTrack(track: AudioTrack, queueContext: List<AudioTrack> = allTracks.value) {
        val queue = if (queueContext.any { it.id == track.id }) queueContext else listOf(track) + queueContext
        val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playQueue(queue, startIndex)
    }

    fun playQueue(tracks: List<AudioTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val controller = mediaController ?: return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val startTrack = tracks[safeIndex]
        val startPosMs = if (startTrack.rememberPosition && startTrack.resumePositionMs > 3000L &&
            startTrack.resumePositionMs < (startTrack.durationMs - 5000L).coerceAtLeast(0L)
        ) {
            startTrack.resumePositionMs
        } else 0L

        val mediaItems = tracks.map { track ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setGenre(track.genre)
                .apply {
                    track.effectiveAlbumArtUri?.let { setArtworkUri(Uri.parse(it)) }
                }
                .build()
            MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri(track.uriString)
                .setMimeType(track.mimeType)
                .setMediaMetadata(metadata)
                .build()
        }

        _playerState.update {
            it.copy(
                queue = tracks,
                currentTrack = startTrack,
                currentIndex = safeIndex
            )
        }

        controller.volume = 1f
        controller.shuffleModeEnabled = shuffle
        controller.setMediaItems(mediaItems, safeIndex, startPosMs)
        controller.prepare()
        controller.play()

        if (startPosMs > 3000L) {
            _statusBanner.value = "Resumed \"${startTrack.title}\" from saved bookmark position"
        }
        broadcastHostSyncIfActive()
    }

    fun addToQueue(track: AudioTrack) {
        val controller = mediaController ?: return
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setGenre(track.genre)
            .apply {
                track.effectiveAlbumArtUri?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uriString)
            .setMimeType(track.mimeType)
            .setMediaMetadata(metadata)
            .build()

        if (controller.mediaItemCount == 0) {
            playQueue(listOf(track), 0)
        } else {
            controller.addMediaItem(mediaItem)
            _playerState.update { it.copy(queue = it.queue + track) }
            _statusBanner.value = "Added \"${track.title}\" to Up Next"
        }
    }

    fun playQueueIndex(index: Int) {
        val controller = mediaController ?: return
        if (index in 0 until controller.mediaItemCount) {
            controller.seekTo(index, 0L)
            controller.play()
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            val fallbackQueue = recentlyPlayed.value.ifEmpty { allTracks.value }
            if (fallbackQueue.isNotEmpty()) {
                playQueue(fallbackQueue, 0)
            }
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.volume = 1f
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(safePos)
        _playerState.update { it.copy(positionMs = safePos) }
        broadcastHostSyncIfActive()
    }

    fun skipNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (controller.mediaItemCount > 0) {
            controller.seekTo(0, 0L)
        }
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else {
            controller.seekTo(0L)
        }
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        controller.shuffleModeEnabled = !controller.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        controller.repeatMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleFavorite(track: AudioTrack) {
        val newValue = !track.isFavorite
        viewModelScope.launch {
            repository.toggleFavorite(track.id, newValue)
            _playerState.update { state ->
                val updatedCurrent = if (state.currentTrack?.id == track.id) {
                    state.currentTrack.copy(isFavorite = newValue)
                } else state.currentTrack
                val updatedQueue = state.queue.map {
                    if (it.id == track.id) it.copy(isFavorite = newValue) else it
                }
                state.copy(currentTrack = updatedCurrent, queue = updatedQueue)
            }
        }
    }

    fun deleteTrackFromLibrary(track: AudioTrack) {
        viewModelScope.launch {
            repository.deleteTrack(track.id)
            _statusBanner.value = "Removed \"${track.title}\" from Muzik library"
        }
    }

    // --- Feature 1: Per-Device Bluetooth Profiles ---
    fun bluetoothDeviceKey(device: AudioOutputDevice): String = bluetoothManager.deviceKey(device)
    fun currentMediaVolumePercent(): Int = bluetoothManager.getCurrentVolumePercent()

    fun saveBluetoothProfile(
        device: AudioOutputDevice,
        eqPresetName: String,
        bassBoostStrength: Int,
        virtualizerStrength: Int,
        targetVolumePercent: Int,
        autoResume: Boolean
    ) {
        val key = bluetoothManager.deviceKey(device)
        val profile = BluetoothDeviceProfile(
            deviceKey = key,
            deviceName = device.name,
            eqPresetName = eqPresetName,
            bassBoostStrength = bassBoostStrength,
            virtualizerStrength = virtualizerStrength,
            targetVolumePercent = targetVolumePercent.coerceIn(10, 100),
            autoResume = autoResume
        )
        viewModelScope.launch {
            repository.saveBluetoothProfile(profile)
            _statusBanner.value = "Saved EQ & volume profile for ${device.name}"
        }
    }

    fun deleteBluetoothProfile(deviceKey: String) {
        viewModelScope.launch {
            repository.deleteBluetoothProfile(deviceKey)
            _statusBanner.value = "Removed saved Bluetooth device profile"
        }
    }

    // --- Feature 2: Synced Lyrics (LRC) ---
    fun saveLyricsForCurrentTrack(rawLrc: String) {
        val track = _playerState.value.currentTrack ?: return
        viewModelScope.launch {
            if (rawLrc.isBlank()) {
                repository.deleteTrackLyrics(track.id)
                _statusBanner.value = "Cleared lyrics for \"${track.title}\""
            } else {
                repository.saveTrackLyrics(track.id, rawLrc)
                _statusBanner.value = "Saved synced lyrics for \"${track.title}\""
            }
        }
    }

    fun importLrcFileForCurrentTrack(uri: Uri) {
        val track = _playerState.value.currentTrack ?: return
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (!content.isNullOrBlank()) {
                repository.saveTrackLyrics(track.id, content)
                _statusBanner.value = "Imported synced lyrics for \"${track.title}\""
            } else {
                _statusBanner.value = "Could not read lyrics file."
            }
        }
    }

    // --- Feature 3: Real-Time Audio Stem Splitter ---
    fun updateStemGain(stem: String, gain: Float) {
        val clamped = gain.coerceIn(0f, 1.5f)
        _stemMixState.update { s ->
            when (stem) {
                "vocals" -> s.copy(vocalsGain = clamped, activePresetLabel = "Custom")
                "drums" -> s.copy(drumsGain = clamped, activePresetLabel = "Custom")
                "bass" -> s.copy(bassGain = clamped, activePresetLabel = "Custom")
                "instruments" -> s.copy(instrumentsGain = clamped, activePresetLabel = "Custom")
                else -> s
            }
        }
        dspAudioProcessor.updateStemMix(_stemMixState.value)
    }

    fun toggleStemMute(stem: String) {
        _stemMixState.update { s ->
            when (stem) {
                "vocals" -> s.copy(vocalsMuted = !s.vocalsMuted, activePresetLabel = "Custom")
                "drums" -> s.copy(drumsMuted = !s.drumsMuted, activePresetLabel = "Custom")
                "bass" -> s.copy(bassMuted = !s.bassMuted, activePresetLabel = "Custom")
                "instruments" -> s.copy(instrumentsMuted = !s.instrumentsMuted, activePresetLabel = "Custom")
                else -> s
            }
        }
        dspAudioProcessor.updateStemMix(_stemMixState.value)
    }

    fun toggleStemSolo(stem: String) {
        _stemMixState.update { s ->
            s.copy(
                soloStem = if (s.soloStem == stem) null else stem,
                activePresetLabel = "Custom"
            )
        }
        dspAudioProcessor.updateStemMix(_stemMixState.value)
    }

    fun applyStemPreset(presetName: String) {
        val next = when (presetName) {
            "Karaoke" -> StemMixState(
                vocalsGain = 0.05f, drumsGain = 1.05f, bassGain = 1.05f, instrumentsGain = 1.15f,
                vocalsMuted = true, activePresetLabel = "Karaoke"
            )
            "Vocals Only" -> StemMixState(
                vocalsGain = 1.25f, soloStem = "vocals", activePresetLabel = "Vocals Only"
            )
            "Bass & Drums" -> StemMixState(
                vocalsGain = 0f, vocalsMuted = true, drumsGain = 1.2f, bassGain = 1.25f,
                instrumentsGain = 0.2f, activePresetLabel = "Bass & Drums"
            )
            "Instrumental" -> StemMixState(
                vocalsGain = 0f, vocalsMuted = true, drumsGain = 1f, bassGain = 1f,
                instrumentsGain = 1.15f, activePresetLabel = "Instrumental"
            )
            else -> StemMixState(activePresetLabel = "Full Mix")
        }
        _stemMixState.value = next
        dspAudioProcessor.updateStemMix(next)
    }

    fun toggleKaraokeMode() {
        if (_stemMixState.value.isKaraokeActive) {
            applyStemPreset("Full Mix")
            _statusBanner.value = "Vocals restored (Full Mix)"
        } else {
            applyStemPreset("Karaoke")
            _statusBanner.value = "Karaoke Mode active — vocals reduced"
        }
    }

    // --- Feature 4: AI Smart DJ Mixes ---
    fun generateSmartDjMix(moodPreset: String, customPrompt: String) {
        if (_smartDjState.value.isLoading) return
        viewModelScope.launch {
            _smartDjState.value = SmartDjUiState(isLoading = true)
            try {
                val plan = smartDjEngine.curateOfflineMix(
                    moodPreset = moodPreset,
                    customPrompt = customPrompt,
                    libraryTracks = allTracks.value,
                    availableEqPresetNames = equalizerState.value.presets.map { it.name }
                )
                _smartDjState.value = SmartDjUiState(isLoading = false, plan = plan)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _smartDjState.value = SmartDjUiState(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Failed to curate Smart DJ mix."
                )
            }
        }
    }

    fun playSmartDjMix(plan: AiDjMixPlan) {
        if (plan.orderedTracks.isEmpty()) return
        setCrossfadeDurationMs(plan.recommendedCrossfadeMs)
        equalizerState.value.presets.firstOrNull {
            it.name.equals(plan.recommendedEqPreset, ignoreCase = true)
        }?.let { applyEqPreset(it) }
        playQueue(plan.orderedTracks, 0)
        _statusBanner.value = "Now playing AI DJ Mix: ${plan.mixTitle}"
    }

    fun saveSmartDjMixAsPlaylist(plan: AiDjMixPlan) {
        if (plan.orderedTracks.isEmpty()) return
        viewModelScope.launch {
            repository.createPlaylistWithTracks(
                name = plan.mixTitle,
                description = "${plan.subtitle} • ${plan.djNotes}",
                trackIds = plan.orderedTracks.map { it.id }
            )
            _statusBanner.value = "Saved \"${plan.mixTitle}\" to Playlists"
        }
    }

    // --- Feature 6 & 7: Visualizer, ReplayGain & Mastering ---
    fun setReplayGain(enabled: Boolean, targetLufs: Float) {
        viewModelScope.launch { repository.setReplayGain(enabled, targetLufs) }
    }

    fun setMasteringProfile(profile: MasteringProfile) {
        viewModelScope.launch { repository.setMasteringProfile(profile) }
    }

    fun setVisualizerMode(mode: VisualizerMode) {
        viewModelScope.launch { repository.setVisualizerMode(mode) }
    }

    fun cycleVisualizerMode() {
        val modes = VisualizerMode.entries
        val next = modes[(modes.indexOf(preferences.value.visualizerMode) + 1) % modes.size]
        setVisualizerMode(next)
    }

    fun setAlbumAdaptiveTheme(enabled: Boolean) {
        viewModelScope.launch { repository.setAlbumAdaptiveTheme(enabled) }
    }

    // --- Feature 9: Sleep Timer, Speed/Pitch & Bookmarks ---
    fun startSleepTimer(minutes: Int, stopAtEndOfTrack: Boolean) {
        sleepTimerJob?.cancel()
        mediaController?.volume = 1f

        if (stopAtEndOfTrack) {
            _sleepTimerState.value = SleepTimerState(
                isActive = true,
                stopAtEndOfTrack = true
            )
            _statusBanner.value = "Sleep timer set for end of current track"
            return
        }

        val totalMs = (minutes.coerceIn(1, 180) * 60_000L)
        _sleepTimerState.value = SleepTimerState(
            isActive = true,
            remainingMs = totalMs,
            totalMs = totalMs,
            stopAtEndOfTrack = false,
            isFadingOut = false
        )
        _statusBanner.value = "Sleep timer started for ${minutes}m with 10s gentle fade-out"

        sleepTimerJob = viewModelScope.launch {
            var remaining = totalMs
            while (remaining > 0L && isActive) {
                delay(1000L)
                remaining = (remaining - 1000L).coerceAtLeast(0L)
                val fading = remaining in 1L..10_000L
                if (fading) {
                    val vol = (remaining / 10_000f).coerceIn(0.05f, 1f)
                    mediaController?.volume = vol
                }
                _sleepTimerState.value = SleepTimerState(
                    isActive = true,
                    remainingMs = remaining,
                    totalMs = totalMs,
                    stopAtEndOfTrack = false,
                    isFadingOut = fading
                )
            }
            if (isActive) {
                mediaController?.pause()
                mediaController?.volume = 1f
                _sleepTimerState.value = SleepTimerState()
                _statusBanner.value = "Sleep timer faded out and paused playback"
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        mediaController?.volume = 1f
        _sleepTimerState.value = SleepTimerState()
    }

    fun setPlaybackSpeedAndPitch(speed: Float, pitch: Float) {
        val s = speed.coerceIn(0.5f, 2.0f)
        val p = pitch.coerceIn(0.75f, 1.25f)
        mediaController?.playbackParameters = PlaybackParameters(s, p)
        _playerState.update { it.copy(playbackSpeed = s, playbackPitch = p) }
        broadcastHostSyncIfActive()
    }

    fun toggleRememberPositionForCurrentTrack(remember: Boolean) {
        val track = _playerState.value.currentTrack ?: return
        viewModelScope.launch {
            repository.setRememberPosition(track.id, remember)
            if (remember) {
                repository.updateResumePosition(track.id, _playerState.value.positionMs)
            }
            _playerState.update { state ->
                val updated = state.currentTrack?.takeIf { it.id == track.id }?.copy(rememberPosition = remember)
                state.copy(currentTrack = updated ?: state.currentTrack)
            }
        }
    }

    fun addBookmarkForCurrentTrack(label: String) {
        val track = _playerState.value.currentTrack ?: return
        val pos = _playerState.value.positionMs
        viewModelScope.launch {
            repository.addBookmark(track.id, pos, label)
            _statusBanner.value = "Bookmark saved at ${pos / 1000}s"
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { repository.deleteBookmark(bookmarkId) }
    }

    // --- Feature 10: Local Wi-Fi Listen Together Sync ---
    fun startHostSyncSession(roomName: String) {
        val p = _playerState.value
        localSyncManager.startHosting(
            roomName = roomName,
            initialTrack = p.currentTrack,
            positionMs = p.positionMs,
            isPlaying = p.isPlaying,
            speed = p.playbackSpeed
        )
    }

    fun startSyncDiscovery() {
        localSyncManager.startDiscovery()
    }

    fun joinSyncSession(hostIp: String, port: Int, label: String) {
        localSyncManager.joinRoom(hostIp, port, label)
    }

    fun stopSyncSession() {
        localSyncManager.stopSession()
    }

    private fun broadcastHostSyncIfActive() {
        if (localSyncManager.state.value.role != SyncRole.HOST) return
        val p = _playerState.value
        localSyncManager.updateHostPlaybackState(
            track = p.currentTrack,
            positionMs = mediaController?.currentPosition?.coerceAtLeast(0L) ?: p.positionMs,
            isPlaying = mediaController?.isPlaying ?: p.isPlaying,
            playbackSpeed = p.playbackSpeed
        )
    }

    // --- Playlists & EQ ---
    fun createPlaylist(name: String, description: String = "", initialTrack: AudioTrack? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createPlaylist(name, description)
            if (initialTrack != null) {
                repository.addTrackToPlaylist(id, initialTrack.id)
            }
            _statusBanner.value = "Created playlist \"$name\""
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, playlistName: String, track: AudioTrack) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track.id)
            _statusBanner.value = "Added to \"$playlistName\""
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<AudioTrack>> =
        repository.observePlaylistTracks(playlistId)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun cycleLightDarkTheme() {
        val next = if (preferences.value.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        setThemeMode(next)
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setUseDynamicColor(enabled) }
    }

    fun setEqEnabled(enabled: Boolean) {
        equalizerManager.setEnabled(enabled)
        persistCurrentEqState()
    }

    fun setEqBandLevel(bandIndex: Int, levelMb: Int) {
        equalizerManager.setBandLevel(bandIndex, levelMb)
        persistCurrentEqState()
    }

    fun setBassBoost(strength: Int) {
        equalizerManager.setBassBoost(strength)
        persistCurrentEqState()
    }

    fun setVirtualizer(strength: Int) {
        equalizerManager.setVirtualizer(strength)
        persistCurrentEqState()
    }

    fun applyEqPreset(preset: EqPreset) {
        equalizerManager.applyPreset(preset)
        persistCurrentEqState()
    }

    fun saveCustomEqPreset(name: String) {
        if (name.isBlank()) return
        val eq = equalizerManager.state.value
        viewModelScope.launch {
            repository.saveCustomEqPreset(
                name = name,
                bandLevelsMb = eq.bands.map { it.levelMb },
                bassBoostStrength = eq.bassBoostStrength,
                virtualizerStrength = eq.virtualizerStrength
            )
            val savedPreset = repository.eqPresets.first().firstOrNull { it.name == name.trim() }
            if (savedPreset != null) {
                equalizerManager.applyPreset(savedPreset)
                persistCurrentEqState()
            }
            _statusBanner.value = "Saved EQ preset \"$name\""
        }
    }

    fun deleteCustomEqPreset(preset: EqPreset) {
        if (preset.isBuiltIn) return
        viewModelScope.launch {
            repository.deleteCustomEqPreset(preset.id)
        }
    }

    private fun persistCurrentEqState() {
        val eq = equalizerManager.state.value
        viewModelScope.launch {
            repository.saveEqSettings(
                enabled = eq.isEnabled,
                presetName = eq.activePresetName,
                bandLevelsMb = eq.bands.map { it.levelMb },
                bassBoost = eq.bassBoostStrength,
                virtualizer = eq.virtualizerStrength
            )
        }
    }

    fun setCrossfadeDurationMs(durationMs: Int) {
        viewModelScope.launch { repository.setCrossfadeDurationMs(durationMs) }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch { repository.setGaplessPlayback(enabled) }
    }

    fun setBluetoothAutoResume(enabled: Boolean) {
        viewModelScope.launch { repository.setBluetoothAutoResume(enabled) }
    }

    fun setBluetoothAutoEq(enabled: Boolean, presetName: String) {
        viewModelScope.launch { repository.setBluetoothAutoEq(enabled, presetName) }
    }

    fun refreshBluetoothDevices() {
        bluetoothManager.refreshDevices(emitConnectEvent = false)
    }

    fun pausePlayback() {
        mediaController?.pause()
    }

    // --- Feature 11: Dedicated Moods Scanner & Random Mood Playback ---
    fun playRandomTrackForMood(mood: MuzikMood) {
        val matching = allTracks.value.filter { it.resolvedMood == mood }
        if (matching.isEmpty()) {
            _statusBanner.value = "No songs tagged as ${mood.label} yet — tap Scan Offline in Moods!"
            return
        }
        val currentId = _playerState.value.currentTrack?.id
        val pool = if (matching.size > 1) matching.filter { it.id != currentId }.ifEmpty { matching } else matching
        val chosen = pool.random()
        val remaining = matching.filter { it.id != chosen.id }.shuffled()
        val moodQueue = listOf(chosen) + remaining
        playQueue(moodQueue, 0, shuffle = false)
        _statusBanner.value = "${mood.label} Mood: Playing \"${chosen.title}\""
    }

    fun scanAllLocalMoods() {
        if (_moodScanProgress.value.isScanning) return
        val tracks = allTracks.value
        if (tracks.isEmpty()) {
            _statusBanner.value = "Scan or import local audio files first."
            return
        }
        viewModelScope.launch {
            _moodScanProgress.value = MoodScanProgress(
                isScanning = true,
                scannedCount = 0,
                totalCount = tracks.size,
                statusMessage = "Analyzing acoustic energy, tempo & mood…"
            )
            try {
                tracks.forEachIndexed { idx, track ->
                    val result = moodScannerEngine.analyzeTrackLocally(track)
                    repository.updateTrackMoodAndBpm(track.id, result.mood.id, result.bpm)
                    _moodScanProgress.value = MoodScanProgress(
                        isScanning = true,
                        scannedCount = idx + 1,
                        totalCount = tracks.size,
                        statusMessage = "Tagged ${idx + 1}/${tracks.size}: ${track.title} → ${result.mood.label}"
                    )
                }
                _moodScanProgress.value = MoodScanProgress(
                    isScanning = false,
                    scannedCount = tracks.size,
                    totalCount = tracks.size,
                    statusMessage = "Assigned moods & BPM to all ${tracks.size} local songs!"
                )
                _statusBanner.value = "Mood scan complete for ${tracks.size} songs"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _moodScanProgress.value = MoodScanProgress(
                    isScanning = false,
                    statusMessage = e.localizedMessage ?: "Mood scan interrupted."
                )
            }
        }
    }

    fun refineMoodsWithAi() {
        if (_moodScanProgress.value.isScanning) return
        val tracks = allTracks.value
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            _moodScanProgress.value = MoodScanProgress(
                isScanning = true,
                scannedCount = 0,
                totalCount = tracks.size.coerceAtMost(40),
                statusMessage = "Deep AI mood & BPM analysis in progress…"
            )
            try {
                val refined = moodScannerEngine.refineMoodsWithAi(tracks)
                refined.forEach { res ->
                    repository.updateTrackMoodAndBpm(res.trackId, res.mood.id, res.bpm)
                }
                _moodScanProgress.value = MoodScanProgress(
                    isScanning = false,
                    scannedCount = refined.size,
                    totalCount = refined.size,
                    statusMessage = "AI refined moods for ${refined.size} tracks!"
                )
                _statusBanner.value = "AI refined moods & BPM for ${refined.size} tracks"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _moodScanProgress.value = MoodScanProgress(
                    isScanning = false,
                    statusMessage = e.localizedMessage ?: "AI Mood Refine unavailable offline."
                )
                _statusBanner.value = "AI Mood Refine failed — try Scan Offline anytime."
            }
        }
    }

    fun reassignTrackMood(track: AudioTrack, mood: MuzikMood) {
        viewModelScope.launch {
            repository.updateTrackMoodAndBpm(track.id, mood.id, track.bpm)
            _statusBanner.value = "Moved \"${track.title}\" to ${mood.label}"
        }
    }

    // --- Feature 3: ID3 Tag Editor & Custom Cover Art ---
    fun updateTrackMetadata(
        trackId: Long,
        title: String,
        artist: String,
        album: String,
        genre: String,
        moodTag: String,
        bpm: Int,
        year: Int,
        trackNumber: Int,
        customArtUri: String?
    ) {
        viewModelScope.launch {
            repository.updateTrackMetadata(
                trackId = trackId,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                moodTag = moodTag,
                bpm = bpm,
                trackYear = year,
                trackNumber = trackNumber,
                customAlbumArtUri = customArtUri
            )
            _statusBanner.value = "Updated tags for \"$title\""
        }
    }

    suspend fun copyCustomAlbumArt(trackId: Long, uri: Uri): String? =
        repository.copyCustomAlbumArtToInternal(appContext, trackId, uri)

    suspend fun aiCleanTrackTags(track: AudioTrack): Result<CleanedTrackTags> =
        runCatching { moodScannerEngine.cleanTrackTagsWithAi(track) }

    // --- Feature 4: 10-Band Parametric EQ & Headphone AutoEQ ---
    fun setTenBandEqEnabled(enabled: Boolean) {
        val curr = tenBandEqState.value
        dspAudioProcessor.updateTenBandEq(enabled, curr.bandGainsDb)
        viewModelScope.launch {
            repository.setTenBandEq(enabled, curr.bandGainsDb, curr.activeAutoEqId)
        }
    }

    fun setTenBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in 0..9) return
        val curr = tenBandEqState.value
        val updated = curr.bandGainsDb.toMutableList().apply {
            while (size < 10) add(0f)
            this[bandIndex] = gainDb.coerceIn(-12f, 12f)
        }
        dspAudioProcessor.updateTenBandEq(true, updated)
        viewModelScope.launch {
            repository.setTenBandEq(true, updated, null)
        }
    }

    fun applyAutoEqProfile(profile: HeadphoneAutoEqProfile) {
        dspAudioProcessor.updateTenBandEq(true, profile.tenBandGainsDb)
        equalizerManager.setBassBoost(profile.bassBoostStrength)
        equalizerManager.setVirtualizer(profile.virtualizerStrength)
        persistCurrentEqState()
        viewModelScope.launch {
            repository.setTenBandEq(true, profile.tenBandGainsDb, profile.id)
        }
        _statusBanner.value = "Applied AutoEQ profile: ${profile.name}"
    }

    fun resetTenBandEqFlat() {
        val flat = List(10) { 0f }
        dspAudioProcessor.updateTenBandEq(tenBandEqState.value.isTenBandEnabled, flat)
        viewModelScope.launch {
            repository.setTenBandEq(tenBandEqState.value.isTenBandEnabled, flat, "studio_flat_ref")
        }
    }

    // --- Feature 5: Trimmed Audio Clip Import ---
    fun addTrimmedClipToLibrary(result: TrimmedClipResult, title: String, isRingtone: Boolean) {
        viewModelScope.launch {
            repository.addAiGeneratedTrack(
                uriString = result.uriString,
                title = title,
                genre = if (isRingtone) "Ringtone" else "Trimmed Clip",
                durationMs = result.durationMs,
                formatLabel = "WAV",
                mimeType = "audio/wav",
                folderPath = if (isRingtone) "Ringtones" else "Muzik Clips"
            )
            _statusBanner.value = if (isRingtone) {
                "Saved ringtone to ${result.displayLocation}"
            } else {
                "Saved trimmed clip to ${result.displayLocation}"
            }
        }
    }

    // --- Feature 7: Folder Whitelist/Blacklist, Min Duration & Duplicates ---
    fun toggleFolderExcluded(folderPath: String) {
        viewModelScope.launch { repository.toggleExcludedFolder(folderPath) }
    }

    fun setMinDurationFilterSec(seconds: Int) {
        viewModelScope.launch { repository.setMinDurationFilterSec(seconds) }
    }

    fun removeDuplicateTracks(trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteTracks(trackIds)
            _statusBanner.value = "Cleaned ${trackIds.size} lower-quality duplicate ${if (trackIds.size == 1) "track" else "tracks"}"
        }
    }

    // --- Feature 8: Smart Dynamic Playlists ---
    fun saveSmartPlaylistRule(rule: SmartPlaylistRule) {
        viewModelScope.launch {
            repository.saveSmartPlaylistRule(rule)
            _statusBanner.value = "Created Smart Playlist \"${rule.name}\""
        }
    }

    fun deleteSmartPlaylistRule(ruleId: Long) {
        viewModelScope.launch {
            repository.deleteSmartPlaylistRule(ruleId)
            _statusBanner.value = "Removed custom smart playlist"
        }
    }

    // --- Feature 10: One-Tap Portable Backup & Restore ---
    suspend fun getBackupPreview(): BackupRestoreSummary =
        repository.getBackupStatsPreview(appContext)

    suspend fun exportBackupToUri(uri: Uri): Result<BackupRestoreSummary> =
        runCatching { repository.exportBackupToUri(appContext, uri) }

    suspend fun importBackupFromUri(uri: Uri): Result<BackupRestoreSummary> =
        runCatching { repository.importBackupFromUri(appContext, uri) }

    override fun onCleared() {
        flushListeningSession()
        persistResumePositionIfNeeded()
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
