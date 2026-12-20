package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.calculator.CalculatorViewModel
import com.example.report.FeedbackConstraints
import com.example.report.ReportDiagnostics
import com.example.report.ReportIssueDialog
import com.example.report.ReportManager
import com.example.report.ReportSubmitState
import com.example.report.UserReport
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class ReportFeedbackTest {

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
    fun reportDiagnostics_formatsDynamicVersionOsDeviceAndLocaleWithoutDuplicates() {
        val expectedVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        assertEquals(expectedVersion, ReportDiagnostics.formatAppVersion())
        assertNotEquals("19.0", ReportDiagnostics.formatAppVersion())

        assertEquals("Android 16 (API 36)", ReportDiagnostics.formatOsVersion("16", 36))
        assertTrue(ReportDiagnostics.formatOsVersion().startsWith("Android "))

        assertEquals("Samsung SM-S928B", ReportDiagnostics.formatDeviceModel("samsung", "SM-S928B"))
        assertEquals("Samsung Galaxy S24", ReportDiagnostics.formatDeviceModel("samsung", "Samsung Galaxy S24"))
        assertEquals("Samsung galaxy a55", ReportDiagnostics.formatDeviceModel("SAMSUNG", "samsung galaxy a55"))
        assertEquals("Google Pixel 8", ReportDiagnostics.formatDeviceModel("Google", "Google Pixel 8"))
        assertEquals("Google Pixel 8", ReportDiagnostics.formatDeviceModel("Google", "Pixel 8"))
        assertEquals("OnePlus CPH2581", ReportDiagnostics.formatDeviceModel("OnePlus", "CPH2581"))
        assertEquals("LG LM-G900", ReportDiagnostics.formatDeviceModel("LG", "LM-G900"))
        assertEquals("Unknown", ReportDiagnostics.formatDeviceModel("", ""))

        assertEquals("de-DE", ReportDiagnostics.currentLocaleTag(Locale.GERMANY))
        assertEquals("fr-FR", ReportDiagnostics.currentLocaleTag(Locale.FRANCE))
        assertEquals("hi-IN", ReportDiagnostics.currentLocaleTag(Locale.forLanguageTag("hi-IN")))
        assertEquals("es-ES", ReportDiagnostics.currentLocaleTag(Locale.forLanguageTag("es-ES")))
        assertEquals("en-US", ReportDiagnostics.currentLocaleTag(Locale.US))
    }

    @Test
    fun feedbackConstraints_enforcesTrimmedFiveToThousandBounds() {
        assertFalse(FeedbackConstraints.isDescriptionValid(""))
        assertFalse(FeedbackConstraints.isDescriptionValid("     "))
        assertFalse(FeedbackConstraints.isDescriptionValid("abcd"))
        assertFalse(FeedbackConstraints.isDescriptionValid("  abc  "))
        assertFalse(FeedbackConstraints.isDescriptionValid("x".repeat(1001)))

        assertTrue(FeedbackConstraints.isDescriptionValid("abcde"))
        assertTrue(FeedbackConstraints.isDescriptionValid("  abcde  "))
        assertTrue(FeedbackConstraints.isDescriptionValid("x".repeat(1000)))
        assertEquals(5, FeedbackConstraints.trimmedLength("  abcde  "))
    }

    @Test
    fun reportManager_submitsWorkerJsonPayloadAndHandles429RateLimitAcrossAllLocales() = runBlocking {
        assertEquals(
            "https://pixelabs-calculator-feedback.akhileshsingh65804.workers.dev",
            ReportManager.WEBHOOK_URL
        )

        var capturedBody = ""
        var nextStatus = 200
        var nextResponseBody = """{"status":"success","message":"Feedback recorded successfully"}"""
        var nextRetryAfter: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            capturedBody = exchange.requestBody.bufferedReader().use { it.readText() }
            if (nextRetryAfter != null) {
                exchange.responseHeaders.add("Retry-After", nextRetryAfter)
            }
            val bytes = nextResponseBody.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(nextStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            val endpoint = "http://127.0.0.1:${server.address.port}/"
            val enManager = ReportManager(application, endpoint)

            // 1. Success submission with diagnostics included
            val okResult = enManager.submitReportToSheet(
                UserReport(
                    category = "Bug Report",
                    title = "Decimal issue",
                    description = "  27.830 parsed wrong in DE  ",
                    email = " user@example.com ",
                    includeDiagnostics = true,
                    appVersion = "19.9.2 (190902)",
                    androidVersion = "Android 15 (API 35)",
                    deviceModel = "Google Pixel 8",
                    localeTag = "de-DE",
                    isRadMode = true
                )
            )
            assertTrue(okResult.isSuccess)
            val sentJson = JSONObject(capturedBody)
            assertEquals("Bug Report", sentJson.getString("category"))
            assertEquals("Decimal issue", sentJson.getString("title"))
            assertEquals("27.830 parsed wrong in DE", sentJson.getString("description"))
            assertEquals("user@example.com", sentJson.getString("contactEmail"))
            assertTrue(sentJson.getBoolean("includeDiagnostics"))
            val diagJson = sentJson.getJSONObject("diagnostics")
            assertEquals("19.9.2 (190902)", diagJson.getString("appVersion"))
            assertEquals("Android 15 (API 35)", diagJson.getString("os"))
            assertEquals("Google Pixel 8", diagJson.getString("deviceModel"))
            assertEquals("de-DE", diagJson.getString("locale"))
            assertEquals("RAD", diagJson.getString("angleMode"))

            // 2. Omitted diagnostics respect user opt-out
            val omittedResult = enManager.submitReportToSheet(
                UserReport(
                    category = "Feedback",
                    title = "General",
                    description = "Valid feedback body",
                    includeDiagnostics = false,
                    localeTag = "fr-FR"
                )
            )
            assertTrue(omittedResult.isSuccess)
            val omittedDiag = JSONObject(capturedBody).getJSONObject("diagnostics")
            assertEquals("N/A (Omitted by user)", omittedDiag.getString("os"))
            assertEquals("N/A (Omitted by user)", omittedDiag.getString("deviceModel"))
            assertEquals("N/A", omittedDiag.getString("appVersion"))
            assertEquals("N/A", omittedDiag.getString("locale"))
            assertEquals("N/A", omittedDiag.getString("angleMode"))

            // 3. HTTP 429 rate-limit message localized across all 5 languages
            nextStatus = 429
            nextRetryAfter = "600"
            nextResponseBody = """{"status":"error","error":"rate_limit_exceeded","retryAfter":600}"""
            listOf("en", "de", "es", "fr", "hi").forEach { tag ->
                val locCtx = application.createConfigurationContext(
                    Configuration(application.resources.configuration).apply {
                        setLocale(Locale.forLanguageTag(tag))
                    }
                )
                val locManager = ReportManager(locCtx, endpoint)
                val rateLimited = locManager.submitReportToSheet(
                    UserReport(category = "Feedback", title = "Test", description = "Rate limit probe")
                )
                assertTrue("Expected failure on 429 for $tag", rateLimited.isFailure)
                assertEquals(
                    locCtx.getString(R.string.feedback_error_rate_limited, 10),
                    rateLimited.exceptionOrNull()?.message
                )
            }

            // 4. HTTP 400 validation error
            nextStatus = 400
            nextRetryAfter = null
            nextResponseBody = """{"status":"error","error":"validation_error"}"""
            val badReq = enManager.submitReportToSheet(
                UserReport(category = "Feedback", title = "Test", description = "Validation probe")
            )
            assertTrue(badReq.isFailure)
            assertEquals(
                application.getString(R.string.feedback_error_invalid_submission),
                badReq.exceptionOrNull()?.message
            )

            // 5. HTTP 502 server error
            nextStatus = 502
            nextResponseBody = """{"status":"error","error":"upstream_error"}"""
            val serverErr = enManager.submitReportToSheet(
                UserReport(category = "Feedback", title = "Test", description = "Server error probe")
            )
            assertTrue(serverErr.isFailure)
            assertEquals(
                application.getString(R.string.feedback_error_server_status, 502),
                serverErr.exceptionOrNull()?.message
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun offlineFallbacks_includeDynamicDiagnosticsInEmailAndClipboardText() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            viewModel.setRadMode(true)
            val expectedVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

            val emailIntent = viewModel.createEmailIntent(
                category = "Bug Report",
                title = "Sin precision",
                description = "Detailed bug description",
                email = "tester@example.com",
                includeDiagnostics = true
            )
            val emailBody = emailIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            assertTrue(emailBody.contains("App Version: $expectedVersion"))
            assertTrue(emailBody.contains("Locale: fr-FR"))
            assertTrue(emailBody.contains("Angle Mode: Radians (RAD)"))
            assertFalse(emailBody.contains("19.0"))

            val copiedText = viewModel.getFormattedReportText(
                category = "Bug Report",
                title = "Sin precision",
                description = "Detailed bug description",
                email = "tester@example.com",
                includeDiagnostics = true
            )
            assertTrue(copiedText.contains("App Version: $expectedVersion"))
            assertTrue(copiedText.contains("Locale: fr-FR"))
            assertTrue(copiedText.contains("Mode: RAD"))
            assertFalse(copiedText.contains("19.0"))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun reportIssueDialog_submitDisabledUntilConsentAndValidLength_showsCounterAndDynamicDiagnostics() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            viewModel.setRadMode(true)
            val expectedVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

            composeTestRule.setContent {
                MyApplicationTheme {
                    ReportIssueDialog(
                        viewModel = viewModel,
                        onDismiss = {},
                        isDark = false
                    )
                }
            }

            // Initially 0/1000 and Submit disabled
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo()
            composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("0/1000")
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Consent checked alone still keeps Submit disabled
            composeTestRule.onNodeWithTag("report_consent_checkbox").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Whitespace-only 5 spaces -> 0 trimmed chars -> disabled
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("     ")
            composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("0/1000")
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Too short (<5 trimmed chars) -> error shown, Submit disabled
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("abc")
            composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("3/1000")
            composeTestRule.onNodeWithTag("report_desc_error", useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Valid 5+ trimmed chars + consent checked -> Submit enabled
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("Valid bug")
            composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("9/1000")
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsEnabled()

            // Unchecking consent disables Submit again
            composeTestRule.onNodeWithTag("report_consent_checkbox").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Re-check consent + >1000 chars -> error shown, Submit disabled
            composeTestRule.onNodeWithTag("report_consent_checkbox").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("x".repeat(1001))
            composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("1001/1000")
            composeTestRule.onNodeWithTag("report_desc_error", useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

            // Diagnostics card shows dynamic App Version, de-DE locale, RAD angle mode, never 19.0
            composeTestRule.onNodeWithTag("report_diagnostics_checkbox").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("report_diagnostics_body").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("report_diagnostics_body").assertTextContains(expectedVersion, substring = true)
            composeTestRule.onNodeWithTag("report_diagnostics_body").assertTextContains("de-DE", substring = true)
            composeTestRule.onNodeWithTag("report_diagnostics_body").assertTextContains("RAD", substring = true)
            composeTestRule.onNodeWithText(": 19.0", substring = true).assertDoesNotExist()
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h390dp-land", sdk = [34])
    fun reportIssueDialog_landscape_enforcesValidationCounterAndConsentState() {
        composeTestRule.setContent {
            MyApplicationTheme {
                ReportIssueDialog(
                    viewModel = viewModel,
                    onDismiss = {},
                    isDark = true
                )
            }
        }

        composeTestRule.onNodeWithTag("report_desc_input").performScrollTo()
        composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("0/1000")
        composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsNotEnabled()

        composeTestRule.onNodeWithTag("report_consent_checkbox").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("Landscape ok")
        composeTestRule.onNodeWithTag("report_desc_counter", useUnmergedTree = true).assertTextEquals("12/1000")
        composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().assertIsEnabled()

        // Landscape chips also display emoji-free labels cleanly with selection state
        composeTestRule.onNodeWithTag("feedback_chip_bug").assertTextEquals("Bug Report").assertIsSelected()
        composeTestRule.onNodeWithTag("feedback_chip_calculation").assertTextEquals("Calculation").assertIsNotSelected()
        composeTestRule.onNodeWithTag("feedback_chip_suggestion").assertTextEquals("Suggestion").assertIsNotSelected()
        composeTestRule.onNodeWithTag("feedback_chip_general").assertTextEquals("Feedback").assertIsNotSelected()
    }

    @Test
    fun reportIssueDialog_categoryChips_renderVectorIconsWithoutEmojisAndPreserveBackendCategoryPayload() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            composeTestRule.setContent {
                MyApplicationTheme {
                    ReportIssueDialog(
                        viewModel = viewModel,
                        onDismiss = {},
                        isDark = false
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Header circular message icon stays intact
            composeTestRule.onNodeWithText("💬").assertIsDisplayed()

            // All 4 chips render clean emoji-free labels with proper selection state
            composeTestRule.onNodeWithTag("feedback_chip_bug")
                .assertIsDisplayed()
                .assertTextEquals("Bug Report")
                .assertIsSelected()
            composeTestRule.onNodeWithTag("feedback_chip_calculation")
                .assertIsDisplayed()
                .assertTextEquals("Calculation")
                .assertIsNotSelected()
            composeTestRule.onNodeWithTag("feedback_chip_suggestion")
                .assertIsDisplayed()
                .assertTextEquals("Suggestion")
                .assertIsNotSelected()
            composeTestRule.onNodeWithTag("feedback_chip_general")
                .assertIsDisplayed()
                .assertTextEquals("Feedback")
                .assertIsNotSelected()

            // Verify emoji characters are absent from chip labels
            composeTestRule.onNodeWithText("🐛 Bug Report").assertDoesNotExist()
            composeTestRule.onNodeWithText("🧮 Calculation").assertDoesNotExist()
            composeTestRule.onNodeWithText("💡 Suggestion").assertDoesNotExist()
            composeTestRule.onNodeWithText("💬 Feedback").assertDoesNotExist()

            // Select "Calculation" chip and verify selection + preserved backend category string
            composeTestRule.onNodeWithTag("feedback_chip_calculation").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("feedback_chip_calculation").assertIsSelected()
            composeTestRule.onNodeWithTag("feedback_chip_bug").assertIsNotSelected()

            composeTestRule.onNodeWithText(application.getString(R.string.feedback_btn_email))
                .performScrollTo()
                .assertIsDisplayed()
            composeTestRule.onNodeWithText("✉️ ${application.getString(R.string.feedback_btn_email)}").assertDoesNotExist()
            composeTestRule.onNodeWithText("📋 ${application.getString(R.string.feedback_btn_copy)}").assertDoesNotExist()

            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo().performTextReplacement("Valid calculation check")
            composeTestRule.onNodeWithText(application.getString(R.string.feedback_btn_copy))
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()

            val clipboard = application.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            assertTrue("Expected preserved category payload in copied/submitted report: $copied", copied.contains("Type: 🧮 Calculation"))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun reportIssueDialog_showsExpressiveWavyProgressIndicatorsWhileSubmitting() {
        val requestStartedLatch = CountDownLatch(1)
        val allowResponseLatch = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requestStartedLatch.countDown()
            allowResponseLatch.await(5, TimeUnit.SECONDS)
            val bytes = """{"status":"success"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            viewModel.reportManager = ReportManager(application, "http://127.0.0.1:${server.address.port}/")

            composeTestRule.setContent {
                MyApplicationTheme {
                    ReportIssueDialog(
                        viewModel = viewModel,
                        onDismiss = {},
                        isDark = false
                    )
                }
            }

            composeTestRule.onNodeWithTag("report_consent_checkbox").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("report_desc_input").performScrollTo()
                .performTextReplacement("Valid expressive wavy loading check")
            composeTestRule.onNodeWithTag("submit_report_button").performScrollTo().performClick()

            assertTrue("Expected HTTP submission to start", requestStartedLatch.await(5, TimeUnit.SECONDS))
            composeTestRule.mainClock.advanceTimeBy(100)

            composeTestRule.onNodeWithTag("report_submit_linear_progress").assertIsDisplayed()
            composeTestRule.onNodeWithTag("report_submit_spinner", useUnmergedTree = true).assertIsDisplayed()

            allowResponseLatch.countDown()
            val deadlineMs = System.currentTimeMillis() + 5000
            while (viewModel.reportSubmitState.value is ReportSubmitState.Submitting &&
                System.currentTimeMillis() < deadlineMs
            ) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()

            assertTrue(
                "Expected ReportSubmitState.Success but was ${viewModel.reportSubmitState.value}",
                viewModel.reportSubmitState.value is ReportSubmitState.Success
            )
            composeTestRule.onNodeWithTag("report_submit_linear_progress").assertDoesNotExist()
        } finally {
            allowResponseLatch.countDown()
            server.stop(0)
        }
    }
}
