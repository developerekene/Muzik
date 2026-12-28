package com.devekene.muzik.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object LibraryRoute

@Serializable
data object PlaylistsRoute

@Serializable
data object SearchOnlineRoute

@Serializable
data object StudioRoute

@Serializable
data object AboutDeveloperRoute

@Serializable
data object ListeningStatsRoute

@Serializable
data object ListenTogetherRoute

@Serializable
data object MoodsRoute

@Serializable
data object LibraryHygieneRoute

@Serializable
data object PartyDjRoute

@Serializable
data object BackupRestoreRoute

@Serializable
data class AudioTrimmerRoute(val trackId: Long)

@Serializable
data class CollectionDetailRoute(
    val title: String,
    val subtitle: String,
    val filterType: String,
    val filterKey: String = "",
    val playlistId: Long = -1L
)
