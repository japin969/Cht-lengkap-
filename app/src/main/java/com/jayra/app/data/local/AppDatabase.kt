package com.jayra.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChatEntity::class, MessageEntity::class],
    version = 4
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao

    companion object {
        private val instances = java.util.concurrent.ConcurrentHashMap<String, AppDatabase>()

        /**
         * One Room database file per account (`jayra_chat_<uid>.db`). Hard
         * isolation: chats/messages of account A are physically unreachable from
         * account B's database, so switching accounts never needs a wipe and
         * data can never bleed across accounts. The legacy single file
         * (`jayra_chat.db`) is abandoned; history re-syncs from Firestore.
         */
        fun getDatabaseForUser(context: Context, uid: String): AppDatabase {
            val safeUid = uid.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
                .ifBlank { "guest" }
            instances[safeUid]?.let { return it }
            synchronized(instances) {
                instances[safeUid]?.let { return it }
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "jayra_chat_$safeUid.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                        }
                    })
                    .build()
                instances[safeUid] = instance
                return instance
            }
        }

        @Deprecated("Use getDatabaseForUser with the active account uid")
        fun getDatabase(context: Context): AppDatabase = getDatabaseForUser(context, "default")

        /** Closes and forgets the cached instance for [uid] (data file is kept). */
        fun evictForUser(uid: String) {
            val safeUid = uid.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "guest" }
            instances.remove(safeUid)?.let { runCatching { it.close() } }
        }
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN errorMessage TEXT")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN reactions TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE messages ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN pinnedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN edited INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN editedAt INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN forwardedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN pinnedBy TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE messages ADD COLUMN pinnedUntil INTEGER NOT NULL DEFAULT 0")
    }
}
