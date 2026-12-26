package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.up
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.example.calculator.CalculatorViewModel
import com.example.calculator.ThemeMode
import com.example.data.AppDatabase
import com.example.data.HistoryEntry
import com.example.report.EmailValidator
import com.example.report.ReportSubmitState
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar
import kotlin.math.abs

/**
 * Comprehensive End-to-End Jetpack Compose UI & Accessibility Test Suite.
 * Executes on JVM via Robolectric without requiring slow Android emulators.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class CalculatorUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var viewModel: CalculatorViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = CalculatorViewModel(application)
    }

    @Test
    fun testStandardKeypadAddition() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Click '7' + '8' = 15
        composeTestRule.onNodeWithTag("btn_7").performClick()
        composeTestRule.onNodeWithTag("btn_+").performClick()
        composeTestRule.onNodeWithTag("btn_8").performClick()
        composeTestRule.onNodeWithTag("btn_=").performClick()

        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("15")
        assertEquals("15", viewModel.inputState.value)
    }

    @Test
    fun groupedPasteSupportsEditingPercentPreviewEqualsAndHistoryReplay() {
        val history = AppDatabase.getDatabase(application).historyDao()
        runBlocking {
            history.deleteAllHistory()
            history.insertHistory(HistoryEntry(expression = "1000+18%", result = "1000.18"))
        }
        composeTestRule.setContent { MyApplicationTheme { CalculatorAppScreen(viewModel) } }
        pasteExpression("1,00,000+12,34,567")
        composeTestRule.waitUntil(timeoutMillis = 5_000) { viewModel.resultState.value == "1334567" }
        assertEquals("100000+1234567", viewModel.inputState.value)

        composeTestRule.onNodeWithTag("btn_+").performClick()
        pasteExpression("10%")
        composeTestRule.waitUntil { viewModel.resultState.value == "1468023.7" }
        assertEquals("100000+1234567+10%", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("btn_=").performClick()
        composeTestRule.waitForIdle()
        assertEquals("1468023.7", viewModel.inputState.value)

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                history.getAllHistory().first().any {
                    it.expression == "100000+1234567+10%" && it.result == "1468023.7"
                }
            }
        }
        composeTestRule.onNodeWithTag("history_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.historyState.value.any { it.expression == "100000+1234567+10%" }
        }
        composeTestRule.onNodeWithText("100,000+1,234,567+10%").performClick()
        composeTestRule.waitUntil { viewModel.resultState.value == "1468023.7" }
        composeTestRule.onNodeWithTag("btn_=").performClick()
        assertEquals("1468023.7", viewModel.inputState.value)
        assertEquals("1000.18", runBlocking {
            history.getAllHistory().first().single { it.expression == "1000+18%" }.result
        })
    }

    @Test
    fun longPastePreviewAndEqualsStayResponsiveDuringEdits() {
        val dispatcher = StandardTestDispatcher()
        viewModel.evaluationDispatcher = dispatcher
        composeTestRule.setContent { MyApplicationTheme { CalculatorAppScreen(viewModel) } }
        val expression = List(5000) { "1" }.joinToString("+")
        fun drainEvaluation() = repeat(3) {
            dispatcher.scheduler.advanceUntilIdle()
            shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()
        }
        pasteExpression(expression)
        drainEvaluation()
        assertEquals("5000", viewModel.resultState.value)

        composeTestRule.onNodeWithTag("btn_=").performClick()
        assertTrue(viewModel.isEvaluating.value)
        composeTestRule.onNodeWithTag("btn_AC").performClick()
        pasteExpression("2+3")
        drainEvaluation()
        assertFalse(viewModel.isEvaluating.value)
        assertEquals("2+3", viewModel.inputState.value)
        assertEquals("5", viewModel.resultState.value)

        composeTestRule.onNodeWithTag("btn_AC").performClick()
        pasteExpression(expression)
        composeTestRule.onNodeWithTag("btn_=").performClick()
        drainEvaluation()
        assertEquals("5000", viewModel.inputState.value)
        assertFalse(viewModel.isEvaluating.value)

        composeTestRule.onNodeWithTag("btn_AC").performClick()
        pasteExpression("(".repeat(120) + "1" + ")".repeat(120))
        drainEvaluation()
        assertEquals(R.string.error_expression_too_complex, viewModel.errorResId.value)
        composeTestRule.onNodeWithTag("btn_=").performClick()
        drainEvaluation()
        assertEquals(R.string.error_expression_too_complex, viewModel.errorResId.value)
    }

    private fun pasteExpression(text: String) {
        composeTestRule.runOnIdle {
            application.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("expression", text))
        }
        val editor = composeTestRule.onNode(hasSetTextAction(), useUnmergedTree = true)
        editor.performSemanticsAction(SemanticsActions.RequestFocus)
        editor.performSemanticsAction(SemanticsActions.PasteText)
    }

    @Test
    fun testScientificKeypadAndTrigonometry() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Expand scientific keypad if collapsed
        if (!viewModel.isScientificExpanded.value) {
            composeTestRule.onNodeWithTag("scientific_toggle").performClick()
        }

        // Clear display
        composeTestRule.onNodeWithTag("btn_AC").performClick()

        // Calculate √9 = 3
        composeTestRule.onNodeWithTag("btn_√").performClick()
        composeTestRule.onNodeWithTag("btn_9").performClick()
        composeTestRule.onNodeWithTag("btn_=").performClick()

        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("3")
        assertEquals("3", viewModel.inputState.value)
    }

    @Test
    fun testDegRadModeToggle() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Test in DEG mode: sin(90) = 1
        if (viewModel.isRadMode.value) {
            viewModel.toggleRadMode()
        }

        viewModel.handleKeyPress("AC")
        viewModel.handleKeyPress("sin")
        viewModel.handleKeyPress("9")
        viewModel.handleKeyPress("0")
        viewModel.handleKeyPress("=")

        assertEquals("1", viewModel.inputState.value)

        // Switch to RAD mode: sin(0) = 0
        viewModel.toggleRadMode()
        assertTrue(viewModel.isRadMode.value)

        viewModel.handleKeyPress("AC")
        viewModel.handleKeyPress("sin")
        viewModel.handleKeyPress("0")
        viewModel.handleKeyPress("=")

        assertEquals("0", viewModel.inputState.value)
    }

    @Test
    fun testClearAndBackspaceInteractions() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Enter 123
        composeTestRule.onNodeWithTag("btn_1").performClick()
        composeTestRule.onNodeWithTag("btn_2").performClick()
        composeTestRule.onNodeWithTag("btn_3").performClick()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("123")

        // Backspace once -> 12
        composeTestRule.onNodeWithTag("btn_backspace").performClick()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("12")

        // AC -> empty (renders "0" when input is empty)
        composeTestRule.onNodeWithTag("btn_AC").performClick()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("0")
    }

    @Test
    fun testDivisionByZeroGracefulError() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("btn_AC").performClick()
        composeTestRule.onNodeWithTag("btn_9").performClick()
        composeTestRule.onNodeWithTag("btn_÷").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("btn_=").performClick()

        // Verify the app did not crash and displays standardized division by zero message
        composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true).assertTextContains("Can't divide by zero")
    }

    @Test
    fun testAccessibilityAuditForScreenReaders() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Verify Backspace has non-empty TalkBack description
        composeTestRule.onNodeWithTag("btn_backspace")
            .assert(hasContentDescription("Backspace"))

        // Verify History icon button has non-empty TalkBack description
        composeTestRule.onNodeWithTag("history_button")
            .assert(hasContentDescription("Calculation History"))

        // Verify Clear button has non-empty TalkBack description
        composeTestRule.onNodeWithTag("btn_AC")
            .assert(hasContentDescription("Clear all"))

        // Verify More Options menu has non-empty TalkBack description
        composeTestRule.onNodeWithTag("more_options_button")
            .assert(hasContentDescription("More Options"))
    }

    @Test
    fun testPrivacyMenuExternalCanonicalLink() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Open 3-dot menu and verify Privacy Policy & Terms item exists
        composeTestRule.onNodeWithTag("more_options_button").performClick()
        composeTestRule.onNodeWithTag("menu_privacy_terms").assertIsDisplayed()
        composeTestRule.onNodeWithTag("menu_privacy_terms").performClick()
    }

    @Test
    fun testFeedbackOfflineGuard() {
        // Verify initial state is Idle
        assertEquals(ReportSubmitState.Idle, viewModel.reportSubmitState.value)

        // Verify state reset functionality
        viewModel.resetReportSubmitState()
        assertEquals(ReportSubmitState.Idle, viewModel.reportSubmitState.value)

        // Verify fallback email intent creation for offline support
        val emailIntent = viewModel.createEmailIntent(
            category = "Feedback",
            title = "Offline Test",
            description = "Testing offline handling",
            email = "tester@pixelabs.in",
            includeDiagnostics = false
        )
        assertNotNull(emailIntent)
        assertEquals(android.content.Intent.ACTION_SENDTO, emailIntent.action)
    }

    @Test
    fun testFeedbackEmailValidation() {
        // 1. Valid custom domain emails are accepted across diverse providers
        assertTrue(EmailValidator.isValid("user@custom.xyz"))
        assertTrue(EmailValidator.isValid("admin@pixelabs.in"))
        assertTrue(EmailValidator.isValid("dev@company.org"))
        assertTrue(EmailValidator.isValid("test.user+tag@domain.co.uk"))

        // 2. Malformed emails and plain text are strictly rejected
        assertFalse(EmailValidator.isValid("plain-text-no-at"))
        assertFalse(EmailValidator.isValid("missing-tld@domain"))
        assertFalse(EmailValidator.isValid("user@.com"))
        assertFalse(EmailValidator.isValid("@domain.com"))
        assertFalse(EmailValidator.isValid("user@domain."))

        // 3. Optional field allows blank and whitespace
        assertTrue(EmailValidator.isValid(""))
        assertTrue(EmailValidator.isValid(null))
        assertTrue(EmailValidator.isValid("   "))

        // 4. Verify ViewModel email intent generation with valid custom domain email
        val intent = viewModel.createEmailIntent(
            category = "Feedback",
            title = "Validation Test",
            description = "Valid email test",
            email = "tester@custom.xyz",
            includeDiagnostics = false
        )
        assertNotNull(intent)
        assertEquals(android.content.Intent.ACTION_SENDTO, intent.action)
    }

    @Test
    fun historyFollowsDisplayPullAndHandleDismissesEmptyDrawer() {
        runBlocking { AppDatabase.getDatabase(application).historyDao().deleteAllHistory() }
        composeTestRule.setContent { CalculatorAppScreen(viewModel) }
        val display = composeTestRule.onNodeWithTag("calculator_display")
        val handle = composeTestRule.onNodeWithTag("history_bottom_handle")
        val displayBounds = display.fetchSemanticsNode().boundsInRoot

        display.performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 0.75f))
        }
        composeTestRule.waitForIdle()
        val partial = handle.fetchSemanticsNode().boundsInRoot
        assertTrue(partial.bottom > displayBounds.top && partial.bottom < displayBounds.bottom)
        display.performTouchInput { up() }
        composeTestRule.onNodeWithText("Your history is clean.").assertIsDisplayed()
        assertTrue(handle.fetchSemanticsNode().boundsInRoot.top > displayBounds.bottom)
        handle.performTouchInput { swipeDown() }
        handle.assertDoesNotExist()
        composeTestRule.onNodeWithTag("history_button").performClick()
        handle.performClick()
        handle.assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_1").assertIsDisplayed()
    }

    @Test
    fun historyGroupsByLocalDayAndRestoresSelectedExpression() {
        val older = Calendar.getInstance().apply { set(2020, Calendar.DECEMBER, 10, 12, 0) }
        runBlocking {
            val dao = AppDatabase.getDatabase(application).historyDao()
            dao.deleteAllHistory()
            dao.insertHistory(HistoryEntry(expression = "1+1", result = "2", timestamp = older.timeInMillis))
            dao.insertHistory(HistoryEntry(expression = "2+2", result = "4", timestamp = older.timeInMillis + 1))
            dao.insertHistory(HistoryEntry(expression = "3+3", result = "6"))
        }
        composeTestRule.setContent { CalculatorAppScreen(viewModel) }
        composeTestRule.onNodeWithTag("history_button").performClick()
        val olderHeader = composeTestRule.onNodeWithText("December 10").fetchSemanticsNode().boundsInRoot
        val todayHeader = composeTestRule.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot
        assertTrue(olderHeader.bottom <= composeTestRule.onNodeWithText("1+1").fetchSemanticsNode().boundsInRoot.top)
        assertTrue(todayHeader.top >= composeTestRule.onNodeWithText("2+2").fetchSemanticsNode().boundsInRoot.bottom)
        composeTestRule.onNodeWithText("2+2").performClick()
        composeTestRule.onNodeWithTag("history_list").assertDoesNotExist()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("2+2")
    }

    @Test
    fun scientificToggleKeepsDisplayBoundsStable() {
        composeTestRule.setContent { CalculatorAppScreen(viewModel) }
        val display = composeTestRule.onNodeWithTag("calculator_display")
        val before = display.fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("scientific_toggle").performClick()
        composeTestRule.onNodeWithTag("btn_sin").assertIsDisplayed()
        assertEquals(before, display.fetchSemanticsNode().boundsInRoot)
        composeTestRule.onNodeWithTag("scientific_toggle").performClick()
        composeTestRule.onNodeWithTag("btn_sin").assertDoesNotExist()
        assertEquals(before, display.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun testHistoryBottomUpLayout_andSwipeToCloseRestrictedToBottomHandle() {
        runBlocking {
            val dao = AppDatabase.getDatabase(application).historyDao()
            dao.deleteAllHistory()
            val baseTime = 1_700_000_000_000L
            for (i in 1..12) {
                dao.insertHistory(
                    HistoryEntry(
                        expression = "$i + $i",
                        result = "${i * 2}",
                        timestamp = baseTime + i * 1000L
                    )
                )
            }
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        // 1. Open History via top icon button
        composeTestRule.onNodeWithTag("history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertIsDisplayed()

        // 2. Latest entry ("12 + 12") is at the bottom, below older ("11 + 11") and right above bottom handle
        val newestBounds = composeTestRule.onNodeWithText("12 + 12").fetchSemanticsNode().boundsInRoot
        val olderBounds = composeTestRule.onNodeWithText("11 + 11").fetchSemanticsNode().boundsInRoot
        val handleBounds = composeTestRule.onNodeWithTag("history_bottom_handle").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Newest history item (${newestBounds.top}) must be below older item (${olderBounds.top})",
            newestBounds.top > olderBounds.top
        )
        assertTrue(
            "Newest history item (${newestBounds.bottom}) must sit above bottom handle (${handleBounds.top})",
            newestBounds.bottom <= handleBounds.top + 1f
        )

        // 3. Pulling down scrolls toward older history; flicking up on the list NEVER closes the sheet
        composeTestRule.onNodeWithTag("history_list").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertIsDisplayed()

        // 4. Swiping up on the bottom handle closes the History sheet
        composeTestRule.onNodeWithTag("history_bottom_handle").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_1").assertIsDisplayed()

        // 5. Existing swipe-down on main display opens History, and top icon button closes it
        composeTestRule.onRoot().performTouchInput { swipeDown(startY = 450f, endY = 1100f) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").assertDoesNotExist()
    }

    @Test
    fun testHistoryFewItems_alignedAtBottomAboveHandle() {
        runBlocking {
            val dao = AppDatabase.getDatabase(application).historyDao()
            dao.deleteAllHistory()
            dao.insertHistory(HistoryEntry(expression = "1 + 1", result = "2", timestamp = 1_700_000_001_000L))
            dao.insertHistory(HistoryEntry(expression = "2 + 2", result = "4", timestamp = 1_700_000_002_000L))
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("history_button").performClick()
        composeTestRule.waitForIdle()

        val newestBounds = composeTestRule.onNodeWithText("2 + 2").fetchSemanticsNode().boundsInRoot
        val olderBounds = composeTestRule.onNodeWithText("1 + 1").fetchSemanticsNode().boundsInRoot
        val handleBounds = composeTestRule.onNodeWithTag("history_bottom_handle").fetchSemanticsNode().boundsInRoot
        val listBounds = composeTestRule.onNodeWithTag("history_list").fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Newest entry (${newestBounds.top}) must be below older entry (${olderBounds.top})",
            newestBounds.top > olderBounds.top
        )
        assertTrue(
            "Few history items must anchor near the bottom above handle (newestBottom=${newestBounds.bottom}, handleTop=${handleBounds.top}, listTop=${listBounds.top})",
            (handleBounds.top - newestBounds.bottom) < 120f
        )
    }

    private fun colorsApproxEqual(a: Color, b: Color, tolerance: Float = 0.03f): Boolean {
        return abs(a.red - b.red) <= tolerance &&
            abs(a.green - b.green) <= tolerance &&
            abs(a.blue - b.blue) <= tolerance
    }

    private fun captureRootBitmap(rootView: View?): Bitmap = composeTestRule.runOnIdle {
        val host = checkNotNull(rootView) { "Root view was not attached" }
        Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888).also { bmp ->
            host.draw(Canvas(bmp))
        }
    }

    private fun sampleButtonBg(bitmap: Bitmap, bounds: Rect): Color {
        val sx = ((bounds.left + bounds.right) * 0.5f).toInt().coerceIn(0, bitmap.width - 1)
        val sy = (bounds.top + bounds.height * 0.15f).toInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(sx, sy))
    }

    private fun hasForegroundStrokePixel(
        bitmap: Bitmap,
        bounds: Rect,
        targetColor: Color,
        tolerance: Float = 0.06f
    ): Boolean {
        val minX = (bounds.left + bounds.width * 0.20f).toInt().coerceIn(0, bitmap.width - 1)
        val maxX = (bounds.left + bounds.width * 0.80f).toInt().coerceIn(0, bitmap.width - 1)
        val minY = (bounds.top + bounds.height * 0.20f).toInt().coerceIn(0, bitmap.height - 1)
        val maxY = (bounds.top + bounds.height * 0.80f).toInt().coerceIn(0, bitmap.height - 1)
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (colorsApproxEqual(Color(bitmap.getPixel(x, y)), targetColor, tolerance)) {
                    return true
                }
            }
        }
        return false
    }

    private fun assertBackspaceMatchesNumberColors(operatorTag: String) {
        var numberBg = Color.Unspecified
        var numberTxt = Color.Unspecified
        var operatorBg = Color.Unspecified
        var equalsBg = Color.Unspecified
        var rootView: View? = null

        val isDark = when (viewModel.themeMode.value) {
            ThemeMode.LIGHT -> false
            else -> true
        }
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = isDark) {
                val cs = MaterialTheme.colorScheme
                numberBg = cs.surfaceContainerHigh
                numberTxt = cs.onSurface
                operatorBg = cs.secondaryContainer
                equalsBg = cs.primary
                rootView = LocalView.current
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        val zeroBounds = composeTestRule.onNodeWithTag("btn_0").fetchSemanticsNode().boundsInRoot
        val backBounds = composeTestRule.onNodeWithTag("btn_backspace").fetchSemanticsNode().boundsInRoot
        val opBounds = composeTestRule.onNodeWithTag(operatorTag).fetchSemanticsNode().boundsInRoot
        val eqBounds = composeTestRule.onNodeWithTag("btn_=").fetchSemanticsNode().boundsInRoot

        val bitmap = captureRootBitmap(rootView)

        val zeroBgSample = sampleButtonBg(bitmap, zeroBounds)
        val backBgSample = sampleButtonBg(bitmap, backBounds)
        val opBgSample = sampleButtonBg(bitmap, opBounds)
        val eqBgSample = sampleButtonBg(bitmap, eqBounds)

        assertTrue("Expected btn_0 background ($zeroBgSample) to match surfaceContainerHigh ($numberBg)", colorsApproxEqual(zeroBgSample, numberBg, 0.02f))
        assertTrue("Expected btn_backspace background ($backBgSample) to match number key surfaceContainerHigh ($numberBg)", colorsApproxEqual(backBgSample, numberBg, 0.02f))
        assertFalse("Expected btn_backspace background ($backBgSample) not to match operator secondaryContainer ($operatorBg)", colorsApproxEqual(backBgSample, operatorBg, 0.02f))
        assertTrue("Expected $operatorTag background ($opBgSample) to match secondaryContainer ($operatorBg)", colorsApproxEqual(opBgSample, operatorBg, 0.02f))
        assertTrue("Expected btn_= background ($eqBgSample) to use primary ($equalsBg)", colorsApproxEqual(eqBgSample, equalsBg, 0.02f))

        // Verify BackspaceIcon stroke renders in numberBtnTxt (onSurface) inside central bounds
        assertTrue(
            "Expected btn_backspace icon stroke to use number key onSurface ($numberTxt)",
            hasForegroundStrokePixel(bitmap, backBounds, numberTxt)
        )
    }

    private fun assertOperatorsSyncedWithAcAndScientific(
        expandPortraitScientific: Boolean = false,
        scientificTags: List<String> = emptyList()
    ) {
        var numberBg = Color.Unspecified
        var secondaryBg = Color.Unspecified
        var onSecondaryTxt = Color.Unspecified
        var primaryBg = Color.Unspecified
        var rootView: View? = null

        val isDark = viewModel.themeMode.value != ThemeMode.LIGHT
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = isDark) {
                val cs = MaterialTheme.colorScheme
                numberBg = cs.surfaceContainerHigh
                secondaryBg = cs.secondaryContainer
                onSecondaryTxt = cs.onSecondaryContainer
                primaryBg = cs.primary
                rootView = LocalView.current
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        if (expandPortraitScientific) {
            composeTestRule.onNodeWithTag("scientific_toggle").performClick()
            composeTestRule.waitForIdle()
        }

        val bitmap = captureRootBitmap(rootView)

        val acBounds = composeTestRule.onNodeWithTag("btn_AC").fetchSemanticsNode().boundsInRoot
        val acBgSample = sampleButtonBg(bitmap, acBounds)
        assertTrue("Expected btn_AC background ($acBgSample) to match secondaryContainer ($secondaryBg)", colorsApproxEqual(acBgSample, secondaryBg, 0.02f))

        val targetOperatorTags = listOf("btn_( )", "btn_%", "btn_÷", "btn_×", "btn_-", "btn_+")
        for (tag in targetOperatorTags) {
            val bounds = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val bgSample = sampleButtonBg(bitmap, bounds)
            assertTrue(
                "Expected operator $tag background ($bgSample) to match secondaryContainer ($secondaryBg) like btn_AC ($acBgSample)",
                colorsApproxEqual(bgSample, secondaryBg, 0.02f)
            )
            assertTrue(
                "Expected operator $tag foreground stroke to match onSecondaryContainer ($onSecondaryTxt)",
                hasForegroundStrokePixel(bitmap, bounds, onSecondaryTxt)
            )
        }

        for (sciTag in scientificTags) {
            val bounds = composeTestRule.onNodeWithTag(sciTag).fetchSemanticsNode().boundsInRoot
            val bgSample = sampleButtonBg(bitmap, bounds)
            assertTrue(
                "Expected scientific key $sciTag background ($bgSample) to match secondaryContainer ($secondaryBg)",
                colorsApproxEqual(bgSample, secondaryBg, 0.02f)
            )
        }

        val untouchedNumberTags = listOf(
            "btn_0", "btn_1", "btn_2", "btn_3", "btn_4",
            "btn_5", "btn_6", "btn_7", "btn_8", "btn_9",
            "btn_.", "btn_backspace"
        )
        for (numTag in untouchedNumberTags) {
            val bounds = composeTestRule.onNodeWithTag(numTag).fetchSemanticsNode().boundsInRoot
            val bgSample = sampleButtonBg(bitmap, bounds)
            assertTrue(
                "Expected $numTag background ($bgSample) to stay surfaceContainerHigh ($numberBg)",
                colorsApproxEqual(bgSample, numberBg, 0.02f)
            )
            assertFalse(
                "Expected $numTag background ($bgSample) not to change to secondaryContainer ($secondaryBg)",
                colorsApproxEqual(bgSample, secondaryBg, 0.02f)
            )
        }

        val eqBounds = composeTestRule.onNodeWithTag("btn_=").fetchSemanticsNode().boundsInRoot
        val eqBgSample = sampleButtonBg(bitmap, eqBounds)
        assertTrue(
            "Expected btn_= background ($eqBgSample) to use primary ($primaryBg)",
            colorsApproxEqual(eqBgSample, primaryBg, 0.02f)
        )
        assertFalse(
            "Expected btn_= background ($eqBgSample) not to match secondaryContainer ($secondaryBg)",
            colorsApproxEqual(eqBgSample, secondaryBg, 0.02f)
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
    fun testPortraitBackspace_usesNumberKeyColorsInDarkAndLightThemes() {
        viewModel.setThemeMode(ThemeMode.DARK)
        assertBackspaceMatchesNumberColors(operatorTag = "btn_+")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
    fun testPortraitBackspace_lightTheme_usesNumberKeyColors() {
        viewModel.setThemeMode(ThemeMode.LIGHT)
        assertBackspaceMatchesNumberColors(operatorTag = "btn_+")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w840dp-h390dp-land", sdk = [34])
    fun testLandscapeBackspace_usesNumberKeyColors() {
        viewModel.setThemeMode(ThemeMode.DARK)
        assertBackspaceMatchesNumberColors(operatorTag = "btn_÷")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
    fun testPortraitOperatorColors_syncWithAcAndScientific_darkTheme() {
        viewModel.setThemeMode(ThemeMode.DARK)
        assertOperatorsSyncedWithAcAndScientific(
            expandPortraitScientific = true,
            scientificTags = listOf(
                "btn_√", "btn_π", "btn_^", "btn_!",
                "btn_Deg", "btn_sin", "btn_cos", "btn_tan",
                "btn_Inv", "btn_e", "btn_ln", "btn_log"
            )
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
    fun testPortraitOperatorColors_syncWithAc_lightTheme() {
        viewModel.setThemeMode(ThemeMode.LIGHT)
        assertOperatorsSyncedWithAcAndScientific()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w840dp-h390dp-land", sdk = [34])
    fun testLandscapeOperatorColors_syncWithAcAndScientific_darkTheme() {
        viewModel.setThemeMode(ThemeMode.DARK)
        assertOperatorsSyncedWithAcAndScientific(
            scientificTags = listOf(
                "btn_√", "btn_π", "btn_^", "btn_!",
                "btn_Deg", "btn_sin", "btn_cos", "btn_tan",
                "btn_Inv", "btn_e", "btn_ln", "btn_log"
            )
        )
    }

    @Test
    fun testMaterial3Expressive_motionSchemeToolbarAndMorphingButtonsWork() = runBlocking {
        val dao = AppDatabase.getDatabase(application).historyDao()
        dao.deleteAllHistory()
        dao.insertHistory(
            HistoryEntry(expression = "2+3", result = "5", timestamp = System.currentTimeMillis())
        )

        var activeScheme: MotionScheme? = null
        composeTestRule.setContent {
            MyApplicationTheme {
                activeScheme = MaterialTheme.motionScheme
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        assertEquals(MotionScheme.expressive(), activeScheme)
        composeTestRule.onNodeWithTag("top_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_toggle_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_options_button").assertIsDisplayed()

        // Verify spring press-and-release morphing interaction still inputs cleanly
        composeTestRule.onNodeWithTag("btn_7").performTouchInput {
            down(center)
            advanceEventTime(120)
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("7")

        // Open history and verify inline expressive clear button in history header
        composeTestRule.onNodeWithTag("history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_clear_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_history_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(dao.getAllHistory().first().isEmpty())
    }

    @Test
    fun testHeavyCalculation_showsAndClearsWavyProgressIndicator() {
        val pausedDispatcher = StandardTestDispatcher()
        viewModel.evaluationDispatcher = pausedDispatcher

        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }

        // Trigger heavy expression matching HEAVY_EXPONENT_REGEX: 10^10000
        composeTestRule.onNodeWithTag("btn_1").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("scientific_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_^").performClick()
        composeTestRule.onNodeWithTag("btn_1").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("btn_0").performClick()
        composeTestRule.onNodeWithTag("btn_=").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()

        assertTrue("Expected isEvaluating to be true while job is paused", viewModel.isEvaluating.value)
        composeTestRule.onNodeWithTag("evaluation_progress_indicator").assertIsDisplayed()

        pausedDispatcher.scheduler.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()

        assertFalse("Expected isEvaluating to clear after job completes", viewModel.isEvaluating.value)
        composeTestRule.onNodeWithTag("evaluation_progress_indicator").assertDoesNotExist()
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("1e10000")
    }

    @Test
    @Config(qualifiers = "w840dp-h390dp-land", sdk = [34])
    fun testLandscapeSplitButton_togglesScientificPanelAndAngleMode() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        val input = composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true)
        val inputBounds = input.fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("land_scientific_toggle")
            .assertIsDisplayed()
            .assertTextEquals("Scientific")
        composeTestRule.onNodeWithTag("land_angle_mode_toggle")
            .assertIsDisplayed()
            .assertTextEquals("DEG")

        composeTestRule.onNodeWithTag("land_angle_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("land_angle_mode_toggle").assertTextEquals("RAD")
        assertTrue(viewModel.isRadMode.value)

        composeTestRule.onNodeWithTag("land_scientific_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("land_scientific_toggle").assertTextEquals("Basic")
        assertEquals(inputBounds, input.fetchSemanticsNode().boundsInRoot)
        composeTestRule.onNodeWithTag("calculator_display").performTouchInput { swipeDown() }
        composeTestRule.onNodeWithTag("history_bottom_handle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("land_scientific_toggle").assertTextEquals("Basic")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun portraitKeypadUsesLargeLabels() {
        composeTestRule.setContent {
            MyApplicationTheme { CalculatorAppScreen(viewModel = viewModel) }
        }
        for (label in listOf("7", "0", "+", "÷", "%", "=", "AC", "( )")) {
            assertKeyLabelFits(label, minimumSp = 40f)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w840dp-h390dp-land", sdk = [34])
    fun landscapeKeypadLabelsFitWithScientificPanelOpen() {
        composeTestRule.setContent {
            MyApplicationTheme { CalculatorAppScreen(viewModel = viewModel) }
        }
        composeTestRule.onNodeWithTag("land_scientific_toggle").performClick()
        for (label in listOf("7", "+", "÷", "=")) {
            assertKeyLabelFits(label, minimumSp = 28f)
        }
        assertKeyLabelFits("AC", minimumSp = 26f)
    }

    private fun assertKeyLabelFits(label: String, minimumSp: Float) {
        val results = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithTag("btn_$label")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        val fontSize = layout.layoutInput.style.fontSize.value
        assertTrue("Expected $label to be at least ${minimumSp}sp, was ${fontSize}sp", fontSize >= minimumSp)
        val limits = layout.layoutInput.constraints
        assertEquals("Expected a single line for $label", 1, layout.lineCount)
        // GetTextLayoutResult can rebuild a full-width paragraph for compact Text nodes.
        // Compare the line itself against the key's constraints.
        val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
        val lineHeight = layout.getLineBottom(0) - layout.getLineTop(0)
        assertTrue("$label is too wide for its key", lineWidth <= limits.maxWidth)
        assertTrue("$label is too tall for its key", lineHeight <= limits.maxHeight)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
    fun testKeypadButtons_areCircularPillAtRestAndNotSquare() {
        var rootView: View? = null
        var numberBg = Color.Unspecified
        var secondaryBg = Color.Unspecified
        var primaryBg = Color.Unspecified
        var keypadBg = Color.Unspecified

        viewModel.setThemeMode(ThemeMode.DARK)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                val cs = MaterialTheme.colorScheme
                numberBg = cs.surfaceContainerHigh
                secondaryBg = cs.secondaryContainer
                primaryBg = cs.primary
                keypadBg = cs.surface
                rootView = LocalView.current
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        val bitmap = captureRootBitmap(rootView)

        val checks = listOf(
            "btn_AC" to secondaryBg,
            "btn_7" to numberBg,
            "btn_+" to secondaryBg,
            "btn_backspace" to numberBg,
            "btn_=" to primaryBg
        )
        for ((tag, expectedBtnColor) in checks) {
            val bounds = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val bgSample = sampleButtonBg(bitmap, bounds)
            assertTrue(
                "Expected $tag interior ($bgSample) to match $expectedBtnColor",
                colorsApproxEqual(bgSample, expectedBtnColor, 0.02f)
            )
            // Corner at (6% W, 6% H) must fall outside a 50% circular/pill button outline onto the keypad surface
            val cornerX = (bounds.left + bounds.width * 0.06f).toInt().coerceIn(0, bitmap.width - 1)
            val cornerY = (bounds.top + bounds.height * 0.06f).toInt().coerceIn(0, bitmap.height - 1)
            val cornerColor = Color(bitmap.getPixel(cornerX, cornerY))
            assertTrue(
                "Expected $tag outer corner ($cornerColor) to match keypad surface ($keypadBg) rather than square fill ($expectedBtnColor)",
                colorsApproxEqual(cornerColor, keypadBg, 0.02f)
            )
        }
    }
}
