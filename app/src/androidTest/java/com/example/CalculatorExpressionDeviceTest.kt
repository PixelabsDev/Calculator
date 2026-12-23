package com.example

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalculatorExpressionDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var originalLocale: Locale

    @Before
    fun setDisplayLocale() {
        originalLocale = Locale.getDefault()
        if (originalLocale != Locale.US) {
            Locale.setDefault(Locale.US)
            compose.activityRule.scenario.recreate()
        }
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun groupedPasteCanBeEditedEvaluatedAndReplayed() {
        paste("1,00,000+12,34,567")
        awaitText("calculation_preview", "1,334,567")
        press("+")
        paste("10%")
        awaitText("calculation_preview", "1,468,023.7")
        press("=")
        awaitText("calculation_input", "1,468,023.7")

        compose.onNodeWithTag("history_button").performClick()
        val savedExpression = "100,000+1,234,567+10%"
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodes(hasText(savedExpression)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasText(savedExpression))[0].performClick()
        awaitText("calculation_preview", "1,468,023.7")
        press("=")
        awaitText("calculation_input", "1,468,023.7")
    }

    @Test
    fun localizedGroupingKeepsDecimalsAndRejectsInvalidGroups() {
        Locale.setDefault(Locale.GERMANY)
        compose.activityRule.scenario.recreate()
        paste("12,34,567.25+1.234,75")
        awaitText("calculation_preview", "1.235.802")
        press("=")
        awaitText("calculation_input", "1.235.802")

        press("AC")
        paste("1,2,345+1")
        press("=")
        awaitText("calculation_preview", compose.activity.getString(R.string.error_format))
    }

    @Test
    fun longPasteAndComplexityLimitReachTheRealDisplay() {
        val expression = List(5000) { "1" }.joinToString("+")
        press("AC")
        paste(expression)
        awaitText("calculation_preview", "5,000")
        press("=")
        awaitText("calculation_input", "5,000")

        press("AC")
        paste(expression)
        press("=")
        press("AC")
        paste("2+3")
        awaitText("calculation_preview", "5")
        press("=")
        awaitText("calculation_input", "5")

        press("AC")
        paste("(".repeat(120) + "1" + ")".repeat(120))
        val limitMessage = compose.activity.getString(R.string.error_expression_too_complex)
        awaitText("calculation_preview", limitMessage)
        press("=")
        awaitText("calculation_preview", limitMessage)
    }

    @Test
    fun percentagesUseTheRunningSubtotalOnlyForBareAdditiveTerms() {
        for ((expression, result) in listOf(
            "18%" to "0.18",
            "1000+18%" to "1,180",
            "1000+18%+10%" to "1,298",
            "1000-20%-10%" to "720",
            "1000+18%-10%" to "1,062",
            "1000*18%" to "180",
            "1000/10%" to "10,000",
            "1000+18%*2" to "1,000.36",
            "1000+(18%)" to "1,000.18",
            "(500+500)+18%" to "1,180",
            "1000*(1+0.18+0.10)" to "1,280"
        )) {
            press("AC")
            paste(expression)
            awaitText("calculation_preview", result)
            press("=")
            awaitText("calculation_input", result)
        }
    }

    private fun paste(text: String) {
        val editor = compose.onNode(hasSetTextAction(), useUnmergedTree = true)
        editor.performSemanticsAction(SemanticsActions.RequestFocus)
        compose.runOnIdle {
            compose.activity.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("expression", text))
        }
        editor.performSemanticsAction(SemanticsActions.PasteText) { paste ->
            assertTrue("Clipboard paste was rejected", paste())
        }
    }

    private fun press(key: String) {
        compose.onNodeWithTag("btn_$key").performClick()
    }

    private fun awaitText(tag: String, text: String) {
        compose.waitUntil(timeoutMillis = 45_000) {
            compose.onAllNodes(hasTestTag(tag) and hasText(text), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
