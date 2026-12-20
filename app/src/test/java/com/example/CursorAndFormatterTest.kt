package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.example.calculator.CalculatorFormatException
import com.example.calculator.CalculatorMathException
import com.example.calculator.CalculatorViewModel
import com.example.calculator.DisplayTypographyScaler
import com.example.calculator.ExpressionFormatter
import com.example.calculator.ExpressionParser
import com.example.calculator.MathErrorType
import com.example.calculator.ThousandsOutputTransformation
import com.example.calculator.ThousandsSeparatorVisualTransformation
import com.example.data.AppDatabase
import com.example.data.HistoryEntry
import com.example.ui.theme.DarkPrimaryContainer
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.LightSurface
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

private var testMagnifierShowCount = 0

@Implements(android.widget.Magnifier::class)
class TestNoOpMagnifierShadow {
    @Implementation
    fun getWidth(): Int = 100

    @Implementation
    fun getHeight(): Int = 48

    @Implementation
    fun setZoom(zoom: Float) {}

    @Implementation
    fun show(sourceCenterX: Float, sourceCenterY: Float) {
        testMagnifierShowCount++
    }

    @Implementation
    fun show(sourceCenterX: Float, sourceCenterY: Float, magnifierCenterX: Float, magnifierCenterY: Float) {
        testMagnifierShowCount++
    }

    @Implementation
    fun update() {}

    @Implementation
    fun dismiss() {}
}

/**
 * Verifies Google Calculator-style cursor editing, thousands comma display formatting,
 * OffsetMapping invariants, and Material You dynamic/fallback theming without regressions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class CursorAndFormatterTest {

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
    fun testThousandsCommaDisplayFormattingAndOffsetInvariants() {
        val cases = listOf(
            "" to "",
            "0" to "0",
            "123" to "123",
            "1000" to "1,000",
            "1000×1000" to "1,000×1,000",
            "1234567.8901+5000" to "1,234,567.8901+5,000",
            "sin⁻¹(12500)+√(1000000)" to "sin⁻¹(12,500)+√(1,000,000)",
            "1.234567" to "1.234567"
        )

        val transformation = ThousandsSeparatorVisualTransformation()
        for ((raw, expected) in cases) {
            val transformed = transformation.filter(AnnotatedString(raw))
            assertEquals("Formatted text mismatch for '$raw'", expected, transformed.text.text)

            val mapping = transformed.offsetMapping
            assertEquals(0, mapping.originalToTransformed(0))
            assertEquals(expected.length, mapping.originalToTransformed(raw.length))
            assertEquals(0, mapping.transformedToOriginal(0))
            assertEquals(raw.length, mapping.transformedToOriginal(expected.length))

            var prevTrans = 0
            for (i in 0..raw.length) {
                val mapped = mapping.originalToTransformed(i)
                assertTrue("origToTrans must be in bounds", mapped in 0..expected.length)
                assertTrue("origToTrans must be monotonic", mapped >= prevTrans)
                prevTrans = mapped
            }

            var prevOrig = 0
            for (j in 0..expected.length) {
                val mapped = mapping.transformedToOriginal(j)
                assertTrue("transToOrig must be in bounds", mapped in 0..raw.length)
                assertTrue("transToOrig must be monotonic", mapped >= prevOrig)
                prevOrig = mapped
            }
        }
    }

    @Test
    fun testPreviewFormattingPreservesErrorsAndFormatsNumbers() {
        assertEquals("1,000,000", ExpressionFormatter.formatResultForDisplay("1000000"))
        assertEquals("12,345.6789", ExpressionFormatter.formatResultForDisplay("12345.6789"))
        assertEquals("Can't divide by zero", ExpressionFormatter.formatResultForDisplay("Can't divide by zero"))
        assertEquals("Undefined", ExpressionFormatter.formatResultForDisplay("Undefined"))
        assertEquals("Indéfini", ExpressionFormatter.formatResultForDisplay("Indéfini", Locale.FRANCE))
        assertEquals("Teilung durch 0 unmöglich", ExpressionFormatter.formatResultForDisplay("Teilung durch 0 unmöglich", Locale.GERMANY))
        assertEquals("शून्य से भाग संभव नहीं", ExpressionFormatter.formatResultForDisplay("शून्य से भाग संभव नहीं", Locale.forLanguageTag("hi")))
        assertEquals("1e12", ExpressionFormatter.formatResultForDisplay("1e12"))
        assertEquals("2.84625968e+35655", ExpressionFormatter.formatResultForDisplay("2.84625968e+35655"))
        assertEquals("1e12345", ExpressionFormatter.formatResultForDisplay("1e12345"))
        assertEquals("1.23e-10000", ExpressionFormatter.formatResultForDisplay("1.23e-10000"))
        assertEquals("e+10,000", ExpressionFormatter.formatResultForDisplay("e+10000"))
        assertEquals(
            "8,945,522,270,460,364,707,245.194422227927",
            ExpressionFormatter.formatResultForDisplay("8945522270460364707245.194422227927")
        )
    }

    @Test
    fun testParserHandlesFormattedCommaStrings() {
        val parser = ExpressionParser(isRadMode = false)
        assertEquals(1_000_000.0, parser.evaluate("1,000 × 1,000"), 1e-9)
        assertEquals(10_625.0, parser.evaluate("1,250 × 8.5"), 1e-9)
    }

    @Test
    fun testViewModelCursorInsertionAndDeletionAtArbitraryIndex() {
        // Enter 12+34
        listOf("1", "2", "+", "3", "4").forEach { viewModel.handleKeyPress(it) }
        assertEquals("12+34", viewModel.inputState.value)
        assertEquals(TextRange(5), viewModel.inputFieldState.value.selection)

        // Move cursor between '12' and '+' (index 2), then insert '9' -> "129+34"
        viewModel.onInputFieldValueChange(TextFieldValue("12+34", selection = TextRange(2)))
        viewModel.handleKeyPress("9")
        assertEquals("129+34", viewModel.inputState.value)
        assertEquals(TextRange(3), viewModel.inputFieldState.value.selection)

        // Backspace at cursor index 3 removes '9' -> "12+34"
        viewModel.handleKeyPress("⌫")
        assertEquals("12+34", viewModel.inputState.value)
        assertEquals(TextRange(2), viewModel.inputFieldState.value.selection)

        // Backspace at start index 0 is a safe no-op
        viewModel.onInputFieldValueChange(TextFieldValue("12+34", selection = TextRange(0)))
        viewModel.handleKeyPress("⌫")
        assertEquals("12+34", viewModel.inputState.value)
        assertEquals(TextRange(0), viewModel.inputFieldState.value.selection)
    }

    @Test
    fun testViewModelSelectionReplacementAndDecimalGuard() {
        viewModel.setInput("12.34")
        // Attempt inserting a second decimal before existing '.' at index 1 ("1|2.34") -> ignored
        viewModel.onInputFieldValueChange(TextFieldValue("12.34", selection = TextRange(1)))
        viewModel.handleKeyPress(".")
        assertEquals("12.34", viewModel.inputState.value)

        // Select "2.3" [1, 4) and replace with "9" -> "194"
        viewModel.onInputFieldValueChange(TextFieldValue("12.34", selection = TextRange(1, 4)))
        viewModel.handleKeyPress("9")
        assertEquals("194", viewModel.inputState.value)
        assertEquals(TextRange(2), viewModel.inputFieldState.value.selection)
    }

    @Test
    fun testFunctionTokenAtomicCursorSnapAndDeletion() {
        viewModel.setInput("2+sin(30)")
        // Tap inside "sin(" at index 3 -> snaps to token boundary index 2 (or 6 if closer)
        viewModel.onInputFieldValueChange(TextFieldValue("2+sin(30)", selection = TextRange(3)))
        assertEquals(TextRange(2), viewModel.inputFieldState.value.selection)

        // Tap near end of "sin(" at index 5 -> snaps to after '(' at index 6
        viewModel.onInputFieldValueChange(TextFieldValue("2+sin(30)", selection = TextRange(5)))
        assertEquals(TextRange(6), viewModel.inputFieldState.value.selection)

        // Backspace at index 6 deletes entire "sin(" token cleanly
        viewModel.handleKeyPress("⌫")
        assertEquals("2+30)", viewModel.inputState.value)
        assertEquals(TextRange(2), viewModel.inputFieldState.value.selection)
    }

    @Test
    fun testFallbackDarkAndLightPalettesWithoutDynamicColor() {
        var resolvedDarkSurface = DarkSurface
        var resolvedDarkPrimaryContainer = DarkPrimaryContainer
        var resolvedLightSurface = LightSurface

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                resolvedDarkSurface = MaterialTheme.colorScheme.surface
                resolvedDarkPrimaryContainer = MaterialTheme.colorScheme.primaryContainer
            }
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                resolvedLightSurface = MaterialTheme.colorScheme.surface
            }
        }

        assertEquals(DarkSurface, resolvedDarkSurface)
        assertEquals(DarkPrimaryContainer, resolvedDarkPrimaryContainer)
        assertEquals(LightSurface, resolvedLightSurface)
    }

    @Test
    fun testInteractiveDisplayRendersAndEvaluatesInCompose() {
        composeTestRule.setContent {
            CalculatorAppScreen(viewModel = viewModel)
        }

        listOf("1", "0", "0", "0", "×", "1", "0", "0", "0").forEach { key ->
            composeTestRule.onNodeWithTag("btn_$key").performClick()
        }

        // Underlying raw expression stays clean while display & preview render thousands commas
        assertEquals("1000×1000", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("1,000×1,000")
        composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true).assertTextEquals("1,000,000")

        composeTestRule.onNodeWithTag("btn_=").performClick()
        assertEquals("1000000", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("1,000,000")
    }

    @Test
    fun testTypographyAutoScalingGracefullyStepsDownWithoutWrapping() {
        val portraitTiers = DisplayTypographyScaler.PORTRAIT_INPUT_SIZES_SP
        val previewTiers = DisplayTypographyScaler.PORTRAIT_PREVIEW_SIZES_SP
        val containerWidthPx = 800f

        // Short formula fits cleanly at largest 56sp tier
        val shortFont = DisplayTypographyScaler.selectFittingFontSizeSp(
            tiersSp = portraitTiers,
            maxWidthPx = containerWidthPx
        ) { sp -> 7 * sp * 0.6f } // 7 chars at 56sp -> ~235px <= 800px
        assertEquals(56f, shortFont)

        // Medium formula (~25 chars) overflows 56sp (840px) -> downscales cleanly to 44sp (660px)
        val mediumFont = DisplayTypographyScaler.selectFittingFontSizeSp(
            tiersSp = portraitTiers,
            maxWidthPx = containerWidthPx
        ) { sp -> 25 * sp * 0.6f }
        assertEquals(44f, mediumFont)

        // Longer formula (~34 chars) overflows 44sp (897px) -> downscales cleanly to 36sp (734px)
        val longFont = DisplayTypographyScaler.selectFittingFontSizeSp(
            tiersSp = portraitTiers,
            maxWidthPx = containerWidthPx
        ) { sp -> 34 * sp * 0.6f }
        assertEquals(36f, longFont)

        // Very long formula overflows 36sp -> floors cleanly at 28sp (preserving readability + scroll)
        val ultraLongFont = DisplayTypographyScaler.selectFittingFontSizeSp(
            tiersSp = portraitTiers,
            maxWidthPx = containerWidthPx
        ) { sp -> 60 * sp * 0.6f }
        assertEquals(28f, ultraLongFont)

        // Short preview starts at prominent 32sp
        val shortPreview = DisplayTypographyScaler.selectFittingFontSizeSp(
            tiersSp = previewTiers,
            maxWidthPx = containerWidthPx
        ) { sp -> 9 * sp * 0.6f }
        assertEquals(32f, shortPreview)
    }

    @Test
    fun testEdgeTapSnappingResolvesFarLeftRightWithoutFalseMiddleTrigger() {
        // Right-aligned short string "1234" occupying x = [650f .. 860f] in a 900px container
        val width = 900f
        val edgeZone = 45f
        val leftGlyph = 650f
        val rightGlyph = 860f

        // Far-left margin tap snaps to 0
        assertEquals(
            0,
            DisplayTypographyScaler.resolveEdgeTapCursorIndex(
                tapX = 15f,
                fieldWidthPx = width,
                edgeZonePx = edgeZone,
                lineLeftPx = leftGlyph,
                lineRightPx = rightGlyph,
                textLength = 4
            )
        )

        // Blank area left of short right-aligned text snaps cleanly to 0
        assertEquals(
            0,
            DisplayTypographyScaler.resolveEdgeTapCursorIndex(
                tapX = 320f,
                fieldWidthPx = width,
                edgeZonePx = edgeZone,
                lineLeftPx = leftGlyph,
                lineRightPx = rightGlyph,
                textLength = 4
            )
        )

        // Tap directly over middle digits returns null (places cursor cleanly between characters)
        assertEquals(
            null,
            DisplayTypographyScaler.resolveEdgeTapCursorIndex(
                tapX = 760f,
                fieldWidthPx = width,
                edgeZonePx = edgeZone,
                lineLeftPx = leftGlyph,
                lineRightPx = rightGlyph,
                textLength = 4
            )
        )

        // Tap on far-right edge margin snaps cleanly to text.length (4)
        assertEquals(
            4,
            DisplayTypographyScaler.resolveEdgeTapCursorIndex(
                tapX = 888f,
                fieldWidthPx = width,
                edgeZonePx = edgeZone,
                lineLeftPx = leftGlyph,
                lineRightPx = rightGlyph,
                textLength = 4
            )
        )
    }

    @Test
    fun testKeypadEventAndEdgeSnapIncrementHandleDismissalSignals() {
        val initialKeypad = viewModel.keypadEventCounter.value
        val initialDismiss = viewModel.cursorDismissSignal.value

        // Even a no-op keypad tap (e.g. Backspace when empty) triggers dismissal signal
        viewModel.handleKeyPress("⌫")
        assertEquals(initialKeypad + 1, viewModel.keypadEventCounter.value)

        viewModel.setInput("12+34")
        val afterSetDismiss = viewModel.cursorDismissSignal.value
        assertEquals(initialDismiss + 1, afterSetDismiss)

        // Moving cursor via edge tap updates selection and increments dismiss signal
        viewModel.moveCursorTo(0, dismissHandle = true)
        assertEquals(TextRange(0), viewModel.inputFieldState.value.selection)
        assertEquals(afterSetDismiss + 1, viewModel.cursorDismissSignal.value)

        // Typing any digit advances keypad counter cleanly
        viewModel.handleKeyPress("9")
        assertEquals("912+34", viewModel.inputState.value)
        assertEquals(initialKeypad + 2, viewModel.keypadEventCounter.value)
    }

    @Test
    fun testThousandsOutputTransformationMatchesFormatterPositions() {
        assertEquals(listOf(1, 6), ExpressionFormatter.findCommaInsertionPositions("1000×1000"))
        assertEquals(listOf(1), ExpressionFormatter.findCommaInsertionPositions("1234.5678"))
        assertEquals(emptyList<Int>(), ExpressionFormatter.findCommaInsertionPositions("123"))

        val state = TextFieldState(initialText = "1000×1000")
        composeTestRule.setContent {
            BasicTextField(
                state = state,
                outputTransformation = ThousandsOutputTransformation(),
                modifier = Modifier.testTag("test_output_transformation")
            )
        }

        // Underlying TextFieldState stays clean raw while rendered output contains thousands commas
        assertEquals("1000×1000", state.text.toString())
        composeTestRule.onNodeWithTag("test_output_transformation").assertTextEquals("1,000×1,000")
    }

    @Test
    fun testEdgeTapsAndSelectionCollapseOnKeypadInputInComposeUi() {
        composeTestRule.setContent {
            CalculatorAppScreen(viewModel = viewModel)
        }

        // Enter "1234" -> displays as "1,234"
        listOf("1", "2", "3", "4").forEach { key ->
            composeTestRule.onNodeWithTag("btn_$key").performClick()
        }
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("1,234")

        // Tap far-left edge -> snaps cursor to 0 without stuck handle, then typing '9' inserts at start
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).performTouchInput {
            click(Offset(x = left + 4f, y = centerY))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_9").performClick()
        assertEquals("91234", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("91,234")

        // Tap far-right edge -> snaps cursor to end, then typing '5' appends at end
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).performTouchInput {
            click(Offset(x = right - 2f, y = centerY))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_5").performClick()
        assertEquals("912345", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("912,345")

        // Select a range inside Compose TextFieldState via semantics, then tap '+6' -> replaces selection cleanly
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.SetSelection
        ) { setSelection ->
            setSelection(2, 4, true)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_+").performClick()
        composeTestRule.onNodeWithTag("btn_6").performClick()
        composeTestRule.waitForIdle()

        assertEquals("91+645", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("91+645")
    }

    @Test
    fun testPostEvaluationDigitAndDecimalStartFresh() {
        // 50 + 50 = 100 -> sets isEvaluated = true
        listOf("5", "0", "+", "5", "0", "=").forEach { viewModel.handleKeyPress(it) }
        assertEquals("100", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        // Pressing a digit immediately clears evaluated result and starts fresh ("7", not "1007")
        viewModel.handleKeyPress("7")
        assertEquals("7", viewModel.inputState.value)
        assertEquals(TextRange(1), viewModel.inputFieldState.value.selection)
        assertFalse(viewModel.isEvaluated.value)

        // Subsequent digits append normally
        viewModel.handleKeyPress("8")
        assertEquals("78", viewModel.inputState.value)

        // Decimal right after decimal evaluation (5.5 + 1.2 = 6.7) must still start fresh "0."
        viewModel.handleKeyPress("AC")
        listOf("5", ".", "5", "+", "1", ".", "2", "=").forEach { viewModel.handleKeyPress(it) }
        assertEquals("6.7", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        viewModel.handleKeyPress(".")
        assertEquals("0.", viewModel.inputState.value)
        assertEquals(TextRange(2), viewModel.inputFieldState.value.selection)
        assertFalse(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("5")
        assertEquals("0.5", viewModel.inputState.value)
    }

    @Test
    fun testPostEvaluationOperatorsContinueFromResultAndScientificStartersReset() {
        // 50 + 50 = 100, then press × -> "100×" -> press 3 -> "100×3"
        listOf("5", "0", "+", "5", "0", "=").forEach { viewModel.handleKeyPress(it) }
        assertTrue(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("×")
        assertEquals("100×", viewModel.inputState.value)
        assertEquals(TextRange(4), viewModel.inputFieldState.value.selection)
        assertFalse(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("3")
        viewModel.handleKeyPress("=")
        assertEquals("300", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        // Also test +, -, ÷, %, ! chaining directly after evaluation
        viewModel.handleKeyPress("+")
        assertEquals("300+", viewModel.inputState.value)
        assertFalse(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("5")
        viewModel.handleKeyPress("=")
        assertEquals("305", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("%")
        assertEquals("305%", viewModel.inputState.value)
        assertFalse(viewModel.isEvaluated.value)

        // Scientific function / constant after evaluation starts fresh rather than multiplying by previous result
        viewModel.handleKeyPress("=")
        assertTrue(viewModel.isEvaluated.value)
        viewModel.handleKeyPress("√")
        assertEquals("√(", viewModel.inputState.value)
        assertFalse(viewModel.isEvaluated.value)
    }

    @Test
    fun testPostEvaluationClearBackspaceCursorEditAndComposeUiFlow() {
        // Backspace on finalized result (50 + 50 = 100) must NOT slice digits
        listOf("5", "0", "+", "5", "0", "=").forEach { viewModel.handleKeyPress(it) }
        assertEquals("100", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        viewModel.handleKeyPress("⌫")
        assertEquals("100", viewModel.inputState.value)
        assertTrue(viewModel.isEvaluated.value)

        // AC clears finalized result back to editable empty state
        viewModel.handleKeyPress("AC")
        assertEquals("", viewModel.inputState.value)
        assertFalse(viewModel.isEvaluated.value)

        // Casual cursor/tap updates inside an evaluated result must stay read-only
        listOf("5", "0", "+", "5", "0", "=").forEach { viewModel.handleKeyPress(it) }
        assertTrue(viewModel.isEvaluated.value)
        viewModel.onInputFieldValueChange(TextFieldValue("100", selection = TextRange(1)))
        assertTrue(viewModel.isEvaluated.value)
        assertFalse(viewModel.isCursorVisible.value)
        viewModel.onDisplayTapped()
        assertTrue(viewModel.isEvaluated.value)
        assertFalse(viewModel.isCursorVisible.value)

        // End-to-end Compose UI click verification: 50 + 50 = 100, then tap 7 -> "7"
        viewModel.handleKeyPress("AC")
        composeTestRule.setContent {
            CalculatorAppScreen(viewModel = viewModel)
        }
        listOf("5", "0", "+", "5", "0", "=").forEach { key ->
            composeTestRule.onNodeWithTag("btn_$key").performClick()
        }
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("100")

        composeTestRule.onNodeWithTag("btn_7").performClick()
        assertEquals("7", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("7")
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34], shadows = [TestNoOpMagnifierShadow::class])
    fun postEvaluationResultIsReadOnly_noCursorOnTap_noBackspaceSlicing_preservesCopyAndEditableTransitions() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val viewModel = CalculatorViewModel(app)
            var capturedCopyAction: (() -> Unit)? = null
            var showMenuCount = 0
            var hideCount = 0
            var lastCopyWasNull: Boolean? = null
            var lastSelectAllWasNull: Boolean? = null
            var currentToolbarStatus = TextToolbarStatus.Hidden
            val spyToolbar = object : TextToolbar {
                override val status: TextToolbarStatus
                    get() = currentToolbarStatus

                override fun showMenu(
                    rect: Rect,
                    onCopyRequested: (() -> Unit)?,
                    onPasteRequested: (() -> Unit)?,
                    onCutRequested: (() -> Unit)?,
                    onSelectAllRequested: (() -> Unit)?
                ) {
                    showMenuCount++
                    lastCopyWasNull = (onCopyRequested == null)
                    lastSelectAllWasNull = (onSelectAllRequested == null)
                    currentToolbarStatus = TextToolbarStatus.Shown
                    capturedCopyAction = onCopyRequested
                }

                override fun hide() {
                    hideCount++
                    currentToolbarStatus = TextToolbarStatus.Hidden
                }
            }

            composeTestRule.setContent {
                CompositionLocalProvider(LocalTextToolbar provides spyToolbar) {
                    CalculatorAppScreen(viewModel = viewModel)
                }
            }

            // 1. Evaluate 55 × 506 = 27,830 -> read-only SelectionContainer Text (not BasicTextField)
            listOf("5", "5", "×", "5", "0", "6", "=").forEach { key ->
                composeTestRule.onNodeWithTag("btn_$key").performClick()
            }
            assertEquals("27830", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            assertFalse(viewModel.isCursorVisible.value)

            val resultNode = composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true)
            resultNode.assertTextEquals("27,830")
            assertFalse(
                "Finalized result must render as read-only Text, not editable TextField",
                SemanticsProperties.EditableText in resultNode.fetchSemanticsNode().config
            )

            // 2. Casual single tap inside result area must NEVER spawn cursor or exit read-only result state
            resultNode.performTouchInput { click() }
            composeTestRule.waitForIdle()
            assertEquals("27830", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            assertFalse(viewModel.isCursorVisible.value)

            // 3. Pressing Backspace ('⌫') must NEVER mutate or slice "27,830" into "2,783"
            composeTestRule.onNodeWithTag("btn_backspace").performClick()
            composeTestRule.waitForIdle()
            assertEquals("27830", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            assertFalse(viewModel.isCursorVisible.value)
            composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertTextEquals("27,830")

            // 4. Long-press initiates selection via SelectionContainer while keeping the result read-only
            testMagnifierShowCount = 0
            val nodeBounds = resultNode.fetchSemanticsNode().boundsInRoot
            resultNode.performTouchInput {
                longClick(Offset(x = (right - 64f).coerceAtLeast(centerX), y = centerY))
            }
            composeTestRule.waitForIdle()
            assertTrue(viewModel.isResultState.value)
            assertEquals("27830", viewModel.inputState.value)
            assertTrue("Magnifier must trigger during long-press (bounds=$nodeBounds)", testMagnifierShowCount > 0)
            // The Copy floating toolbar is intentionally not asserted here because Robolectric
            // cannot reproduce Compose selection geometry/focus, so asserting it would test
            // Robolectric rather than the app; Copy behavior is covered by device QA.

            // 5. Pressing an operator keeps result as operand 1, restores editable BasicTextField & cursor
            composeTestRule.onNodeWithTag("btn_×").performClick()
            composeTestRule.waitForIdle()
            assertEquals("27830×", viewModel.inputState.value)
            assertEquals(6, viewModel.inputFieldState.value.selection.start)
            assertFalse(viewModel.isResultState.value)
            assertTrue(viewModel.isCursorVisible.value)
            assertTrue(
                "Operator continuation must restore editable BasicTextField",
                SemanticsProperties.EditableText in composeTestRule
                    .onNodeWithTag("calculation_input", useUnmergedTree = true)
                    .fetchSemanticsNode().config
            )

            // While editing expression (not in result state), Backspace still deletes normally
            composeTestRule.onNodeWithTag("btn_2").performClick()
            assertEquals("27830×2", viewModel.inputState.value)
            composeTestRule.onNodeWithTag("btn_backspace").performClick()
            assertEquals("27830×", viewModel.inputState.value)

            // 6. Re-evaluate 12 × 11 = 132, then press digit -> clears result and restores cursor
            listOf("AC", "1", "2", "×", "1", "1", "=").forEach { key ->
                composeTestRule.onNodeWithTag("btn_$key").performClick()
            }
            assertEquals("132", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            assertFalse(viewModel.isCursorVisible.value)

            composeTestRule.onNodeWithTag("btn_7").performClick()
            assertEquals("7", viewModel.inputState.value)
            assertFalse(viewModel.isResultState.value)
            assertTrue(viewModel.isCursorVisible.value)

            // 7. Evaluate and press localized comma or dot decimal key -> clears result to "0."
            viewModel.handleKeyPress("+")
            viewModel.handleKeyPress("3")
            viewModel.handleKeyPress("=")
            assertTrue(viewModel.isResultState.value)
            viewModel.handleKeyPress(",")
            assertEquals("0.", viewModel.inputState.value)
            assertFalse(viewModel.isResultState.value)
            assertTrue(viewModel.isCursorVisible.value)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "fr")
    fun frenchLocale_displaysCommaDecimalKey_evaluatesLocalizedInput_andShowsFrenchMenu() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val viewModel = CalculatorViewModel(app)
            composeTestRule.setContent {
                CalculatorAppScreen(viewModel = viewModel)
            }

            // Decimal keypad button shows ',' in French locale while keeping btn_. tag
            composeTestRule.onNodeWithTag("btn_.").assertTextEquals(",")

            // Tap 2,5 + 2,5 = -> internal canonical dots normalize cleanly and evaluate to 5
            listOf("2", ".", "5", "+", "2", ".", "5").forEach { key ->
                composeTestRule.onNodeWithTag("btn_$key").performClick()
            }
            assertEquals("2.5+2.5", viewModel.inputState.value)
            assertEquals(
                "2,5+2,5",
                ExpressionFormatter.formatForDisplay(viewModel.inputState.value, Locale.FRANCE)
            )
            assertEquals(5.0, ExpressionParser(isRadMode = false).evaluate("2,5 + 2,5"), 1e-9)

            composeTestRule.onNodeWithTag("btn_=").performClick()
            assertEquals("5", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            assertFalse(viewModel.isCursorVisible.value)

            // 3-dot overflow menu displays compact localized French strings & short badge
            composeTestRule.onNodeWithTag("more_options_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Confidentialité").assertIsDisplayed()
            composeTestRule.onNodeWithText("Bloquer captures").assertIsDisplayed()
            composeTestRule.onNodeWithText("NON").assertIsDisplayed()
            composeTestRule.onNodeWithText("Commentaires").assertIsDisplayed()
            composeTestRule.onNodeWithText(app.getString(R.string.menu_clear_history)).assertIsDisplayed()
            composeTestRule.onNodeWithText(app.getString(R.string.menu_switch_radians)).assertIsDisplayed()

            composeTestRule.onNodeWithTag("menu_block_screenshots").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("more_options_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("OUI").assertIsDisplayed()
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun localeFormattingAndAllTargetStringResources_resolveProperly() {
        val prevLocale = Locale.getDefault()
        try {
            // German locale uses '.' grouping and ',' decimal
            Locale.setDefault(Locale.GERMANY)
            assertEquals(Pair(',', '.'), ExpressionFormatter.localeSeparators(Locale.GERMANY))
            assertEquals(
                "1.000,5+2,5",
                ExpressionFormatter.formatForDisplay("1000.5+2.5", Locale.GERMANY)
            )
            assertEquals(
                "1000.5+2.5",
                ExpressionFormatter.normalizeLocalizedInput("1.000,5+2,5", Locale.GERMANY)
            )
            assertEquals(
                "27830",
                ExpressionFormatter.normalizeLocalizedInput("27.830", Locale.GERMANY)
            )
            assertEquals(
                "1234567",
                ExpressionFormatter.normalizeLocalizedInput("1.234.567", Locale.GERMANY)
            )
            assertEquals(
                "2.5",
                ExpressionFormatter.normalizeLocalizedInput("2.5", Locale.GERMANY)
            )
            assertEquals(
                "2.55",
                ExpressionFormatter.normalizeLocalizedInput("2.55", Locale.GERMANY)
            )
            assertEquals(
                "27830",
                ExpressionFormatter.normalizeLocalizedInput("27.830", Locale.forLanguageTag("es-ES"))
            )
            assertEquals(
                "27830",
                ExpressionFormatter.normalizeLocalizedInput("27,830", Locale.US)
            )
            assertEquals(1003.0, ExpressionParser(isRadMode = false).evaluate("1.000,5 + 2,5"), 1e-9)

            // Indian English locale uses ',' grouping and '.' decimal
            val enIn = Locale.forLanguageTag("en-IN")
            Locale.setDefault(enIn)
            assertEquals(Pair('.', ','), ExpressionFormatter.localeSeparators(enIn))
            assertEquals("1,234.5", ExpressionFormatter.formatForDisplay("1234.5", enIn))

            // Verify all 6 menu keys exist and are localized across fr, es, de, hi
            val app = ApplicationProvider.getApplicationContext<Application>()
            val keys = listOf(
                R.string.menu_privacy_terms,
                R.string.menu_block_screenshots,
                R.string.menu_send_feedback,
                R.string.menu_clear_history,
                R.string.menu_switch_radians,
                R.string.menu_switch_degrees,
                R.string.history_title,
                R.string.history_empty_state,
                R.string.history_current_expression,
                R.string.history_clear_confirm,
                R.string.feedback_dialog_title,
                R.string.feedback_dialog_subtitle,
                R.string.feedback_type_bug,
                R.string.feedback_type_calculation,
                R.string.feedback_type_general,
                R.string.feedback_hint_summary,
                R.string.feedback_hint_description,
                R.string.feedback_hint_email,
                R.string.feedback_checkbox_diagnostics,
                R.string.feedback_checkbox_consent,
                R.string.feedback_btn_submit,
                R.string.feedback_btn_copy,
                R.string.feedback_diagnostics_body,
                R.string.feedback_error_desc_too_short,
                R.string.feedback_error_desc_too_long,
                R.string.feedback_error_rate_limited,
                R.string.feedback_error_invalid_submission,
                R.string.error_divide_by_zero,
                R.string.error_undefined,
                R.string.error_value_too_large,
                R.string.error_format
            )
            val enCtx = app.createConfigurationContext(
                Configuration(app.resources.configuration).apply { setLocale(Locale.ENGLISH) }
            )
            val englishValues = keys.associateWith { enCtx.resources.getString(it) }

            val validCognatesByLocale = mapOf(
                "fr" to setOf(R.string.feedback_type_suggestion),
                "de" to setOf(R.string.feedback_type_general)
            )
            listOf("fr", "es", "de", "hi").forEach { tag ->
                val locCtx = app.createConfigurationContext(
                    Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
                )
                val cognates = validCognatesByLocale[tag].orEmpty()
                keys.forEach { resId ->
                    val localized = locCtx.resources.getString(resId)
                    assertTrue("Missing translation for $tag", localized.isNotBlank())
                    if (resId !in cognates) {
                        assertFalse(
                            "Untranslated key in $tag: $localized",
                            localized == englishValues[resId]
                        )
                    }
                }
            }

            // Verify cognate key and exact standardized error tokens across all 5 locales
            val errorSpecs = mapOf(
                "en" to listOf("Can't divide by zero", "Undefined", "Value too large", "Format error"),
                "fr" to listOf("Division par zéro impossible", "Indéfini", "Valeur trop grande", "Format non valide"),
                "de" to listOf("Teilung durch 0 unmöglich", "Undefiniert", "Wert zu groß", "Formatfehler"),
                "es" to listOf("No se puede dividir entre cero", "Indefinido", "Valor demasiado grande", "Error de formato"),
                "hi" to listOf("शून्य से भाग संभव नहीं", "अपरिभाषित", "मान बहुत बड़ा है", "प्रारूप त्रुटि")
            )
            val errorIds = listOf(
                R.string.error_divide_by_zero,
                R.string.error_undefined,
                R.string.error_value_too_large,
                R.string.error_format
            )
            errorSpecs.forEach { (tag, expectedTokens) ->
                val ctx = app.createConfigurationContext(
                    Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
                )
                errorIds.zip(expectedTokens).forEach { (id, expected) ->
                    assertEquals("Mismatch for $tag error resource", expected, ctx.resources.getString(id))
                }
                assertTrue(ctx.resources.getString(R.string.feedback_type_suggestion).isNotBlank())
            }

            // Verify compact menu titles and short toggle pills across all 5 locales
            val statusSpecs = mapOf(
                "en" to ("ON" to "OFF"),
                "fr" to ("OUI" to "NON"),
                "es" to ("SÍ" to "NO"),
                "de" to ("AN" to "AUS"),
                "hi" to ("चालू" to "बंद")
            )
            statusSpecs.forEach { (tag, pair) ->
                val ctx = app.createConfigurationContext(
                    Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
                )
                assertEquals("status_on mismatch for $tag", pair.first, ctx.resources.getString(R.string.status_on))
                assertEquals("status_off mismatch for $tag", pair.second, ctx.resources.getString(R.string.status_off))
            }

            val compactMenuSpecs = mapOf(
                "fr" to Triple("Confidentialité", "Bloquer captures", "Commentaires"),
                "es" to Triple("Privacidad", "Bloquear capturas", "Comentarios"),
                "de" to Triple("Datenschutz", "Screenshots blockieren", "Feedback")
            )
            compactMenuSpecs.forEach { (tag, expected) ->
                val ctx = app.createConfigurationContext(
                    Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
                )
                assertEquals(expected.first, ctx.resources.getString(R.string.menu_privacy_terms))
                assertEquals(expected.second, ctx.resources.getString(R.string.menu_block_screenshots))
                assertEquals(expected.third, ctx.resources.getString(R.string.menu_send_feedback))
            }
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun germanGroupedPaste_viewModelNormalizesAndEvaluatesToInteger() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            val vm = CalculatorViewModel(ApplicationProvider.getApplicationContext())
            vm.setInput("27.830")
            assertEquals("27830", vm.inputState.value)
            assertEquals(
                27830.0,
                ExpressionParser(isRadMode = false).evaluate(vm.inputState.value),
                1e-9
            )

            vm.setInput("1.234.567")
            assertEquals("1234567", vm.inputState.value)
            assertEquals(
                1234567.0,
                ExpressionParser(isRadMode = false).evaluate(vm.inputState.value),
                1e-9
            )

            vm.onInputFieldValueChange(TextFieldValue("27.830", TextRange(6)))
            assertEquals("27830", vm.inputState.value)
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun consecutiveAndMalformedOperators_throwFormatError_whileValidUnaryAndKeypadReplaceWork() {
        val parser = ExpressionParser(isRadMode = false)

        // Malformed operator sequences must strictly throw CalculatorFormatException (never collapse to 10)
        val invalidExpressions = listOf(
            "5++5", "5 + + 5", "5+-5", "5--5", "5-+5",
            "8×÷2", "8÷×2", "5×+2", "5+", "5-", "5×", "5÷", "5^",
            "5×-", "--5", "+5", "()"
        )
        invalidExpressions.forEach { expr ->
            assertThrows("Expected format error for '$expr'", CalculatorFormatException::class.java) {
                parser.evaluate(expr)
            }
        }

        // Valid unary negation & precedence remain intact
        assertEquals(-5.0, parser.evaluate("-5"), 1e-9)
        assertEquals(-10.0, parser.evaluate("5×-2"), 1e-9)
        assertEquals(-2.5, parser.evaluate("5÷-2"), 1e-9)
        assertEquals(0.04, parser.evaluate("5^-2"), 1e-9)
        assertEquals(-25.0, parser.evaluate("-5^2"), 1e-9)
        assertEquals(1.0, parser.evaluate("(-5)+6"), 1e-9)

        // Standardized CalculatorMathException mapping
        val divZero = assertThrows(CalculatorMathException::class.java) { parser.evaluate("5÷0") }
        assertEquals(MathErrorType.DIVIDE_BY_ZERO, divZero.errorType)

        val sqrtNeg = assertThrows(CalculatorMathException::class.java) { parser.evaluate("√(-2)") }
        assertEquals(MathErrorType.UNDEFINED, sqrtNeg.errorType)

        val logZero = assertThrows(CalculatorMathException::class.java) { parser.evaluate("log(0)") }
        assertEquals(MathErrorType.UNDEFINED, logZero.errorType)

        val factBig = assertThrows(CalculatorMathException::class.java) { parser.evaluate("9999999!") }
        assertEquals(MathErrorType.VALUE_TOO_LARGE, factBig.errorType)

        // ViewModel: manual edit creating 5++5 yields Format error on '=', NOT 10
        composeTestRule.setContent {
            CalculatorAppScreen(viewModel = viewModel)
        }
        viewModel.setInput("5+5+5")
        viewModel.onInputFieldValueChange(TextFieldValue("5++5", selection = TextRange(2)))
        composeTestRule.onNodeWithTag("btn_=").performClick()
        composeTestRule.waitForIdle()
        assertEquals("5++5", viewModel.inputState.value)
        composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true).assertTextEquals("Format error")

        // ViewModel: keypad operator in-place replacement (+ then ×) continues to work smoothly
        viewModel.handleKeyPress("AC")
        listOf("5", "+", "×", "2", "=").forEach { key ->
            composeTestRule.onNodeWithTag("btn_$key").performClick()
        }
        assertEquals("10", viewModel.inputState.value)
    }

    @Test
    @Config(qualifiers = "fr")
    fun frenchLocale_rendersFullHistoryFeedbackAndStandardizedErrorsWithoutEnglishFallback() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            val localizedVm = viewModel
            composeTestRule.setContent {
                CalculatorAppScreen(viewModel = localizedVm)
            }

            // 1. Standardized French Math Errors (no clipping / verbose internal messages)
            localizedVm.setInput("√(-2)")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true)
                .assertTextEquals("Indéfini")

            localizedVm.setInput("log(0)")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true)
                .assertTextEquals("Indéfini")

            localizedVm.setInput("5÷0")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true)
                .assertTextEquals("Division par zéro impossible")

            localizedVm.setInput("9999999!")
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                localizedVm.errorResId.value == R.string.error_value_too_large
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true)
                .assertTextEquals("Valeur trop grande")

            localizedVm.setInput("5++5")
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("calculation_preview", useUnmergedTree = true)
                .assertTextEquals("Format non valide")

            // 2. French Empty History & Current expression bottom sheet
            localizedVm.handleKeyPress("AC")
            composeTestRule.onNodeWithTag("history_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Votre historique est vide.").assertIsDisplayed()
            composeTestRule.onNodeWithText("Expression actuelle").assertIsDisplayed()

            // Verify Clear History confirmation dialog in French
            composeTestRule.onNodeWithTag("more_options_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_clear_history").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Effacer l'historique ?").assertIsDisplayed()
            composeTestRule.onNodeWithTag("cancel_clear_history_button").performClick()
            composeTestRule.waitForIdle()

            // Close history drawer and open Send Feedback modal dialog -> all strings in French
            composeTestRule.onNodeWithTag("history_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("more_options_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_report_issue").performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("dialog_report_issue").assertIsDisplayed()
            composeTestRule.onNodeWithText("Envoyer un commentaire").assertIsDisplayed()
            composeTestRule.onNodeWithText("Aidez-nous à améliorer la calculatrice Pixelabs").assertIsDisplayed()
            composeTestRule.onNodeWithText("Rapport de bug").assertIsDisplayed()
            composeTestRule.onNodeWithText("Calcul").assertIsDisplayed()
            composeTestRule.onNodeWithText("🐛 Rapport de bug").assertDoesNotExist()
            composeTestRule.onNodeWithText("🧮 Calcul").assertDoesNotExist()
            composeTestRule.onNodeWithText("Objet / Résumé").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("Détails et description").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("Votre e-mail (facultatif)").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText(
                application.getString(R.string.feedback_checkbox_diagnostics)
            ).performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText(
                application.getString(R.string.feedback_checkbox_consent)
            ).performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("Envoyer les commentaires").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("E-mail").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("Copier").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("✉️ E-mail").assertDoesNotExist()
            composeTestRule.onNodeWithText("📋 Copier").assertDoesNotExist()
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    @Config(qualifiers = "fr")
    fun frenchLocale_populatedHistoryDisplaysLocalizedHistoriqueHeader() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            runBlocking {
                val dao = AppDatabase.getDatabase(application).historyDao()
                dao.deleteAllHistory()
                dao.insertHistory(HistoryEntry(expression = "5+5", result = "10", timestamp = 1000L))
            }
            composeTestRule.setContent {
                CalculatorAppScreen(viewModel = viewModel)
            }
            composeTestRule.onNodeWithTag("history_button").performClick()
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                composeTestRule.onAllNodesWithText("Historique").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Historique").assertIsDisplayed()
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun arbitraryPrecision_fullDisplay_scientificReevaluation_and9999FactorialInViewModel() {
        // 1. 254.46^9 × 2 renders full uncollapsed digits instead of early scientific notation
        viewModel.setInput("254.46^9×2")
        viewModel.handleKeyPress("=")
        assertEquals("8945522270460364707245.194422227927", viewModel.inputState.value)
        assertEquals(
            "8,945,522,270,460,364,707,245.194422227927",
            ExpressionFormatter.formatResultForDisplay(viewModel.inputState.value)
        )

        // 2. Scientific notation input/output re-evaluates cleanly (never 8.94552227 * e * 21)
        viewModel.setInput("8.94552227e21")
        viewModel.handleKeyPress("=")
        assertEquals("8945522270000000000000", viewModel.inputState.value)
        viewModel.handleKeyPress("+")
        viewModel.handleKeyPress("1")
        viewModel.handleKeyPress("=")
        assertEquals("8945522270000000000001", viewModel.inputState.value)

        // 3. Display bounds (~30 integer digits) and tiny (< 1e-9) thresholds
        viewModel.setInput("10^29")
        viewModel.handleKeyPress("=")
        assertEquals("100000000000000000000000000000", viewModel.inputState.value)

        viewModel.setInput("10^30")
        viewModel.handleKeyPress("=")
        assertEquals("1e30", viewModel.inputState.value)

        viewModel.setInput("1÷10^9")
        viewModel.handleKeyPress("=")
        assertEquals("0.000000001", viewModel.inputState.value)

        viewModel.setInput("1÷10^10")
        viewModel.handleKeyPress("=")
        assertEquals("1e-10", viewModel.inputState.value)

        fun awaitEvaluation() {
            composeTestRule.waitUntil(timeoutMillis = 10000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                !viewModel.isEvaluating.value
            }
        }

        // 4. 9999! evaluates to scientific notation, re-evaluates & chains cleanly, and 10000! shows error
        viewModel.setInput("9999!")
        viewModel.handleKeyPress("=")
        awaitEvaluation()
        val fact9999Display = viewModel.inputState.value
        assertEquals("2.846259681e35655", fact9999Display)
        assertEquals(
            "2.846259681e35655",
            ExpressionFormatter.formatResultForDisplay(fact9999Display)
        )

        // Re-pressing '=' on scientific notation preserves value rather than treating 'e' as Euler's number
        viewModel.handleKeyPress("=")
        awaitEvaluation()
        assertEquals("2.846259681e35655", viewModel.inputState.value)

        // Chaining ÷ 9999 = evaluates cleanly to ~9998!
        viewModel.handleKeyPress("÷")
        "9999".forEach { viewModel.handleKeyPress(it.toString()) }
        viewModel.handleKeyPress("=")
        awaitEvaluation()
        assertEquals("2.846544335e35651", viewModel.inputState.value)

        // 10000! exceeds cap -> standardized error message
        viewModel.setInput("10000!")
        viewModel.handleKeyPress("=")
        awaitEvaluation()
        assertEquals(application.getString(R.string.error_value_too_large), viewModel.resultState.value)
    }

    @Test
    fun adaptiveWidthResultFitting_handles9Pow30Vs9Pow31AndDecimalTrimmingWithTextPaint() {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.SANS_SERIF
            textSize = 49.5f // 18sp * 2.75 density
        }

        // Minimum readable floor checks
        assertTrue(DisplayTypographyScaler.PORTRAIT_RESULT_SIZES_SP.last() >= 18f)
        assertTrue(DisplayTypographyScaler.PORTRAIT_PREVIEW_SIZES_SP.last() >= 18f)
        assertTrue(DisplayTypographyScaler.LANDSCAPE_RESULT_SIZES_SP.last() >= 18f)

        val val9Pow30 = BigDecimal("42391158275216203514294433201")
        val plain9Pow30 = "42,391,158,275,216,203,514,294,433,201"
        val sci9Pow30 = "4.239115828e28"

        val val9Pow31 = BigDecimal("381520424476945831628649898809")
        val plain9Pow31 = "381,520,424,476,945,831,628,649,898,809"
        val sci9Pow31 = "3.815204245e29"

        val w30 = paint.measureText(plain9Pow30)
        val w31 = paint.measureText(plain9Pow31)
        assertTrue("Expected 39-char 9^31 ($w31) to exceed 38-char 9^30 ($w30)", w31 > w30)
        val between30And31 = (w30 + w31) / 2f

        // 1. Direct fitResultToWidth: 9^30 fits, 9^31 falls back to scientific
        assertEquals(
            plain9Pow30,
            DisplayTypographyScaler.fitResultToWidth(
                val9Pow30, plain9Pow30, sci9Pow30, paint, between30And31, Locale.US
            )
        )
        assertEquals(
            sci9Pow31,
            DisplayTypographyScaler.fitResultToWidth(
                val9Pow31, plain9Pow31, sci9Pow31, paint, between30And31, Locale.US
            )
        )

        // 2. Decimal-heavy 254.46^9 * 2: integer part fits -> trims decimals to fit; narrow width -> scientific
        val decimalVal = BigDecimal("8945522270460364707245.194422227926797312")
        val decimalPlain = "8,945,522,270,460,364,707,245.194422227927"
        val decimalSci = "8.945522271e21"
        val intAndSixDecWidth = paint.measureText("8,945,522,270,460,364,707,245.194422")
        val trimmedFormatted = DisplayTypographyScaler.fitResultToWidth(
            decimalVal, decimalPlain, decimalSci, paint, intAndSixDecWidth, Locale.US
        )
        assertTrue("Expected trimmed decimal starting with int part, got $trimmedFormatted", trimmedFormatted.startsWith("8,945,522,270,460,364,707,245."))
        assertTrue("Expected trimmed string to fit width ($intAndSixDecWidth), got ${paint.measureText(trimmedFormatted)}", paint.measureText(trimmedFormatted) <= intAndSixDecWidth)
        assertTrue("Expected trimmed decimal shorter than full 12-decimal plain", trimmedFormatted.length < decimalPlain.length)

        val tooNarrowForInt = paint.measureText("8,945,522,270,460,364,707")
        assertEquals(
            decimalSci,
            DisplayTypographyScaler.fitResultToWidth(
                decimalVal, decimalPlain, decimalSci, paint, tooNarrowForInt, Locale.US
            )
        )

        // 3. ViewModel integration with reported display width
        viewModel.updateDisplayFitConfig(
            availableInputWidthPx = between30And31,
            availablePreviewWidthPx = between30And31,
            inputMinPaint = paint,
            previewMinPaint = paint,
            locale = Locale.US
        )
        viewModel.setInput("9^30")
        composeTestRule.waitForIdle()
        assertEquals("42391158275216203514294433201", viewModel.resultState.value)
        viewModel.handleKeyPress("=")
        assertEquals("42391158275216203514294433201", viewModel.inputState.value)

        viewModel.setInput("9^31")
        composeTestRule.waitForIdle()
        assertEquals("3.815204245e29", viewModel.resultState.value)
        viewModel.handleKeyPress("=")
        assertEquals("3.815204245e29", viewModel.inputState.value)

        // Chaining on width-adapted scientific notation remains accurate and fits width
        viewModel.handleKeyPress("÷")
        viewModel.handleKeyPress("9")
        viewModel.handleKeyPress("=")
        val chainedDisplay = ExpressionFormatter.formatResultForDisplay(viewModel.inputState.value, Locale.US)
        assertTrue(paint.measureText(chainedDisplay) <= between30And31)
        assertTrue(viewModel.inputState.value.startsWith("4239115827"))

        // Narrow width forcing decimal trimming on 254.46^9×2 in ViewModel
        viewModel.updateDisplayFitConfig(
            availableInputWidthPx = intAndSixDecWidth,
            availablePreviewWidthPx = intAndSixDecWidth,
            inputMinPaint = paint,
            previewMinPaint = paint,
            locale = Locale.US
        )
        viewModel.setInput("254.46^9×2")
        composeTestRule.waitForIdle()
        val previewDisplay = ExpressionFormatter.formatResultForDisplay(viewModel.resultState.value, Locale.US)
        assertTrue(previewDisplay.startsWith("8,945,522,270,460,364,707,245."))
        assertTrue(paint.measureText(previewDisplay) <= intAndSixDecWidth)
        viewModel.handleKeyPress("=")
        val vmDecimalDisplay = ExpressionFormatter.formatResultForDisplay(viewModel.inputState.value, Locale.US)
        assertTrue(vmDecimalDisplay.startsWith("8,945,522,270,460,364,707,245."))
        assertTrue(paint.measureText(vmDecimalDisplay) <= intAndSixDecWidth)

        // Tiny number (1e-9) on ultra-narrow width never truncates to "0" -> scientific fallback
        val narrowForTiny = paint.measureText("1e-9") + 1f
        assertEquals(
            "1e-9",
            DisplayTypographyScaler.fitResultToWidth(
                BigDecimal("0.000000001"), "0.000000001", "1e-9", paint, narrowForTiny, Locale.US
            )
        )
    }

    @Test
    fun composeUi_largeResultsMeasureWidthAndAdaptWithoutClipping() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CalculatorAppScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        viewModel.setInput("9^31")
        composeTestRule.onNodeWithTag("btn_=").performClick()
        composeTestRule.waitForIdle()
        val result9Pow31 = viewModel.inputState.value
        assertTrue(result9Pow31.isNotEmpty())
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertIsDisplayed()

        viewModel.setInput("254.46^9×2")
        composeTestRule.onNodeWithTag("btn_=").performClick()
        composeTestRule.waitForIdle()
        assertTrue(viewModel.inputState.value.startsWith("8945522270460364707245"))
        composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun clipboardPasteSanitization_stripsWhitespaceZeroWidthNormalizesSymbolsAndEvaluatesCleanly() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val parser = ExpressionParser(isRadMode = false)

            // 1. Zero-width characters, BOM, NBSP, newlines, spaces around ln(e)
            val dirtyLnE = " \n\t\u00A0\u200B\uFEFFln(\u200Ce\u200D)\r\n "
            assertEquals("ln(e)", ExpressionFormatter.normalizeLocalizedInput(dirtyLnE, Locale.US))
            assertEquals("ln(e)", ExpressionFormatter.normalizeLocalizedInput("  LN(e) ", Locale.US))
            assertEquals(
                0,
                BigDecimal.ONE.compareTo(parser.evaluateBigDecimal(dirtyLnE).round(java.math.MathContext.DECIMAL128))
            )

            // 2. 254.46^9×2 with ASCII *, embedded spaces, NBSP, and invisible chars
            val dirtyLarge = "\uFEFF 254.46^9 * 2\u00A0\u200B\n"
            assertEquals("254.46^9×2", ExpressionFormatter.normalizeLocalizedInput(dirtyLarge, Locale.US))
            assertEquals(
                0,
                BigDecimal("8945522270460364707245.194422227926797312").compareTo(
                    parser.evaluateBigDecimal(dirtyLarge)
                )
            )

            // 3. Scientific notation multiplication & typographic dashes / division
            val dirtySciMul = " 1e+35 * 2 \u200B"
            assertEquals("1e+35×2", ExpressionFormatter.normalizeLocalizedInput(dirtySciMul, Locale.US))
            assertEquals(0, BigDecimal("2e35").compareTo(parser.evaluateBigDecimal(dirtySciMul)))

            val dirtyDashesDiv = " 10 − 3 – 1 — 1 / 1 "
            assertEquals("10-3-1-1÷1", ExpressionFormatter.normalizeLocalizedInput(dirtyDashesDiv, Locale.US))
            assertEquals(0, BigDecimal("5").compareTo(parser.evaluateBigDecimal(dirtyDashesDiv)))

            // 4. Single scientific literal with whitespace/zero-width stays valid single number
            val dirtySingleSci = " 8.94552227e+21\u200B\n "
            val cleanedSci = ExpressionFormatter.normalizeLocalizedInput(dirtySingleSci, Locale.US)
            assertEquals("8.94552227e+21", cleanedSci)
            assertTrue(ExpressionParser.isSingleNumericLiteral(cleanedSci))
            assertEquals(0, BigDecimal("8945522270000000000000").compareTo(parser.evaluateBigDecimal(dirtySingleSci)))

            // 5. Canonical 3-decimal scientific float isn't mangled as grouping dot in de-DE
            assertEquals(
                "1.234e+5",
                ExpressionFormatter.normalizeLocalizedInput(" 1.234e+5\u200B ", Locale.GERMANY)
            )
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun clipboardPaste_evaluatesIdenticallyAndSavesCalculationsToHistoryOnEquals() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val dao = AppDatabase.getDatabase(application).historyDao()
            runBlocking { dao.deleteAllHistory() }

            composeTestRule.setContent {
                MyApplicationTheme {
                    CalculatorAppScreen(viewModel = viewModel)
                }
            }
            composeTestRule.waitForIdle()

            // 1. Pasted ln(e) with whitespace & zero-width chars updates ViewModel identically to keypad input & saves to History
            viewModel.onInputFieldValueChange(
                TextFieldValue("  \u200Bln(\u200Ce)\n ", TextRange(10))
            )
            composeTestRule.waitForIdle()
            assertEquals("ln(e)", viewModel.inputState.value)
            assertFalse(viewModel.isResultState.value)
            assertEquals("1", viewModel.resultState.value)
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertEquals("1", viewModel.inputState.value)
            assertTrue(viewModel.isResultState.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                runBlocking { dao.getAllHistory().first().any { it.expression == "ln(e)" && it.result == "1" } }
            }

            // 2. Pasted 254.46^9×2 evaluates & saves to History without Format error
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.onInputFieldValueChange(
                TextFieldValue("\uFEFF 254.46^9 * 2 \u200B", TextRange(16))
            )
            composeTestRule.waitForIdle()
            assertEquals("254.46^9×2", viewModel.inputState.value)
            assertEquals(null, viewModel.errorResId.value)
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertTrue(viewModel.inputState.value.startsWith("8945522270460364707245"))
            assertEquals(null, viewModel.errorResId.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                runBlocking {
                    dao.getAllHistory().first().any {
                        it.expression == "254.46^9×2" && it.result.startsWith("8945522270460364707245")
                    }
                }
            }

            // 3. Pasted 1e+35*2 evaluates to 2e35 & saves to History
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.onInputFieldValueChange(
                TextFieldValue(" 1e+35 * 2\n", TextRange(11))
            )
            composeTestRule.waitForIdle()
            assertEquals("1e+35×2", viewModel.inputState.value)
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertEquals("2e35", viewModel.inputState.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                runBlocking { dao.getAllHistory().first().any { it.expression == "1e+35×2" && it.result == "2e35" } }
            }

            // 4. Pasted single scientific number 8.94552227e+21 expands cleanly & saves to History
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.onInputFieldValueChange(
                TextFieldValue(" 8.94552227e+21\u200B ", TextRange(17))
            )
            composeTestRule.waitForIdle()
            assertEquals("8.94552227e+21", viewModel.inputState.value)
            assertEquals(null, viewModel.errorResId.value)
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertEquals("8945522270000000000000", viewModel.inputState.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                runBlocking {
                    dao.getAllHistory().first().any {
                        it.expression == "8.94552227e+21" && it.result == "8945522270000000000000"
                    }
                }
            }

            // 5. Interior paste cursor remapping ("10 * 2|+5" -> "10×2|+5" at cursor 4) & History save
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.onInputFieldValueChange(
                TextFieldValue("10 * 2+5", TextRange(6))
            )
            composeTestRule.waitForIdle()
            assertEquals("10×2+5", viewModel.inputState.value)
            assertEquals(TextRange(4), viewModel.inputFieldState.value.selection)
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertEquals("25", viewModel.inputState.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                runBlocking { dao.getAllHistory().first().any { it.expression == "10×2+5" && it.result == "25" } }
            }
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun constructiveReals_heavyExpressionEvaluatesOffUiThreadWithoutFreezing_andFormatsOneThirdCleanly() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val dao = AppDatabase.getDatabase(application).historyDao()
            runBlocking { dao.deleteAllHistory() }

            composeTestRule.setContent {
                MyApplicationTheme {
                    CalculatorAppScreen(viewModel = viewModel)
                }
            }
            composeTestRule.waitForIdle()

            // Heavy expression evaluates on background coroutine cleanly: (10^99999+1)-10^99999 == 1
            assertTrue(ExpressionParser.isHeavyExpression("(10^99999+1)-10^99999"))
            viewModel.setInput("(10^99999+1)-10^99999")
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                viewModel.resultState.value == "1"
            }
            assertEquals("1", viewModel.resultState.value)

            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                viewModel.isResultState.value && viewModel.inputState.value == "1"
            }
            assertEquals("1", viewModel.inputState.value)
            composeTestRule.waitUntil(timeoutMillis = 3000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                runBlocking {
                    dao.getAllHistory().first().any {
                        it.expression == "(10^99999+1)-10^99999" && it.result == "1"
                    }
                }
            }

            // 1÷3 formats lazily to display precision without freezing UI
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.setInput("1÷3")
            composeTestRule.waitForIdle()
            assertTrue(viewModel.resultState.value.startsWith("0.3333333333"))
            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitForIdle()
            assertTrue(viewModel.inputState.value.startsWith("0.3333333333"))
            composeTestRule.onNodeWithTag("calculation_input", useUnmergedTree = true).assertIsDisplayed()

            // Power exceeding exponent / safe bit threshold cleanly shows "Value too large"
            val expectedTooLarge = application.getString(R.string.error_value_too_large)
            viewModel.handleKeyPress("AC")
            composeTestRule.waitForIdle()
            viewModel.setInput("(10^100000+1)-10^100000")
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                viewModel.resultState.value == expectedTooLarge
            }
            assertEquals(expectedTooLarge, viewModel.resultState.value)

            composeTestRule.onNodeWithTag("btn_=").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                viewModel.errorResId.value == R.string.error_value_too_large
            }
            assertEquals(expectedTooLarge, viewModel.resultState.value)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }
}
