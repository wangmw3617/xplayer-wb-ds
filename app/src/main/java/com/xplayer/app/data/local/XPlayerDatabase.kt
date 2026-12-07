package com.xplayer.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VideoEntity::class,
        PlaybackHistoryEntity::class,
        FolderBlacklistEntity::class,
        StreamUrlEntity::class,
        MpvShaderEntity::class,
        NetworkSourceEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class XPlayerDatabase : RoomDatabase() {

    abstract fun videoDao(): VideoDao

    abstract fun playbackHistoryDao(): PlaybackHistoryDao

    abstract fun folderBlacklistDao(): FolderBlacklistDao

    abstract fun streamUrlDao(): StreamUrlDao

    abstract fun mpvShaderDao(): MpvShaderDao

    abstract fun networkSourceDao(): NetworkSourceDao

    companion object {
        @Volatile
        private var instance: XPlayerDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 创建 url 唯一索引前先清理历史版本中可能存在的重复直链条目
                db.execSQL(
                    "DELETE FROM stream_urls WHERE id NOT IN " +
                        "(SELECT MAX(id) FROM stream_urls GROUP BY url)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_videos_dateModified ON videos(dateModified)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_lastPlayedAt ON playback_history(lastPlayedAt)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_stream_urls_url ON stream_urls(url)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stream_urls_lastPlayedAt ON stream_urls(lastPlayedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mpv_shaders_orderIndex ON mpv_shaders(orderIndex)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_sources (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        host TEXT NOT NULL,
                        port INTEGER NOT NULL,
                        useTls INTEGER NOT NULL,
                        ignoreSsl INTEGER NOT NULL,
                        shareName TEXT NOT NULL,
                        basePath TEXT NOT NULL,
                        username TEXT NOT NULL,
                        password TEXT NOT NULL,
                        domain TEXT NOT NULL,
                        anonymous INTEGER NOT NULL,
                        passiveMode INTEGER NOT NULL,
                        encoding TEXT NOT NULL,
                        pinnedFoldersJson TEXT,
                        extraJson TEXT,
                        lastConnectedAt INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_sources_protocol ON network_sources(protocol)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_sources_lastConnectedAt ON network_sources(lastConnectedAt)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_videos_folderPath ON videos(folderPath)")
            }
        }

        fun get(context: Context): XPlayerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                XPlayerDatabase::class.java,
                "xplayer.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
                .also { instance = it }
        }
    }
}
