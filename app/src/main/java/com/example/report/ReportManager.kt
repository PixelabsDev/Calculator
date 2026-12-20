package com.example.report

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ReportSubmitState {
    object Idle : ReportSubmitState
    object Submitting : ReportSubmitState
    data class Success(val message: String) : ReportSubmitState
    data class Error(val error: String) : ReportSubmitState
}

/**
 * Shared client validation limits mirroring the Cloudflare Worker contract.
 */
object FeedbackConstraints {
    const val MIN_DESCRIPTION_LENGTH = 5
    const val MAX_DESCRIPTION_LENGTH = 1000

    fun trimmedLength(description: String): Int = description.trim().length

    fun isDescriptionValid(description: String): Boolean =
        trimmedLength(description) in MIN_DESCRIPTION_LENGTH..MAX_DESCRIPTION_LENGTH
}

/**
 * Extracts and normalizes runtime device, OS, version, and locale diagnostics.
 */
object ReportDiagnostics {
    private const val DEFAULT_RETRY_AFTER_SECONDS = 600

    fun formatAppVersion(
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE
    ): String = "${versionName.trim()} ($versionCode)"

    fun formatOsVersion(
        release: String? = Build.VERSION.RELEASE,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): String {
        val cleanRelease = release?.trim().orEmpty().ifEmpty { sdkInt.toString() }
        return "Android $cleanRelease (API $sdkInt)"
    }

    fun formatDeviceModel(
        manufacturer: String? = Build.MANUFACTURER,
        model: String? = Build.MODEL
    ): String {
        val cleanMfg = formatManufacturerName(manufacturer.orEmpty())
        val cleanModel = model?.trim().orEmpty()
        if (cleanMfg.isEmpty() && cleanModel.isEmpty()) return "Unknown"
        if (cleanMfg.isEmpty()) return cleanModel
        if (cleanModel.isEmpty()) return cleanMfg
        if (cleanModel.equals(cleanMfg, ignoreCase = true)) return cleanMfg

        if (cleanModel.startsWith(cleanMfg, ignoreCase = true)) {
            val boundaryChar = cleanModel.getOrNull(cleanMfg.length)
            if (boundaryChar != null && !boundaryChar.isLetterOrDigit()) {
                return cleanMfg + cleanModel.substring(cleanMfg.length)
            }
        }
        return "$cleanMfg $cleanModel"
    }

    fun currentLocaleTag(locale: Locale = Locale.getDefault()): String =
        locale.toLanguageTag().ifBlank { "en-US" }

    internal fun parseRetryAfterSeconds(headerValue: String?, responseBody: String): Int {
        val headerSeconds = headerValue?.trim()?.toIntOrNull()
        if (headerSeconds != null && headerSeconds > 0) {
            return headerSeconds
        }
        val bodySeconds = try {
            JSONObject(responseBody).optInt("retryAfter", 0)
        } catch (_: Exception) {
            0
        }
        return if (bodySeconds > 0) bodySeconds else DEFAULT_RETRY_AFTER_SECONDS
    }

    private fun formatManufacturerName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val normalized = if (trimmed.length > 3 && trimmed.all { !it.isLetter() || it.isUpperCase() }) {
            trimmed.lowercase(Locale.ROOT)
        } else {
            trimmed
        }
        return normalized.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }
}

data class UserReport(
    val category: String,
    val title: String,
    val description: String,
    val email: String = "",
    val includeDiagnostics: Boolean = false,
    val appVersion: String = ReportDiagnostics.formatAppVersion(),
    val androidVersion: String = ReportDiagnostics.formatOsVersion(),
    val deviceModel: String = ReportDiagnostics.formatDeviceModel(),
    val localeTag: String = ReportDiagnostics.currentLocaleTag(),
    val isRadMode: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

class ReportManager(
    private val context: Context,
    private val endpointUrl: String = WEBHOOK_URL
) {

    companion object {
        const val DEVELOPER_EMAIL = "hello@pixelabs.in"
        const val WEBHOOK_URL = "https://pixelabs-calculator-feedback.akhileshsingh65804.workers.dev"
        private const val OMITTED_DIAGNOSTIC = "N/A (Omitted by user)"
    }

    suspend fun submitReportToSheet(report: UserReport): Result<Unit> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val diagnosticsJson = JSONObject().apply {
                put("appVersion", if (report.includeDiagnostics) report.appVersion else "N/A")
                put("os", if (report.includeDiagnostics) report.androidVersion else OMITTED_DIAGNOSTIC)
                put("deviceModel", if (report.includeDiagnostics) report.deviceModel else OMITTED_DIAGNOSTIC)
                put("locale", if (report.includeDiagnostics) report.localeTag else "N/A")
                put("angleMode", if (report.includeDiagnostics) (if (report.isRadMode) "RAD" else "DEG") else "N/A")
            }

            val jsonPayload = JSONObject().apply {
                put("category", report.category)
                put("title", report.title.ifBlank { context.getString(R.string.feedback_default_title) })
                put("description", report.description.trim())
                put("contactEmail", report.email.trim())
                put("includeDiagnostics", report.includeDiagnostics)
                put("diagnostics", diagnosticsJson)
            }.toString()

            val url = URL(endpointUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            connection.outputStream.use { os ->
                os.write(jsonPayload.toByteArray(Charsets.UTF_8))
                os.flush()
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode >= 400) connection.errorStream else connection.inputStream
            val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (responseCode in 200..299 && isSuccessPayload(responseBody)) {
                Result.success(Unit)
            } else if (responseCode == 429) {
                val retryAfterSec = ReportDiagnostics.parseRetryAfterSeconds(
                    connection.getHeaderField("Retry-After"),
                    responseBody
                )
                val waitMinutes = ((retryAfterSec + 59) / 60).coerceAtLeast(1)
                Result.failure(Exception(context.getString(R.string.feedback_error_rate_limited, waitMinutes)))
            } else if (responseCode == 400) {
                Result.failure(Exception(context.getString(R.string.feedback_error_invalid_submission)))
            } else {
                Result.failure(Exception(context.getString(R.string.feedback_error_server_status, responseCode)))
            }
        } catch (e: UnknownHostException) {
            Result.failure(Exception(context.getString(R.string.feedback_error_no_internet)))
        } catch (e: SocketTimeoutException) {
            Result.failure(Exception(context.getString(R.string.feedback_error_timeout)))
        } catch (e: ConnectException) {
            Result.failure(Exception(context.getString(R.string.feedback_error_connect_failed)))
        } catch (e: IOException) {
            Result.failure(Exception(context.getString(R.string.feedback_error_network)))
        } catch (e: Exception) {
            Result.failure(Exception(e.localizedMessage ?: context.getString(R.string.feedback_error_unexpected)))
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {}
        }
    }

    private fun isSuccessPayload(responseBody: String): Boolean {
        return try {
            JSONObject(responseBody).optString("status") == "success"
        } catch (_: Exception) {
            false
        }
    }

    fun createEmailIntent(report: UserReport): Intent {
        val fallbackTitle = context.getString(R.string.feedback_default_title)
        val noDetails = context.getString(R.string.feedback_no_details)
        val subject = "[Calculator Feedback] ${report.category} - ${report.title.ifBlank { fallbackTitle }}"
        val timeFormatted = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(report.timestamp))
        val body = buildString {
            appendLine("=== USER FEEDBACK ===")
            appendLine("Type: ${report.category}")
            appendLine("Subject: ${report.title.ifBlank { fallbackTitle }}")
            if (report.email.isNotBlank()) {
                appendLine("Contact: ${report.email}")
            }
            appendLine()
            appendLine("=== DETAILS ===")
            appendLine(report.description.ifBlank { noDetails })
            appendLine()
            if (report.includeDiagnostics) {
                appendLine("=== SYSTEM DIAGNOSTICS (With User Consent) ===")
                appendLine("App: Calculator")
                appendLine("App Version: ${report.appVersion}")
                appendLine("Device: ${report.deviceModel}")
                appendLine("Android: ${report.androidVersion}")
                appendLine("Locale: ${report.localeTag}")
                appendLine("Angle Mode: ${if (report.isRadMode) "Radians (RAD)" else "Degrees (DEG)"}")
                appendLine("Timestamp: $timeFormatted")
            } else {
                appendLine("System Diagnostics: Omitted by user choice")
            }
        }

        return Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$DEVELOPER_EMAIL")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun getFormattedReportText(report: UserReport): String {
        val fallbackTitle = context.getString(R.string.feedback_default_title)
        val noDetails = context.getString(R.string.feedback_no_details)
        val timeFormatted = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(report.timestamp))
        return buildString {
            appendLine("Type: ${report.category}")
            appendLine("Subject: ${report.title.ifBlank { fallbackTitle }}")
            if (report.email.isNotBlank()) {
                appendLine("Contact: ${report.email}")
            }
            appendLine("Details: ${report.description.ifBlank { noDetails }}")
            if (report.includeDiagnostics) {
                appendLine("Device: ${report.deviceModel} | ${report.androidVersion}")
                appendLine("App Version: ${report.appVersion} | Locale: ${report.localeTag} | Mode: ${if (report.isRadMode) "RAD" else "DEG"}")
                appendLine("Time: $timeFormatted")
            }
        }
    }
}
