package com.example.report

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.calculator.CalculatorViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReportIssueDialog(
    viewModel: CalculatorViewModel,
    onDismiss: () -> Unit,
    isDark: Boolean
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val submitState by viewModel.reportSubmitState.collectAsState()
    val isRadMode by viewModel.isRadMode.collectAsState()

    val bugLabel = stringResource(R.string.feedback_type_bug)
    val calculationLabel = stringResource(R.string.feedback_type_calculation)
    val suggestionLabel = stringResource(R.string.feedback_type_suggestion)
    val generalLabel = stringResource(R.string.feedback_type_general)

    val categories = listOf(
        FeedbackCategoryOption(
            label = bugLabel,
            icon = FeedbackTypeIcons.BugReport,
            payloadValue = "🐛 $bugLabel",
            testTag = "feedback_chip_bug"
        ),
        FeedbackCategoryOption(
            label = calculationLabel,
            icon = FeedbackTypeIcons.Calculate,
            payloadValue = "🧮 $calculationLabel",
            testTag = "feedback_chip_calculation"
        ),
        FeedbackCategoryOption(
            label = suggestionLabel,
            icon = FeedbackTypeIcons.Lightbulb,
            payloadValue = "💡 $suggestionLabel",
            testTag = "feedback_chip_suggestion"
        ),
        FeedbackCategoryOption(
            label = generalLabel,
            icon = FeedbackTypeIcons.RateReview,
            payloadValue = "💬 $generalLabel",
            testTag = "feedback_chip_general"
        )
    )
    var selectedCategoryIndex by rememberSaveable { mutableStateOf(0) }
    val selectedCategory = categories[selectedCategoryIndex].payloadValue

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var emailError by rememberSaveable { mutableStateOf<String?>(null) }
    var includeDiagnostics by rememberSaveable { mutableStateOf(false) }
    var userConsentAgreed by rememberSaveable { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme
    val dialogBg = colorScheme.surfaceContainerHigh
    val cardBg = colorScheme.surfaceContainerLow
    val inputBorder = colorScheme.outline
    val textColor = colorScheme.onSurface
    val subtextColor = colorScheme.onSurfaceVariant
    val accentColor = colorScheme.primary
    val onAccentColor = colorScheme.onPrimary
    val chipSelectedBg = colorScheme.secondaryContainer
    val chipSelectedTxt = colorScheme.onSecondaryContainer
    val chipUnselectedBg = colorScheme.surfaceContainer

    fun handleSubmit() {
        val trimmedLength = FeedbackConstraints.trimmedLength(description)
        val trimmedEmail = email.trim()
        when {
            trimmedLength == 0 -> {
                Toast.makeText(context, resources.getString(R.string.feedback_toast_enter_details), Toast.LENGTH_SHORT).show()
            }
            trimmedLength < FeedbackConstraints.MIN_DESCRIPTION_LENGTH -> {
                Toast.makeText(
                    context,
                    resources.getString(
                        R.string.feedback_error_desc_too_short,
                        FeedbackConstraints.MIN_DESCRIPTION_LENGTH,
                        trimmedLength
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
            trimmedLength > FeedbackConstraints.MAX_DESCRIPTION_LENGTH -> {
                Toast.makeText(
                    context,
                    resources.getString(
                        R.string.feedback_error_desc_too_long,
                        FeedbackConstraints.MAX_DESCRIPTION_LENGTH
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
            trimmedEmail.isNotEmpty() && !EmailValidator.isValid(trimmedEmail) -> {
                emailError = resources.getString(R.string.feedback_error_invalid_email)
                Toast.makeText(context, resources.getString(R.string.feedback_toast_invalid_email), Toast.LENGTH_SHORT).show()
            }
            else -> {
                emailError = null
                viewModel.submitReportToSheet(
                    category = selectedCategory,
                    title = title.ifBlank { resources.getString(R.string.feedback_default_title) },
                    description = description,
                    email = trimmedEmail,
                    includeDiagnostics = includeDiagnostics
                )
            }
        }
    }

    fun handleEmail() {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isNotEmpty() && !EmailValidator.isValid(trimmedEmail)) {
            emailError = resources.getString(R.string.feedback_error_invalid_email)
            Toast.makeText(context, resources.getString(R.string.feedback_toast_invalid_email), Toast.LENGTH_SHORT).show()
        } else {
            emailError = null
            val intent = viewModel.createEmailIntent(
                category = selectedCategory,
                title = title.ifBlank { resources.getString(R.string.feedback_default_title) },
                description = description,
                email = trimmedEmail,
                includeDiagnostics = includeDiagnostics
            )
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, resources.getString(R.string.feedback_no_email_client), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun handleCopy() {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isNotEmpty() && !EmailValidator.isValid(trimmedEmail)) {
            emailError = resources.getString(R.string.feedback_error_invalid_email)
            Toast.makeText(context, resources.getString(R.string.feedback_toast_invalid_email), Toast.LENGTH_SHORT).show()
        } else {
            emailError = null
            val text = viewModel.getFormattedReportText(
                category = selectedCategory,
                title = title.ifBlank { resources.getString(R.string.feedback_default_title) },
                description = description.ifBlank { resources.getString(R.string.feedback_no_details) },
                email = trimmedEmail,
                includeDiagnostics = includeDiagnostics
            )
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.feedback_clipboard_label), text))
            Toast.makeText(context, resources.getString(R.string.feedback_copied_toast), Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(
        onDismissRequest = {
            viewModel.resetReportSubmitState()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .testTag("dialog_report_issue")
                .widthIn(max = if (isLandscape) 740.dp else 440.dp)
                .fillMaxWidth(if (isLandscape) 0.88f else 0.92f)
                .heightIn(max = if (isLandscape) 375.dp else 680.dp)
                .padding(vertical = if (isLandscape) 8.dp else 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = dialogBg,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Header (Icon, Title, Subtitle, Close Button)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "💬", fontSize = 18.sp)
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.feedback_dialog_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                            )
                            Text(
                                text = stringResource(R.string.feedback_dialog_subtitle),
                                style = MaterialTheme.typography.labelSmall.copy(color = subtextColor)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            viewModel.resetReportSubmitState()
                            onDismiss()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.desc_close),
                            tint = subtextColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = inputBorder.copy(alpha = 0.3f), thickness = 0.5.dp)

                AnimatedVisibility(visible = submitState is ReportSubmitState.Submitting) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .testTag("report_submit_linear_progress"),
                        color = accentColor,
                        trackColor = colorScheme.surfaceVariant
                    )
                }

                // Body Content
                if (submitState is ReportSubmitState.Success) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "✅", fontSize = 26.sp)
                        }
                        Text(
                            text = stringResource(R.string.feedback_success_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        )
                        Text(
                            text = (submitState as ReportSubmitState.Success).message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = textColor,
                                lineHeight = 20.sp
                            ),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
                                viewModel.resetReportSubmitState()
                                onDismiss()
                            },
                            shapes = ButtonDefaults.shapes(
                                shape = RoundedCornerShape(16.dp),
                                pressedShape = RoundedCornerShape(8.dp)
                            ),
                            modifier = Modifier
                                .widthIn(min = 140.dp)
                                .height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = onAccentColor
                            )
                        ) {
                            Text(stringResource(R.string.feedback_btn_done), fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (isLandscape) {
                    // Landscape Mode: 2-Column Balanced Architecture
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Left Column (weight 1f): Categories, Title, Email
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (submitState is ReportSubmitState.Error) {
                                ErrorCard(
                                    errorMessage = (submitState as ReportSubmitState.Error).error,
                                    isDark = isDark
                                )
                            }

                            Text(
                                text = stringResource(R.string.feedback_type_label),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor
                                )
                            )
                            CategoryChipGrid(
                                categories = categories,
                                selectedIndex = selectedCategoryIndex,
                                onSelect = { selectedCategoryIndex = it },
                                accentColor = accentColor,
                                chipSelectedBg = chipSelectedBg,
                                chipUnselectedBg = chipUnselectedBg,
                                inputBorder = inputBorder,
                                textColor = textColor,
                                isDark = isDark,
                                compact = true
                            )

                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text(stringResource(R.string.feedback_hint_summary)) },
                                placeholder = { Text(stringResource(R.string.feedback_placeholder_summary)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("report_title_input"),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentColor,
                                    unfocusedBorderColor = inputBorder
                                )
                            )

                            OutlinedTextField(
                                value = email,
                                onValueChange = { input ->
                                    email = input
                                    if (emailError != null) {
                                        emailError = if (input.isNotBlank() && !EmailValidator.isValid(input)) {
                                            resources.getString(R.string.feedback_error_invalid_email)
                                        } else {
                                            null
                                        }
                                    }
                                },
                                label = { Text(stringResource(R.string.feedback_hint_email)) },
                                placeholder = { Text(stringResource(R.string.feedback_placeholder_email)) },
                                singleLine = true,
                                isError = emailError != null,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                supportingText = {
                                    if (emailError != null) {
                                        Text(
                                            text = emailError ?: "",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                            modifier = Modifier.testTag("report_email_error")
                                        )
                                    }
                                },
                                trailingIcon = {
                                    if (emailError != null) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = stringResource(R.string.desc_invalid_email),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("report_email_input"),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentColor,
                                    unfocusedBorderColor = inputBorder,
                                    errorBorderColor = MaterialTheme.colorScheme.error,
                                    errorLabelColor = MaterialTheme.colorScheme.error,
                                    errorTrailingIconColor = MaterialTheme.colorScheme.error
                                )
                            )
                        }

                        // Right Column (weight 1f): Description, Checkboxes, Action Buttons
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DescriptionInputField(
                                description = description,
                                onDescriptionChange = { description = it },
                                accentColor = accentColor,
                                inputBorder = inputBorder,
                                subtextColor = subtextColor
                            )

                            FeedbackOptionsAndActionsSection(
                                includeDiagnostics = includeDiagnostics,
                                onIncludeDiagnosticsChange = { includeDiagnostics = it },
                                userConsentAgreed = userConsentAgreed,
                                onUserConsentChange = { userConsentAgreed = it },
                                description = description,
                                submitState = submitState,
                                isRadMode = isRadMode,
                                cardBg = cardBg,
                                accentColor = accentColor,
                                textColor = textColor,
                                subtextColor = subtextColor,
                                isDark = isDark,
                                compact = true,
                                onSubmit = { handleSubmit() },
                                onEmail = { handleEmail() },
                                onCopy = { handleCopy() }
                            )
                        }
                    }
                } else {
                    // Portrait Mode: Single Continuous Vertical Scrollable Form
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (submitState is ReportSubmitState.Error) {
                            ErrorCard(
                                errorMessage = (submitState as ReportSubmitState.Error).error,
                                isDark = isDark
                            )
                        }

                        Text(
                            text = stringResource(R.string.feedback_type_label),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = textColor
                            )
                        )
                        CategoryChipGrid(
                            categories = categories,
                            selectedIndex = selectedCategoryIndex,
                            onSelect = { selectedCategoryIndex = it },
                            accentColor = accentColor,
                            chipSelectedBg = chipSelectedBg,
                            chipUnselectedBg = chipUnselectedBg,
                            inputBorder = inputBorder,
                            textColor = textColor,
                            isDark = isDark,
                            compact = false
                        )

                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text(stringResource(R.string.feedback_hint_summary)) },
                            placeholder = { Text(stringResource(R.string.feedback_placeholder_summary)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_title_input"),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = inputBorder
                            )
                        )

                        DescriptionInputField(
                            description = description,
                            onDescriptionChange = { description = it },
                            accentColor = accentColor,
                            inputBorder = inputBorder,
                            subtextColor = subtextColor
                        )

                        OutlinedTextField(
                            value = email,
                            onValueChange = { input ->
                                email = input
                                if (emailError != null) {
                                    emailError = if (input.isNotBlank() && !EmailValidator.isValid(input)) {
                                        resources.getString(R.string.feedback_error_invalid_email)
                                    } else {
                                        null
                                    }
                                }
                            },
                            label = { Text(stringResource(R.string.feedback_hint_email)) },
                            placeholder = { Text(stringResource(R.string.feedback_placeholder_email)) },
                            singleLine = true,
                            isError = emailError != null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done
                            ),
                            supportingText = {
                                if (emailError != null) {
                                    Text(
                                        text = emailError ?: "",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                        modifier = Modifier.testTag("report_email_error")
                                    )
                                }
                            },
                            trailingIcon = {
                                if (emailError != null) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = stringResource(R.string.desc_invalid_email),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_email_input"),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = inputBorder,
                                errorBorderColor = MaterialTheme.colorScheme.error,
                                errorLabelColor = MaterialTheme.colorScheme.error,
                                errorTrailingIconColor = MaterialTheme.colorScheme.error
                            )
                        )

                        FeedbackOptionsAndActionsSection(
                            includeDiagnostics = includeDiagnostics,
                            onIncludeDiagnosticsChange = { includeDiagnostics = it },
                            userConsentAgreed = userConsentAgreed,
                            onUserConsentChange = { userConsentAgreed = it },
                            description = description,
                            submitState = submitState,
                            isRadMode = isRadMode,
                            cardBg = cardBg,
                            accentColor = accentColor,
                            textColor = textColor,
                            subtextColor = subtextColor,
                            isDark = isDark,
                            compact = false,
                            onSubmit = { handleSubmit() },
                            onEmail = { handleEmail() },
                            onCopy = { handleCopy() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    errorMessage: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("⚠️", fontSize = 16.sp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontSize = 11.5.sp
                )
            )
        }
    }
}

private data class FeedbackCategoryOption(
    val label: String,
    val icon: ImageVector,
    val payloadValue: String,
    val testTag: String
)

private object FeedbackTypeIcons {
    val BugReport: ImageVector by lazy {
        roundedMaterialIcon(
            name = "Rounded.BugReport",
            "M19 8h-1.81c-.45-.78-1.07-1.45-1.82-1.96l.93-.93c.39-.39.39-1.02 0-1.41-.39-.39-1.02-.39-1.41 0l-1.47 1.47C12.96 5.06 12.49 5 12 5s-.96.06-1.41.17L9.11 3.7c-.39-.39-1.02-.39-1.41 0-.39.39-.39 1.02 0 1.41l.92.93C7.88 6.55 7.26 7.22 6.81 8H5c-.55 0-1 .45-1 1s.45 1 1 1h1.09c-.05.33-.09.66-.09 1v1H5c-.55 0-1 .45-1 1s.45 1 1 1h1v1c0 .34.04.67.09 1H5c-.55 0-1 .45-1 1s.45 1 1 1h1.81c1.04 1.79 2.97 3 5.19 3s4.15-1.21 5.19-3H19c.55 0 1-.45 1-1s-.45-1-1-1h-1.09c.05-.33.09-.66.09-1v-1h1c.55 0 1-.45 1-1s-.45-1-1-1h-1v-1c0-.34-.04-.67-.09-1H19c.55 0 1-.45 1-1s-.45-1-1-1zm-6 8h-2c-.55 0-1-.45-1-1s.45-1 1-1h2c.55 0 1 .45 1 1s-.45 1-1 1zm0-4h-2c-.55 0-1-.45-1-1s.45-1 1-1h2c.55 0 1 .45 1 1s-.45 1-1 1z"
        )
    }

    val Calculate: ImageVector by lazy {
        roundedMaterialIcon(
            name = "Rounded.Calculate",
            "M19,3H5C3.9,3,3,3.9,3,5v14c0,1.1,0.9,2,2,2h14c1.1,0,2-0.9,2-2V5C21,3.9,20.1,3,19,3z M13.56,6.53L13.56,6.53 c0.29-0.29,0.77-0.29,1.06,0l0.88,0.88l0.88-0.88c0.29-0.29,0.77-0.29,1.06,0l0,0c0.29,0.29,0.29,0.77,0,1.06l-0.88,0.88l0.88,0.88 c0.29,0.29,0.29,0.77,0,1.06v0c-0.29,0.29-0.77,0.29-1.06,0L15.5,9.54l-0.88,0.88c-0.29,0.29-0.77,0.29-1.06,0l0,0 c-0.29-0.29-0.29-0.77,0-1.06l0.88-0.88l-0.88-0.88C13.26,7.3,13.26,6.82,13.56,6.53z M7,7.72h3.5c0.41,0,0.75,0.34,0.75,0.75v0 c0,0.41-0.34,0.75-0.75,0.75H7c-0.41,0-0.75-0.34-0.75-0.75v0C6.25,8.06,6.59,7.72,7,7.72z M10.75,16H9.5v1.25 C9.5,17.66,9.16,18,8.75,18h0C8.34,18,8,17.66,8,17.25V16H6.75C6.34,16,6,15.66,6,15.25v0c0-0.41,0.34-0.75,0.75-0.75H8v-1.25 c0-0.41,0.34-0.75,0.75-0.75h0c0.41,0,0.75,0.34,0.75,0.75v1.25h1.25c0.41,0,0.75,0.34,0.75,0.75v0C11.5,15.66,11.16,16,10.75,16z M17.25,17.25h-3.5c-0.41,0-0.75-0.34-0.75-0.75l0,0c0-0.41,0.34-0.75,0.75-0.75h3.5c0.41,0,0.75,0.34,0.75,0.75l0,0 C18,16.91,17.66,17.25,17.25,17.25z M17.25,14.75h-3.5C13.34,14.75,13,14.41,13,14v0c0-0.41,0.34-0.75,0.75-0.75h3.5 c0.41,0,0.75,0.34,0.75,0.75v0C18,14.41,17.66,14.75,17.25,14.75z"
        )
    }

    val Lightbulb: ImageVector by lazy {
        roundedMaterialIcon(
            name = "Rounded.Lightbulb",
            "M12,22c1.1,0,2-0.9,2-2h-4C10,21.1,10.9,22,12,22z",
            "M9,19h6c0.55,0,1-0.45,1-1v0c0-0.55-0.45-1-1-1H9c-0.55,0-1,0.45-1,1v0C8,18.55,8.45,19,9,19z",
            "M12,2C7.86,2,4.5,5.36,4.5,9.5c0,3.82,2.66,5.86,3.77,6.5h7.46c1.11-0.64,3.77-2.68,3.77-6.5C19.5,5.36,16.14,2,12,2z"
        )
    }

    val RateReview: ImageVector by lazy {
        roundedMaterialIcon(
            name = "Rounded.RateReview",
            "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM6 14v-2.47l6.88-6.88c.2-.2.51-.2.71 0l1.77 1.77c.2.2.2.51 0 .71L8.47 14H6zm11 0h-6.5l2-2H17c.55 0 1 .45 1 1s-.45 1-1 1z"
        )
    }
}

private fun roundedMaterialIcon(name: String, vararg paths: String): ImageVector {
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fillBrush = SolidColor(Color.Black)
        for (pathData in paths) {
            addPath(
                pathData = PathParser().parsePathString(pathData).toNodes(),
                fill = fillBrush
            )
        }
    }.build()
}

@Composable
private fun CategoryChipGrid(
    categories: List<FeedbackCategoryOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    accentColor: Color,
    chipSelectedBg: Color,
    chipUnselectedBg: Color,
    inputBorder: Color,
    textColor: Color,
    isDark: Boolean,
    compact: Boolean = false
) {
    val selectedChipTextColor = MaterialTheme.colorScheme.onSecondaryContainer
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        categories.indices.chunked(2).forEach { rowIndices ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (index in rowIndices) {
                    FeedbackCategoryChip(
                        option = categories[index],
                        isSelected = selectedIndex == index,
                        onClick = { onSelect(index) },
                        accentColor = accentColor,
                        chipSelectedBg = chipSelectedBg,
                        chipUnselectedBg = chipUnselectedBg,
                        selectedTextColor = selectedChipTextColor,
                        unselectedTextColor = textColor,
                        inputBorder = inputBorder,
                        compact = compact,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackCategoryChip(
    option: FeedbackCategoryOption,
    isSelected: Boolean,
    onClick: () -> Unit,
    accentColor: Color,
    chipSelectedBg: Color,
    chipUnselectedBg: Color,
    selectedTextColor: Color,
    unselectedTextColor: Color,
    inputBorder: Color,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = when {
            isPressed -> 6.dp
            isSelected -> 14.dp
            else -> 8.dp
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "feedbackChipShape"
    )
    val animatedBg by animateColorAsState(
        targetValue = if (isSelected) chipSelectedBg else chipUnselectedBg,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "feedbackChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) selectedTextColor else unselectedTextColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "feedbackChipContent"
    )
    Surface(
        selected = isSelected,
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .semantics { role = Role.RadioButton }
            .testTag(option.testTag),
        shape = RoundedCornerShape(cornerRadius.coerceAtLeast(4.dp)),
        color = animatedBg,
        contentColor = contentColor,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 0.5.dp,
            color = if (isSelected) accentColor else inputBorder.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    vertical = if (compact) 7.dp else 9.dp,
                    horizontal = if (compact) 6.dp else 8.dp
                ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
            Text(
                text = option.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    fontSize = if (compact) 11.sp else 12.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DescriptionInputField(
    description: String,
    onDescriptionChange: (String) -> Unit,
    accentColor: Color,
    inputBorder: Color,
    subtextColor: Color
) {
    val trimmedLength = FeedbackConstraints.trimmedLength(description)
    val isTooShort = trimmedLength in 1 until FeedbackConstraints.MIN_DESCRIPTION_LENGTH
    val isTooLong = trimmedLength > FeedbackConstraints.MAX_DESCRIPTION_LENGTH
    val isError = isTooShort || isTooLong
    val colorScheme = MaterialTheme.colorScheme

    OutlinedTextField(
        value = description,
        onValueChange = onDescriptionChange,
        label = { Text(stringResource(R.string.feedback_hint_description)) },
        placeholder = { Text(stringResource(R.string.feedback_placeholder_description)) },
        minLines = 3,
        maxLines = 5,
        isError = isError,
        supportingText = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isTooShort -> Text(
                        text = stringResource(
                            R.string.feedback_error_desc_too_short,
                            FeedbackConstraints.MIN_DESCRIPTION_LENGTH,
                            trimmedLength
                        ),
                        color = colorScheme.error,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_desc_error")
                    )
                    isTooLong -> Text(
                        text = stringResource(
                            R.string.feedback_error_desc_too_long,
                            FeedbackConstraints.MAX_DESCRIPTION_LENGTH
                        ),
                        color = colorScheme.error,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_desc_error")
                    )
                    else -> Spacer(modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        R.string.feedback_desc_counter,
                        trimmedLength,
                        FeedbackConstraints.MAX_DESCRIPTION_LENGTH
                    ),
                    color = if (isTooLong) colorScheme.error else subtextColor,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    modifier = Modifier.testTag("report_desc_counter")
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_desc_input"),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = accentColor,
            unfocusedBorderColor = inputBorder,
            errorBorderColor = colorScheme.error,
            errorLabelColor = colorScheme.error
        )
    )
}

@Composable
private fun FeedbackOptionsAndActionsSection(
    includeDiagnostics: Boolean,
    onIncludeDiagnosticsChange: (Boolean) -> Unit,
    userConsentAgreed: Boolean,
    onUserConsentChange: (Boolean) -> Unit,
    description: String,
    submitState: ReportSubmitState,
    isRadMode: Boolean,
    cardBg: Color,
    accentColor: Color,
    textColor: Color,
    subtextColor: Color,
    isDark: Boolean,
    compact: Boolean,
    onSubmit: () -> Unit,
    onEmail: () -> Unit,
    onCopy: () -> Unit
) {
    val verticalPadding = if (compact) 2.dp else 4.dp
    val iconSpacer = if (compact) 4.dp else 6.dp
    val diagTextSize = if (compact) 11.sp else 11.5.sp
    val consentLineHeight = if (compact) 15.sp else 16.sp
    val canSubmit = userConsentAgreed &&
        FeedbackConstraints.isDescriptionValid(description) &&
        submitState !is ReportSubmitState.Submitting

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onIncludeDiagnosticsChange(!includeDiagnostics) }
            .padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = includeDiagnostics,
            onCheckedChange = onIncludeDiagnosticsChange,
            modifier = Modifier.testTag("report_diagnostics_checkbox"),
            colors = CheckboxDefaults.colors(checkedColor = accentColor)
        )
        Spacer(modifier = Modifier.width(iconSpacer))
        Text(
            text = stringResource(R.string.feedback_checkbox_diagnostics),
            style = MaterialTheme.typography.bodySmall.copy(color = textColor, fontSize = diagTextSize)
        )
    }

    AnimatedVisibility(visible = includeDiagnostics) {
        DiagnosticsCard(
            isRadMode = isRadMode,
            cardBg = cardBg,
            accentColor = accentColor,
            subtextColor = subtextColor
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onUserConsentChange(!userConsentAgreed) }
            .padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = userConsentAgreed,
            onCheckedChange = onUserConsentChange,
            modifier = Modifier.testTag("report_consent_checkbox"),
            colors = CheckboxDefaults.colors(checkedColor = accentColor)
        )
        Spacer(modifier = Modifier.width(iconSpacer))
        Text(
            text = stringResource(R.string.feedback_checkbox_consent),
            style = MaterialTheme.typography.bodySmall.copy(
                color = textColor,
                fontSize = diagTextSize,
                lineHeight = consentLineHeight
            )
        )
    }

    ActionButtons(
        submitState = submitState,
        canSubmit = canSubmit,
        accentColor = accentColor,
        isDark = isDark,
        onSubmit = onSubmit,
        onEmail = onEmail,
        onCopy = onCopy
    )
}

@Composable
private fun DiagnosticsCard(
    isRadMode: Boolean,
    cardBg: Color,
    accentColor: Color,
    subtextColor: Color
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_diagnostics_card")
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = stringResource(R.string.feedback_diagnostics_header),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    fontSize = 11.sp
                )
            )
            Text(
                text = stringResource(
                    R.string.feedback_diagnostics_body,
                    ReportDiagnostics.formatAppVersion(),
                    Build.VERSION.RELEASE,
                    Build.VERSION.SDK_INT,
                    ReportDiagnostics.formatDeviceModel(),
                    ReportDiagnostics.currentLocaleTag(),
                    if (isRadMode) "RAD" else "DEG"
                ),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    color = subtextColor,
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp
                ),
                modifier = Modifier.testTag("report_diagnostics_body")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionButtons(
    submitState: ReportSubmitState,
    canSubmit: Boolean,
    accentColor: Color,
    isDark: Boolean,
    onSubmit: () -> Unit,
    onEmail: () -> Unit,
    onCopy: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val spinnerStrokePx = with(LocalDensity.current) { 2.dp.toPx() }
    val secondaryButtonShapes = ButtonDefaults.shapes(
        shape = RoundedCornerShape(14.dp),
        pressedShape = RoundedCornerShape(8.dp)
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onSubmit,
            shapes = ButtonDefaults.shapes(
                shape = RoundedCornerShape(16.dp),
                pressedShape = RoundedCornerShape(8.dp)
            ),
            enabled = canSubmit,
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = colorScheme.onPrimary,
                disabledContainerColor = colorScheme.surfaceVariant,
                disabledContentColor = colorScheme.onSurfaceVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("submit_report_button")
        ) {
            if (submitState is ReportSubmitState.Submitting) {
                CircularWavyProgressIndicator(
                    modifier = Modifier
                        .size(22.dp)
                        .testTag("report_submit_spinner"),
                    color = colorScheme.onSurfaceVariant,
                    trackColor = colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                    stroke = Stroke(width = spinnerStrokePx, cap = StrokeCap.Round),
                    trackStroke = Stroke(width = spinnerStrokePx, cap = StrokeCap.Round),
                    wavelength = 8.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.feedback_btn_submitting), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            } else {
                Text(stringResource(R.string.feedback_btn_submit), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onEmail,
                shapes = secondaryButtonShapes,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Text(stringResource(R.string.feedback_btn_email), maxLines = 1, fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = onCopy,
                shapes = secondaryButtonShapes,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Text(stringResource(R.string.feedback_btn_copy), maxLines = 1, fontSize = 12.sp)
            }
        }
    }
}
