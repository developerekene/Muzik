package com.devekene.muzik.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        EqPresetEntity::class,
        BluetoothDeviceProfileEntity::class,
        TrackLyricsEntity::class,
        TrackBookmarkEntity::class,
        ListeningSessionEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MuzikDatabase : RoomDatabase() {
    abstract fun muzikDao(): MuzikDao

    companion object {
        @Volatile
        private var INSTANCE: MuzikDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN resumePositionMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN rememberPosition INTEGER NOT NULL DEFAULT 0")
                db.execSQL("DELETE FROM tracks WHERE isOfflineAvailable = 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bluetooth_device_profiles (
                        deviceKey TEXT NOT NULL PRIMARY KEY,
                        deviceName TEXT NOT NULL,
                        eqPresetName TEXT NOT NULL,
                        bassBoostStrength INTEGER NOT NULL,
                        virtualizerStrength INTEGER NOT NULL,
                        targetVolumePercent INTEGER NOT NULL,
                        autoResume INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS track_lyrics (
                        trackId INTEGER NOT NULL PRIMARY KEY,
                        lrcContent TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS track_bookmarks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        trackId INTEGER NOT NULL,
                        positionMs INTEGER NOT NULL,
                        label TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_track_bookmarks_trackId ON track_bookmarks(trackId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS listening_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        trackId INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        genre TEXT NOT NULL,
                        isLossless INTEGER NOT NULL,
                        listenedMs INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_listening_sessions_timestamp ON listening_sessions(timestamp)")
            }
        }

        fun getInstance(context: Context): MuzikDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MuzikDatabase::class.java,
                    "muzik_studio.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build().also { db ->
                        INSTANCE = db
                        CoroutineScope(Dispatchers.IO).launch {
                            db.muzikDao().deleteNonOfflineTracks()
                            seedBuiltInEqPresetsIfEmpty(db.muzikDao())
                        }
                    }
            }
        }

        private suspend fun seedBuiltInEqPresetsIfEmpty(dao: MuzikDao) {
            if (dao.getEqPresetCount() == 0) {
                dao.insertEqPresets(
                    listOf(
                        EqPresetEntity(
                            name = "Studio Flat",
                            bandLevelsCsv = "0,0,0,0,0",
                            bassBoostStrength = 0,
                            virtualizerStrength = 0,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Warm Bass",
                            bandLevelsCsv = "550,350,0,-100,150",
                            bassBoostStrength = 480,
                            virtualizerStrength = 180,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Acoustic Clarity",
                            bandLevelsCsv = "150,100,250,450,500",
                            bassBoostStrength = 120,
                            virtualizerStrength = 320,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Vocal Presence",
                            bandLevelsCsv = "-200,100,550,400,150",
                            bassBoostStrength = 80,
                            virtualizerStrength = 240,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Electronic Punch",
                            bandLevelsCsv = "600,250,-150,350,550",
                            bassBoostStrength = 550,
                            virtualizerStrength = 420,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Hi-Res Classical",
                            bandLevelsCsv = "250,100,-50,250,450",
                            bassBoostStrength = 100,
                            virtualizerStrength = 500,
                            isBuiltIn = true
                        ),
                        EqPresetEntity(
                            name = "Late Night",
                            bandLevelsCsv = "300,150,200,100,-150",
                            bassBoostStrength = 200,
                            virtualizerStrength = 120,
                            isBuiltIn = true
                        )
                    )
                )
            }
        }
    }
}
