package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [HistoryEntry::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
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
                        .fallbackToDestructiveMigration(dropAllTables = true)
                        .build()
                    INSTANCE = instance
                    INSTANCE_DB_PATH = targetPath
                    instance
                }
            }
        }
    }
}
