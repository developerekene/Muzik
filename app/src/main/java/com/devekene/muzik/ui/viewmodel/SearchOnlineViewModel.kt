package com.devekene.muzik.ui.viewmodel

import android.app.Application
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.devekene.muzik.data.model.AudioTrack
import com.devekene.muzik.data.online.OnlineMusicRepository
import com.devekene.muzik.data.online.OnlineTrackResult
import com.devekene.muzik.playback.AudioEngineLocator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchOnlineMode(val label: String) {
    SEARCH_NAME("Search Song"),
    PASTE_URL("Paste URL")
}

data class SearchOnlineUiState(
    val mode: SearchOnlineMode = SearchOnlineMode.SEARCH_NAME,
    val searchQuery: String = "",
    val urlInput: String = "",
    val customTitle: String = "",
    val customArtist: String = "",
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<OnlineTrackResult> = emptyList(),
    val downloadProgressById: Map<String, Float> = emptyMap(),
    val downloadedTracksById: Map<String, AudioTrack> = emptyMap(),
    val isDownloadingUrl: Boolean = false,
    val urlDownloadProgress: Float = 0f,
    val previewingTrackId: String? = null,
    val isPreviewLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class SearchOnlineViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val onlineRepository = OnlineMusicRepository(appContext)
    private val localRepository = AudioEngineLocator.getRepository(appContext)

    private val _uiState = MutableStateFlow(SearchOnlineUiState())
    val uiState: StateFlow<SearchOnlineUiState> = _uiState.asStateFlow()

    val downloadedLibraryTracks: StateFlow<List<AudioTrack>> = localRepository.allTracks
        .map { tracks ->
            tracks.filter {
                it.folderPath.contains("Muzik Downloads", ignoreCase = true) ||
                    it.album.equals("Muzik Downloads", ignoreCase = true)
            }.sortedByDescending { it.dateAdded }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var previewPlayer: MediaPlayer? = null

    fun selectMode(mode: SearchOnlineMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, errorMessage = null) }
    }

    fun updateUrlInput(url: String) {
        _uiState.update { it.copy(urlInput = url, errorMessage = null) }
    }

    fun updateCustomTitle(title: String) {
        _uiState.update { it.copy(customTitle = title) }
    }

    fun updateCustomArtist(artist: String) {
        _uiState.update { it.copy(customArtist = artist) }
    }

    fun searchSongs(overrideQuery: String? = null) {
        val query = (overrideQuery ?: _uiState.value.searchQuery).trim()
        if (query.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a song name, artist, or paste an audio URL.") }
            return
        }

        // If the user pasted a direct URL into the search box, seamlessly route to Paste URL download
        if (OnlineMusicRepository.looksLikeUrl(query)) {
            _uiState.update {
                it.copy(
                    mode = SearchOnlineMode.PASTE_URL,
                    urlInput = query,
                    errorMessage = null
                )
            }
            downloadFromPastedUrl()
            return
        }

        stopPreview()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    searchQuery = query,
                    isSearching = true,
                    hasSearched = true,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val tracks = onlineRepository.searchSongs(query)
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        results = tracks,
                        errorMessage = if (tracks.isEmpty()) {
                            "No downloadable songs found for \"$query\". Try another song name or paste a direct audio URL."
                        } else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = e.localizedMessage ?: "Search failed. Check your internet connection."
                    )
                }
            }
        }
    }

    fun downloadSearchResult(
        track: OnlineTrackResult,
        onSavedToLibrary: (AudioTrack) -> Unit = {}
    ) {
        if (_uiState.value.downloadProgressById.containsKey(track.id)) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadProgressById = it.downloadProgressById + (track.id to 0.05f),
                    errorMessage = null,
                    statusMessage = "Downloading \"${track.title}\" as MP3…"
                )
            }
            try {
                val downloaded = onlineRepository.downloadTrackAsMp3(track) { progress ->
                    _uiState.update {
                        it.copy(downloadProgressById = it.downloadProgressById + (track.id to progress))
                    }
                }
                val savedTrack = localRepository.addLocalAudioTrack(
                    uriString = downloaded.uriString,
                    title = downloaded.title,
                    artist = downloaded.artist,
                    album = downloaded.album,
                    genre = downloaded.genre,
                    durationMs = downloaded.durationMs,
                    albumArtUri = downloaded.localArtworkUri,
                    formatLabel = downloaded.formatLabel,
                    mimeType = downloaded.mimeType,
                    fileSizeBytes = downloaded.fileSizeBytes,
                    folderPath = "Music/Muzik Downloads"
                )
                _uiState.update {
                    it.copy(
                        downloadProgressById = it.downloadProgressById - track.id,
                        downloadedTracksById = it.downloadedTracksById + (track.id to savedTrack),
                        statusMessage = "Saved \"${downloaded.title}\" as MP3 to ${downloaded.displayLocation}"
                    )
                }
                onSavedToLibrary(savedTrack)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        downloadProgressById = it.downloadProgressById - track.id,
                        errorMessage = e.localizedMessage ?: "Could not download \"${track.title}\"."
                    )
                }
            }
        }
    }

    fun downloadFromPastedUrl(onSavedToLibrary: (AudioTrack) -> Unit = {}) {
        val state = _uiState.value
        val rawUrl = state.urlInput.trim()
        if (rawUrl.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Paste a song or MP3 URL first.") }
            return
        }
        if (state.isDownloadingUrl) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadingUrl = true,
                    urlDownloadProgress = 0.05f,
                    errorMessage = null,
                    statusMessage = "Fetching audio from URL…"
                )
            }
            try {
                val downloaded = onlineRepository.downloadFromExternalUrl(
                    rawUrl = rawUrl,
                    customTitle = state.customTitle,
                    customArtist = state.customArtist
                ) { progress ->
                    _uiState.update { it.copy(urlDownloadProgress = progress) }
                }
                val savedTrack = localRepository.addLocalAudioTrack(
                    uriString = downloaded.uriString,
                    title = downloaded.title,
                    artist = downloaded.artist,
                    album = downloaded.album,
                    genre = downloaded.genre,
                    durationMs = downloaded.durationMs,
                    albumArtUri = downloaded.localArtworkUri,
                    formatLabel = downloaded.formatLabel,
                    mimeType = downloaded.mimeType,
                    fileSizeBytes = downloaded.fileSizeBytes,
                    folderPath = "Music/Muzik Downloads"
                )
                _uiState.update {
                    it.copy(
                        isDownloadingUrl = false,
                        urlDownloadProgress = 0f,
                        urlInput = "",
                        customTitle = "",
                        customArtist = "",
                        statusMessage = "Downloaded \"${downloaded.title}\" as MP3 to ${downloaded.displayLocation}"
                    )
                }
                onSavedToLibrary(savedTrack)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDownloadingUrl = false,
                        urlDownloadProgress = 0f,
                        errorMessage = e.localizedMessage ?: "Failed to download MP3 from URL."
                    )
                }
            }
        }
    }

    fun togglePreview(track: OnlineTrackResult, onPauseMainPlayer: () -> Unit) {
        if (_uiState.value.previewingTrackId == track.id) {
            stopPreview()
            return
        }
        onPauseMainPlayer()
        stopPreview()
        _uiState.update {
            it.copy(
                previewingTrackId = track.id,
                isPreviewLoading = true,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        setDataSource(OnlineMusicRepository.normalizeHttpsUrl(track.audioUrl))
                        setOnCompletionListener {
                            _uiState.update { s ->
                                if (s.previewingTrackId == track.id) {
                                    s.copy(previewingTrackId = null, isPreviewLoading = false)
                                } else s
                            }
                        }
                        setOnErrorListener { _, _, _ ->
                            _uiState.update { s ->
                                if (s.previewingTrackId == track.id) {
                                    s.copy(
                                        previewingTrackId = null,
                                        isPreviewLoading = false,
                                        errorMessage = "Preview unavailable for \"${track.title}\". You can still try downloading."
                                    )
                                } else s
                            }
                            true
                        }
                        prepare()
                        start()
                    }
                    previewPlayer = mp
                    true
                }.getOrDefault(false)
            }
            if (started) {
                _uiState.update { it.copy(isPreviewLoading = false) }
            } else {
                stopPreview()
                _uiState.update {
                    it.copy(errorMessage = "Could not preview \"${track.title}\" right now.")
                }
            }
        }
    }

    fun stopPreview() {
        val player = previewPlayer
        previewPlayer = null
        runCatching {
            if (player?.isPlaying == true) player.stop()
            player?.release()
        }
        _uiState.update { it.copy(previewingTrackId = null, isPreviewLoading = false) }
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }
}
