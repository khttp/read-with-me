package com.example.CollaporativeReading.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ReadingSessionEntity::class,
        PageCommentEntity::class,
        ReadingRoomEntity::class,
        RoomBookEntity::class,
        BookReadingProgressEntity::class,
        FreehandStrokeEntity::class
    ],
    version = 11,
    exportSchema = true
)
abstract class ReaderDatabase : RoomDatabase() {
    abstract fun readerDao(): ReaderDao

    companion object {
        @Volatile
        private var instance: ReaderDatabase? = null

        fun getInstance(context: Context): ReaderDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ReaderDatabase::class.java,
                    "reader-local.db"
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11
                ).build().also { instance = it }
            }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reading_rooms` (" +
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_rooms_created_at` " +
                        "ON `reading_rooms` (`created_at`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `room_books` (" +
                        "`id` TEXT NOT NULL, `room_id` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `document_uri` TEXT NOT NULL, " +
                        "`added_at` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`room_id`) REFERENCES `reading_rooms`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_room_books_room_id` " +
                        "ON `room_books` (`room_id`)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reading_session` ADD COLUMN `book_id` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `book_reading_progress` (" +
                        "`book_id` TEXT NOT NULL, `current_page` INTEGER NOT NULL, " +
                        "`zoom` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`book_id`), " +
                        "FOREIGN KEY(`book_id`) REFERENCES `room_books`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "INSERT INTO `book_reading_progress` " +
                        "(`book_id`, `current_page`, `zoom`, `updated_at`) " +
                        "SELECT `room_books`.`id`, `reading_session`.`current_page`, " +
                        "`reading_session`.`zoom`, " +
                        "CAST(strftime('%s', 'now') AS INTEGER) * 1000 " +
                        "FROM `room_books` JOIN `reading_session` " +
                        "ON `room_books`.`document_uri` = `reading_session`.`document_uri` " +
                        "WHERE `reading_session`.`id` = 0"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `page_comments` " +
                        "ADD COLUMN `updated_at` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL("ALTER TABLE `page_comments` ADD COLUMN `deleted_at` INTEGER")
                db.execSQL(
                    "UPDATE `page_comments` SET `updated_at` = `created_at` " +
                        "WHERE `updated_at` = 0"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `freehand_strokes` (" +
                        "`id` TEXT NOT NULL, `book_id` TEXT NOT NULL, " +
                        "`page_number` INTEGER NOT NULL, `points` TEXT NOT NULL, " +
                        "`stroke_color` INTEGER NOT NULL, " +
                        "`stroke_width_ratio` REAL NOT NULL, `created_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`book_id`) REFERENCES `room_books`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_freehand_strokes_book_id_page_number` " +
                        "ON `freehand_strokes` (`book_id`, `page_number`)"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `freehand_strokes` ADD COLUMN `undone_at` INTEGER")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `page_comments` ADD COLUMN `anchor_text` TEXT")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `reading_rooms` " +
                        "ADD COLUMN `room_code` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "UPDATE `reading_rooms` SET `room_code` = " +
                        "SUBSTR(REPLACE(UPPER(`id`), '-', ''), 1, 4) || '-' || " +
                        "SUBSTR(REPLACE(UPPER(`id`), '-', ''), 5, 4) " +
                        "WHERE `room_code` = ''"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_reading_rooms_room_code` " +
                        "ON `reading_rooms` (`room_code`)"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `book_reading_progress` " +
                        "ADD COLUMN `page_count` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE `freehand_strokes_new` (" +
                        "`id` TEXT NOT NULL, `book_id` TEXT NOT NULL, " +
                        "`page_number` INTEGER NOT NULL, `points` TEXT NOT NULL, " +
                        "`stroke_color` INTEGER NOT NULL, " +
                        "`stroke_width_ratio` REAL NOT NULL, " +
                        "`created_at` INTEGER NOT NULL, `undone_at` INTEGER, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "INSERT INTO `freehand_strokes_new` " +
                        "(`id`, `book_id`, `page_number`, `points`, `stroke_color`, " +
                        "`stroke_width_ratio`, `created_at`, `undone_at`) " +
                        "SELECT `id`, `book_id`, `page_number`, `points`, `stroke_color`, " +
                        "`stroke_width_ratio`, `created_at`, `undone_at` " +
                        "FROM `freehand_strokes`"
                )
                db.execSQL("DROP TABLE `freehand_strokes`")
                db.execSQL(
                    "ALTER TABLE `freehand_strokes_new` RENAME TO `freehand_strokes`"
                )
                db.execSQL(
                    "CREATE INDEX `index_freehand_strokes_book_id_page_number` " +
                        "ON `freehand_strokes` (`book_id`, `page_number`)"
                )
            }
        }
    }
}
