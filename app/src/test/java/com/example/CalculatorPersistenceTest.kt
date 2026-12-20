package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.calculator.CalculatorViewModel
import com.example.calculator.ThemeMode
import com.example.data.AppDatabase
import com.example.data.HistoryDao
import com.example.data.HistoryEntry
import com.example.data.HistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Local Database & Preferences Persistence Test Suite.
 * Validates Room SQLite database operations, chronological ordering,
 * repository methods, and safe migration configuration on JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalculatorPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var historyDao: HistoryDao
    private lateinit var repository: HistoryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        historyDao = database.historyDao()
        repository = HistoryRepository(historyDao)
    }

    @After
    @Throws(IOException::class)
    fun tearDown() {
        database.close()
    }

    @Test
    fun testInsertAndChronologicalRetrieval() = runBlocking {
        val entry1 = HistoryEntry(expression = "2 + 2", result = "4", timestamp = 1000L)
        val entry2 = HistoryEntry(expression = "10 × 5", result = "50", timestamp = 2000L)
        val entry3 = HistoryEntry(expression = "sin(90)", result = "1", timestamp = 3000L)

        historyDao.insertHistory(entry1)
        historyDao.insertHistory(entry2)
        historyDao.insertHistory(entry3)

        val historyList = historyDao.getAllHistory().first()
        assertEquals(3, historyList.size)

        // Must be in descending chronological order (newest first)
        assertEquals("sin(90)", historyList[0].expression)
        assertEquals("1", historyList[0].result)
        assertEquals(3000L, historyList[0].timestamp)

        assertEquals("10 × 5", historyList[1].expression)
        assertEquals("50", historyList[1].result)
        assertEquals(2000L, historyList[1].timestamp)

        assertEquals("2 + 2", historyList[2].expression)
        assertEquals("4", historyList[2].result)
        assertEquals(1000L, historyList[2].timestamp)
    }

    @Test
    fun testDeleteHistoryById() = runBlocking {
        val entry1 = HistoryEntry(id = 101, expression = "5 + 5", result = "10", timestamp = 1000L)
        val entry2 = HistoryEntry(id = 102, expression = "6 × 6", result = "36", timestamp = 2000L)

        historyDao.insertHistory(entry1)
        historyDao.insertHistory(entry2)

        var list = historyDao.getAllHistory().first()
        assertEquals(2, list.size)

        repository.deleteById(101)

        list = historyDao.getAllHistory().first()
        assertEquals(1, list.size)
        assertEquals(102L, list[0].id)
        assertEquals("6 × 6", list[0].expression)
    }

    @Test
    fun testClearAllHistory() = runBlocking {
        for (i in 1..5) {
            repository.insert(HistoryEntry(expression = "$i + $i", result = "${i * 2}"))
        }

        var list = repository.allHistory.first()
        assertEquals(5, list.size)

        repository.clearAll()

        list = repository.allHistory.first()
        assertTrue("History list must be completely empty after clearAll", list.isEmpty())
    }

    @Test
    fun testPreferencesPersistence() {
        val app = context as android.app.Application
        CalculatorViewModel(app).apply {
            setThemeMode(ThemeMode.DARK)
            setRadMode(true)
        }
        val restored = CalculatorViewModel(app)
        assertEquals(ThemeMode.DARK, restored.themeMode.value)
        assertTrue(restored.isRadMode.value)
        restored.restoreHistory(HistoryEntry(expression = "sin(30)", result = "0.5", isRadMode = false))
        assertFalse(restored.isRadMode.value)
    }

    @Test
    fun testScreenshotBlockedDefaultsToFalse() {
        val prefs = context.getSharedPreferences("calculator_settings", Context.MODE_PRIVATE)
        prefs.edit().remove(CalculatorViewModel.PREF_KEY_BLOCK_SCREENSHOTS).remove("screenshot_blocked").commit()
        val viewModel = CalculatorViewModel(context as android.app.Application)
        assertFalse("Screenshot block must default to OFF (false)", viewModel.isScreenshotBlocked.value)
    }

    @Test
    fun testExistingUserUpgradeMigratesToScreenshotBlockOff() {
        val prefs = context.getSharedPreferences("calculator_settings", Context.MODE_PRIVATE)
        // Simulate existing user who updated from old version with legacy screenshot_blocked=true
        prefs.edit()
            .putBoolean("screenshot_blocked", true)
            .remove(CalculatorViewModel.PREF_KEY_BLOCK_SCREENSHOTS)
            .commit()

        val viewModel = CalculatorViewModel(context as android.app.Application)
        assertFalse("Upgraded existing user must default to OFF (false)", viewModel.isScreenshotBlocked.value)
        assertFalse("Legacy preference key must be purged", prefs.contains("screenshot_blocked"))

        // Explicit toggle ON by user saves under new key
        viewModel.toggleScreenshotBlock()
        assertTrue("Explicit toggle turns ON", viewModel.isScreenshotBlocked.value)
        assertTrue("New preference key saved as true", prefs.getBoolean(CalculatorViewModel.PREF_KEY_BLOCK_SCREENSHOTS, false))
    }

    @Test
    fun migrateV1KeepsRowsAndOrdersTimestampTies() = runBlocking {
        val name = "history-v1-test"
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE calculation_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, expression TEXT NOT NULL, result TEXT NOT NULL, timestamp INTEGER NOT NULL)")
            db.execSQL("INSERT INTO calculation_history VALUES (1,'1.234+1','2.234',10),(2,'2+3','5',10)")
            db.version = 1
        }
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2).build()
        try {
            val dao = migrated.historyDao()
            assertEquals(listOf(2L), dao.getAllHistory(1).first().map { it.id })
            val rows = dao.getAllHistory().first()
            assertEquals(2, rows.size)
            assertEquals("1.234+1", rows.last().expression)
            assertEquals(null, rows.last().isRadMode)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
