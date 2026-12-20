package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [HistoryEntry::class], version = 2, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE calculation_history ADD COLUMN isRadMode INTEGER")
                db.execSQL("CREATE INDEX index_calculation_history_timestamp_id ON calculation_history(timestamp, id)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        @Volatile
        private var INSTANCE_DB_PATH: String? = null

        fun getDatabase(context: Context): AppDatabase {
            val appContext = context.applicationContext
            val targetPath = appContext.getDatabasePath("calculator_database").absolutePath
            val existing = INSTANCE
            if (existing != null && INSTANCE_DB_PATH == targetPath) {
                return existing
            }
            return synchronized(this) {
                val current = INSTANCE
                if (current != null && INSTANCE_DB_PATH == targetPath) {
                    current
                } else {
                    try {
                        current?.close()
                    } catch (_: Exception) {
                    }
                    val instance = Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        "calculator_database"
                    )
                        .addMigrations(MIGRATION_1_2)
                        .build()
                    INSTANCE = instance
                    INSTANCE_DB_PATH = targetPath
                    instance
                }
            }
        }
    }
}
