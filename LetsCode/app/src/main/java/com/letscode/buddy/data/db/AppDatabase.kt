package com.letscode.buddy.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DocumentEntity::class,
        ChunkEntity::class,
        MessageEntity::class,
        CallLogEntity::class,
        TaskEntity::class,
        ScheduledCallEntity::class,
        CloudEventEntity::class,
        AsyncQuestionEntity::class,
        HandbookGapEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun chunkDao(): ChunkDao
    abstract fun messageDao(): MessageDao
    abstract fun callLogDao(): CallLogDao
    abstract fun taskDao(): TaskDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun cloudEventDao(): CloudEventDao
    abstract fun asyncQuestionDao(): AsyncQuestionDao
    abstract fun handbookGapDao(): HandbookGapDao

    companion object {
        /** v2: engine label on chat messages + cloud control-room events table. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `engine` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cloud_events` (" +
                        "`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, " +
                        "`at` INTEGER NOT NULL, `receivedAt` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        /** v3: async background Q&A queue + handbook gap tracking for organizers. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `async_questions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `docId` INTEGER NOT NULL, " +
                        "`question` TEXT NOT NULL, `status` TEXT NOT NULL, `answer` TEXT NOT NULL, " +
                        "`citations` TEXT NOT NULL, `engine` TEXT NOT NULL, `error` TEXT NOT NULL, " +
                        "`attempts` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `answeredAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_async_questions_status` ON `async_questions` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_async_questions_docId` ON `async_questions` (`docId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `handbook_gaps` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `normKey` TEXT NOT NULL, " +
                        "`question` TEXT NOT NULL, `docTitle` TEXT NOT NULL, `count` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `lastAskedAt` INTEGER NOT NULL, `synced` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_handbook_gaps_normKey` ON `handbook_gaps` (`normKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_handbook_gaps_synced` ON `handbook_gaps` (`synced`)")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "letscode.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
