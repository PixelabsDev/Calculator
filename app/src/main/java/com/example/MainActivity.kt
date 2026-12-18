package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.calculator.CalculatorViewModel
import com.example.calculator.DisplayTypographyScaler
import com.example.calculator.ExpressionFormatter
import com.example.calculator.ThousandsOutputTransformation
import com.example.data.HistoryEntry
import com.example.report.ReportIssueDialog
import com.example.ui.theme.MyApplicationTheme
import java.util.Locale

val LocalButtonAspectRatio = compositionLocalOf { 1f }

@Immutable
data class CalculatorColors(
    val appBg: Color,
    val displayBg: Color,
    val keypadBg: Color,
    val numberBtnBg: Color,
    val numberBtnTxt: Color,
    val operatorBtnBg: Color,
    val operatorBtnTxt: Color,
    val scientificBtnBg: Color,
    val scientificBtnTxt: Color,
    val clearBtnBg: Color,
    val clearBtnTxt: Color,
    val equalsBtnBg: Color,
    val equalsBtnTxt: Color,
    val activeToggleBg: Color,
    val activeToggleTxt: Color,
    val icon: Color,
    val displayText: Color,
    val displayPlaceholder: Color,
    val displayPreview: Color,
    val cursor: Color
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val viewModel: CalculatorViewModel = viewModel()
            val isScreenshotBlocked by viewModel.isScreenshotBlocked.collectAsState()

            LaunchedEffect(isScreenshotBlocked) {
                if (isScreenshotBlocked) {
                    window.setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            CalculatorAppScreen(viewModel)
        }
    }
}

private fun resolveDisplayLocale(configuration: Configuration): Locale {
    val defaultLocale = Locale.getDefault()
    val configLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        if (!configuration.locales.isEmpty) configuration.locales[0] else null
    } else {
        @Suppress("DEPRECATION")
        configuration.locale
    }
    return if (configLocale != null &&
        defaultLocale.language == Locale.ENGLISH.language &&
        configLocale.language != Locale.ENGLISH.language
    ) {
        configLocale
    } else {
        defaultLocale
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CalculatorAppScreen(viewModel: CalculatorViewModel = viewModel()) {
    val context = LocalContext.current
    val input by viewModel.inputState.collectAsState()
    val inputFieldValue by viewModel.inputFieldState.collectAsState()
    val keypadEventCounter by viewModel.keypadEventCounter.collectAsState()
    val cursorDismissSignal by viewModel.cursorDismissSignal.collectAsState()
    val isCursorVisible by viewModel.isCursorVisible.collectAsState()
    val isResultState by viewModel.isResultState.collectAsState()
    val isEvaluating by viewModel.isEvaluating.collectAsState()
    val result by viewModel.resultState.collectAsState()
    val errorResId by viewModel.errorResId.collectAsState()
    val displayPreview = errorResId?.let { stringResource(it) } ?: result
    val isRadMode by viewModel.isRadMode.collectAsState()
    val isInvMode by viewModel.isInvMode.collectAsState()
    val isScientificExpanded by viewModel.isScientificExpanded.collectAsState()
    val historyList by viewModel.historyState.collectAsState()
    val isScreenshotBlocked by viewModel.isScreenshotBlocked.collectAsState()

    var showHistoryDrawer by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val currentLocale = remember(configuration) { resolveDisplayLocale(configuration) }
    val decimalSeparator = remember(currentLocale) {
        ExpressionFormatter.localeSeparators(currentLocale).first.toString()
    }

    // Adaptive Material You theming: Android 12+ dynamic wallpaper palette, pre-Android 10 defaults to Dark fallback
    val themeMode by viewModel.themeMode.collectAsState()
    val systemDark = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isSystemInDarkTheme()
    } else {
        true
    }
    val isDark = when (themeMode) {
        com.example.calculator.ThemeMode.SYSTEM -> systemDark
        com.example.calculator.ThemeMode.LIGHT -> false
        com.example.calculator.ThemeMode.DARK -> true
    }

    MyApplicationTheme(darkTheme = isDark) {
        val colorScheme = MaterialTheme.colorScheme
        val calcColors = CalculatorColors(
            appBg = colorScheme.surface,
            displayBg = colorScheme.surfaceContainerLow,
            keypadBg = colorScheme.surface,
            numberBtnBg = colorScheme.surfaceContainerHigh,
            numberBtnTxt = colorScheme.onSurface,
            operatorBtnBg = colorScheme.secondaryContainer,
            operatorBtnTxt = colorScheme.onSecondaryContainer,
            scientificBtnBg = colorScheme.secondaryContainer,
            scientificBtnTxt = colorScheme.onSecondaryContainer,
            clearBtnBg = colorScheme.secondaryContainer,
            clearBtnTxt = colorScheme.onSecondaryContainer,
            equalsBtnBg = colorScheme.primaryContainer,
            equalsBtnTxt = colorScheme.onPrimaryContainer,
            activeToggleBg = colorScheme.primary,
            activeToggleTxt = colorScheme.onPrimary,
            icon = colorScheme.onSurface,
            displayText = colorScheme.onSurface,
            displayPlaceholder = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            displayPreview = colorScheme.onSurfaceVariant,
            cursor = colorScheme.primary
        )

        val displayBgColor = calcColors.displayBg
        val appBgColor = calcColors.appBg
        val keypadBgColor = calcColors.keypadBg
        val numberBtnBg = calcColors.numberBtnBg
        val numberBtnTxt = calcColors.numberBtnTxt
        val operatorBtnBg = calcColors.operatorBtnBg
        val operatorBtnTxt = calcColors.operatorBtnTxt
        val scientificBtnBg = calcColors.scientificBtnBg
        val scientificBtnTxt = calcColors.scientificBtnTxt
        val equalsBtnBg = calcColors.equalsBtnBg
        val equalsBtnTxt = calcColors.equalsBtnTxt
        val iconColor = calcColors.icon

        val expressionFocusRequester = remember { FocusRequester() }
        var isEditableAttached by remember { mutableStateOf(false) }
        LaunchedEffect(isResultState, showHistoryDrawer, showReportDialog, isPortrait, isEditableAttached) {
            if (!isResultState && !showHistoryDrawer && !showReportDialog && isEditableAttached) {
                withFrameNanos { }
                if (!isResultState && !showHistoryDrawer && !showReportDialog && isEditableAttached) {
                    expressionFocusRequester.requestFocus()
                }
            }
        }

        BackHandler(enabled = showHistoryDrawer) {
            showHistoryDrawer = false
        }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = appBgColor,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { padding ->
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBgColor)
    ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                val vibrate = rememberVibrator()
                val historyDesc = stringResource(R.string.desc_history)
                val historyClearDesc = stringResource(R.string.menu_clear_history)
                val toggleThemeDesc = stringResource(R.string.desc_toggle_theme)
                val moreOptionsDesc = stringResource(R.string.desc_more_options)

                // 1. Top Bar Navigation (Material 3 Expressive floating toolbar & morphing history toggle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = if (isPortrait) 6.dp else 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val historyBtnColors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = iconColor,
                        checkedContainerColor = colorScheme.secondaryContainer,
                        checkedContentColor = colorScheme.onSecondaryContainer
                    )
                    FilledTonalIconToggleButton(
                        checked = showHistoryDrawer,
                        onCheckedChange = { next ->
                            vibrate(false)
                            showHistoryDrawer = next
                        },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        colors = historyBtnColors,
                        modifier = Modifier
                            .then(if (!isPortrait) Modifier.size(44.dp) else Modifier)
                            .semantics { contentDescription = historyDesc }
                            .testTag("history_button")
                    ) {
                        HistoryIcon(
                            color = if (showHistoryDrawer) colorScheme.onSecondaryContainer else iconColor
                        )
                    }

                    HorizontalFloatingToolbar(
                        expanded = true,
                        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                            toolbarContainerColor = colorScheme.surfaceContainerHigh,
                            toolbarContentColor = iconColor
                        ),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        expandedShadowElevation = 0.dp,
                        collapsedShadowElevation = 0.dp,
                        modifier = Modifier
                            .height(if (isPortrait) 52.dp else 44.dp)
                            .testTag("top_floating_toolbar")
                    ) {
                        IconButton(
                            onClick = { viewModel.toggleThemeMode() },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier
                                .then(if (!isPortrait) Modifier.size(44.dp) else Modifier)
                                .semantics { contentDescription = toggleThemeDesc }
                                .testTag("theme_toggle_button")
                        ) {
                            when (themeMode) {
                                com.example.calculator.ThemeMode.SYSTEM -> SystemModeIcon(color = iconColor)
                                com.example.calculator.ThemeMode.LIGHT -> LightModeIcon(color = iconColor)
                                com.example.calculator.ThemeMode.DARK -> DarkModeIcon(color = iconColor)
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier
                                    .then(if (!isPortrait) Modifier.size(44.dp) else Modifier)
                                    .semantics { contentDescription = moreOptionsDesc }
                                    .testTag("more_options_button")
                            ) {
                                ThreeDotMenuIcon(color = iconColor)
                            }
                            
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.wrapContentWidth()
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.wrapContentWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.menu_privacy_terms),
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.wrapContentWidth()
                                            )
                                            Text("↗", color = iconColor.copy(alpha = 0.7f), fontSize = 12.sp)
                                        }
                                    },
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_VIEW, "https://policies.pixelabs.in/calculator/".toUri()).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {}
                                        showMenu = false
                                    },
                                    modifier = Modifier
                                        .wrapContentWidth()
                                        .testTag("menu_privacy_terms")
                                )
                                DropMenuItemScreenshotBlock(
                                    isScreenshotBlocked = isScreenshotBlocked,
                                    onToggle = {
                                        viewModel.toggleScreenshotBlock()
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.menu_send_feedback),
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.wrapContentWidth()
                                        )
                                    },
                                    onClick = {
                                        showReportDialog = true
                                        showMenu = false
                                    },
                                    modifier = Modifier
                                        .wrapContentWidth()
                                        .testTag("menu_report_issue")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.menu_clear_history),
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.wrapContentWidth()
                                        )
                                    },
                                    onClick = {
                                        showClearHistoryDialog = true
                                        showMenu = false
                                    },
                                    modifier = Modifier
                                        .wrapContentWidth()
                                        .testTag("menu_clear_history")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(
                                                if (isRadMode) R.string.menu_switch_degrees else R.string.menu_switch_radians
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.wrapContentWidth()
                                        )
                                    },
                                    onClick = {
                                        viewModel.toggleRadMode()
                                        showMenu = false
                                    },
                                    modifier = Modifier.wrapContentWidth()
                                )
                            }
                        }
                    }
                }

                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = showHistoryDrawer,
                    transitionSpec = {
                        if (targetState) {
                            // Opening History: Material 3 Expressive spatial slide down + effects fade in
                            (slideInVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                                initialOffsetY = { -it }
                            ) + fadeIn(
                                animationSpec = motionScheme.defaultEffectsSpec()
                            )).togetherWith(
                                slideOutVertically(
                                    animationSpec = motionScheme.defaultSpatialSpec(),
                                    targetOffsetY = { it / 3 }
                                ) + fadeOut(
                                    animationSpec = motionScheme.fastEffectsSpec()
                                )
                            )
                        } else {
                            // Closing History: Material 3 Expressive spatial slide up + smooth fade in
                            (slideInVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                                initialOffsetY = { it / 3 }
                            ) + fadeIn(
                                animationSpec = motionScheme.defaultEffectsSpec()
                            )).togetherWith(
                                slideOutVertically(
                                    animationSpec = motionScheme.defaultSpatialSpec(),
                                    targetOffsetY = { -it }
                                ) + fadeOut(
                                    animationSpec = motionScheme.fastEffectsSpec()
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "historyPageTransition"
                ) { isHistoryOpen ->
                    if (isHistoryOpen) {
                        // Full Screen History View; vertical drag-to-close is restricted to the bottom handle container
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(appBgColor)
                        ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                        ) {
                            if (historyList.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_title),
                                        style = MaterialTheme.typography.titleMediumEmphasized.copy(
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    )

                                    FilledTonalIconButton(
                                        onClick = { showClearHistoryDialog = true },
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = colorScheme.secondaryContainer,
                                            contentColor = colorScheme.onSecondaryContainer
                                        ),
                                        modifier = Modifier
                                            .size(36.dp)
                                            .semantics {
                                                contentDescription = historyClearDesc
                                            }
                                            .testTag("history_clear_button")
                                    ) {
                                        TrashIcon(
                                            color = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("history_list"),
                                    reverseLayout = true,
                                    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    items(historyList, key = { it.id }) { item ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    viewModel.setInput(item.expression)
                                                    showHistoryDrawer = false
                                                }
                                                .padding(vertical = 4.dp),
                                            horizontalAlignment = Alignment.End
                                        ) {
                                            Text(
                                                text = ExpressionFormatter.formatForDisplay(item.expression, currentLocale),
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    color = colorScheme.onSurfaceVariant,
                                                    fontSize = 20.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = ExpressionFormatter.formatResultForDisplay(item.result, currentLocale),
                                                style = MaterialTheme.typography.headlineLargeEmphasized.copy(
                                                    color = colorScheme.onSurface,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = if (item.result.length > 12) 24.sp else 32.sp,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_empty_state),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }

                        // Pinned Bottom Sheet for "Current expression" with responsive drag handle physics & single-line auto-scaling
                        var handleDragOffset by remember { mutableFloatStateOf(0f) }
                        val animatedHandleOffset by animateFloatAsState(
                            targetValue = handleDragOffset,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "sheetHandleDragOffset"
                        )

                        val rawPreviewText = if (displayPreview.isNotEmpty()) displayPreview else if (input.isNotEmpty()) input else "0"
                        val currentPreviewText = remember(rawPreviewText, currentLocale) {
                            ExpressionFormatter.formatResultForDisplay(rawPreviewText, currentLocale)
                        }
                        val bottomPreviewScroll = rememberScrollState()
                        LaunchedEffect(currentPreviewText) {
                            if (currentPreviewText.isNotEmpty()) {
                                bottomPreviewScroll.animateScrollTo(bottomPreviewScroll.maxValue)
                            }
                        }

                        // Auto-scaling font size for large exponents / long expressions to prevent overflow
                        val bottomPreviewFontSize = when {
                            currentPreviewText.length <= 7 -> 30.sp
                            currentPreviewText.length <= 11 -> 24.sp
                            currentPreviewText.length <= 15 -> 19.sp
                            currentPreviewText.length <= 20 -> 16.sp
                            else -> 13.sp
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, animatedHandleOffset.roundToInt()) }
                                .testTag("history_bottom_handle")
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = { handleDragOffset = 0f },
                                        onDragEnd = {
                                            if (handleDragOffset < -35f || handleDragOffset > 45f) {
                                                showHistoryDrawer = false
                                            }
                                            handleDragOffset = 0f
                                        },
                                        onDragCancel = { handleDragOffset = 0f },
                                        onVerticalDrag = { change, dragAmount ->
                                            handleDragOffset += dragAmount
                                            change.consume()
                                            if (handleDragOffset < -70f || handleDragOffset > 90f) {
                                                showHistoryDrawer = false
                                            }
                                        }
                                    )
                                }
                                .clickable { showHistoryDrawer = false },
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            color = colorScheme.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp)
                            ) {
                                // Drag handle pill indicator
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_current_expression),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .horizontalScroll(bottomPreviewScroll),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Text(
                                            text = currentPreviewText,
                                            style = MaterialTheme.typography.headlineLarge.copy(
                                                fontSize = bottomPreviewFontSize,
                                                color = colorScheme.onSurface,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            textAlign = TextAlign.End,
                                            fontFamily = FontFamily.SansSerif
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (isPortrait) {
                        // Standard Portrait Calculator View with swipe-down-to-history gesture
                        var calcSwipeDownAccumulator by remember { mutableFloatStateOf(0f) }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = { calcSwipeDownAccumulator = 0f },
                                        onDragEnd = {
                                            if (calcSwipeDownAccumulator > 50f) {
                                                showHistoryDrawer = true
                                            }
                                            calcSwipeDownAccumulator = 0f
                                        },
                                        onDragCancel = { calcSwipeDownAccumulator = 0f },
                                        onVerticalDrag = { change, dragAmount ->
                                            if (dragAmount > 0) {
                                                calcSwipeDownAccumulator += dragAmount
                                                if (calcSwipeDownAccumulator > 120f) {
                                                    showHistoryDrawer = true
                                                    change.consume()
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                        // Material You Expressive Display Card (ergonomic center-bottom anchor)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .defaultMinSize(minHeight = 148.dp)
                                .padding(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = displayBgColor
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(0.55f)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { showHistoryDrawer = true }
                                    )

                                    CalculatorExpressionDisplay(
                                        fieldValue = inputFieldValue,
                                        keypadEventCounter = keypadEventCounter,
                                        cursorDismissSignal = cursorDismissSignal,
                                        isResultState = isResultState,
                                        isCursorVisible = isCursorVisible,
                                        activeLocale = currentLocale,
                                        onFieldValueChange = { viewModel.onInputFieldValueChange(it) },
                                        onEdgeTapSnapCursor = { targetIndex -> viewModel.moveCursorTo(targetIndex, dismissHandle = true) },
                                        previewResult = displayPreview,
                                        inputSizeTiers = DisplayTypographyScaler.PORTRAIT_INPUT_SIZES_SP,
                                        resultSizeTiers = DisplayTypographyScaler.PORTRAIT_RESULT_SIZES_SP,
                                        previewSizeTiers = DisplayTypographyScaler.PORTRAIT_PREVIEW_SIZES_SP,
                                        inputBaseStyle = MaterialTheme.typography.displayLarge.copy(
                                            fontWeight = FontWeight.Normal,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        resultBaseStyle = MaterialTheme.typography.displayLargeEmphasized.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        previewBaseStyle = MaterialTheme.typography.headlineLarge.copy(
                                            fontWeight = FontWeight.Normal,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        textColor = calcColors.displayText,
                                        placeholderColor = calcColors.displayPlaceholder,
                                        previewColor = calcColors.displayPreview.copy(alpha = 0.78f),
                                        cursorColor = calcColors.cursor,
                                        focusRequester = expressionFocusRequester,
                                        onEditableAttachedChange = { isEditableAttached = it },
                                        onDisplayFitConfigChanged = viewModel::updateDisplayFitConfig,
                                        onVerifyFittedWidths = viewModel::ensureResultFitsWidth,
                                        modifier = Modifier.fillMaxWidth(),
                                        contentVerticalArrangement = Arrangement.Center,
                                        spaceBetweenInputAndPreview = 8.dp
                                    )

                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(0.22f)
                                    )
                                }

                                EvaluationWavyIndicator(
                                    isEvaluating = isEvaluating,
                                    indicatorColor = calcColors.cursor,
                                    trackColor = calcColors.displayBg,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Expressive Chevron Expand Toggle & Mode Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val scientificToggleDesc = stringResource(
                                if (isScientificExpanded) R.string.desc_collapse_scientific else R.string.desc_expand_scientific
                            )
                            IconButton(
                                onClick = {
                                    vibrate(false)
                                    viewModel.toggleScientific()
                                },
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (isScientificExpanded) colorScheme.secondaryContainer else Color.Transparent,
                                    contentColor = if (isScientificExpanded) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .semantics { contentDescription = scientificToggleDesc }
                                    .testTag("scientific_toggle")
                            ) {
                                ChevronIcon(
                                    isExpanded = isScientificExpanded,
                                    color = if (isScientificExpanded) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
                                )
                            }

                            if (isRadMode) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "RAD",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmallEmphasized.copy(
                                            color = colorScheme.onSecondaryContainer
                                        )
                                    )
                                }
                            }
                        }

                // 4. Keyboard Section: Expressive spring physics layout transitions
                val targetAspectRatio = if (isScientificExpanded && isPortrait) 1.85f else 1.05f
                val targetKeypadSpacing = if (isScientificExpanded && isPortrait) 6.dp else 12.dp
                val targetKeypadPaddingTop = if (isScientificExpanded && isPortrait) 8.dp else 18.dp
                val targetKeypadPaddingBottom = if (isScientificExpanded && isPortrait) 12.dp else 22.dp
                val targetScientificSpacing = if (isScientificExpanded && isPortrait) 6.dp else 10.dp

                val buttonAspectRatio by animateFloatAsState(
                    targetValue = targetAspectRatio,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    label = "aspectRatioAnim"
                )
                val keypadSpacing by animateDpAsState(
                    targetValue = targetKeypadSpacing,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    label = "keypadSpacingAnim"
                )
                val keypadPaddingTop by animateDpAsState(
                    targetValue = targetKeypadPaddingTop,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    label = "paddingTopAnim"
                )
                val keypadPaddingBottom by animateDpAsState(
                    targetValue = targetKeypadPaddingBottom,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    label = "paddingBottomAnim"
                )
                val scientificSpacing by animateDpAsState(
                    targetValue = targetScientificSpacing,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    label = "scientificSpacingAnim"
                )

                CompositionLocalProvider(LocalButtonAspectRatio provides buttonAspectRatio) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                            .background(keypadBgColor)
                            .padding(start = 16.dp, end = 16.dp, top = keypadPaddingTop, bottom = keypadPaddingBottom),
                        verticalArrangement = Arrangement.spacedBy(keypadSpacing)
                    ) {
                        // Expanded scientific keypad with expressive spring expand/collapse animations
                        AnimatedVisibility(
                            visible = isScientificExpanded,
                            enter = expandVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                                expandFrom = Alignment.Top
                            ) + fadeIn(
                                animationSpec = motionScheme.defaultEffectsSpec()
                            ),
                            exit = shrinkVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                                shrinkTowards = Alignment.Top
                            ) + fadeOut(
                                animationSpec = motionScheme.fastEffectsSpec()
                            )
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(scientificSpacing),
                                modifier = Modifier.padding(bottom = scientificSpacing)
                            ) {
                                // Row 1: √, π, ^, !
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                                ) {
                                    KeypadButton(
                                        label = "√",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("√") }

                                    KeypadButton(
                                        label = "π",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("π") }

                                    KeypadButton(
                                        label = "^",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("^") }

                                    KeypadButton(
                                        label = "!",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("!") }
                                }

                                // Row 2: RadToggle, sin, cos, tan
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                                ) {
                                    KeypadButton(
                                        label = if (isRadMode) "Rad" else "Deg",
                                        bgColor = if (isRadMode) calcColors.activeToggleBg else scientificBtnBg,
                                        txtColor = if (isRadMode) calcColors.activeToggleTxt else scientificBtnTxt,
                                        modifier = Modifier.weight(1f),
                                        fontWeight = FontWeight.Bold
                                    ) { viewModel.toggleRadMode() }

                                    KeypadButton(
                                        label = if (isInvMode) "sin⁻¹" else "sin",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("sin") }

                                    KeypadButton(
                                        label = if (isInvMode) "cos⁻¹" else "cos",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("cos") }

                                    KeypadButton(
                                        label = if (isInvMode) "tan⁻¹" else "tan",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("tan") }
                                }

                                // Row 3: Inv, e, ln, log
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                                ) {
                                    KeypadButton(
                                        label = "Inv",
                                        bgColor = if (isInvMode) calcColors.activeToggleBg else scientificBtnBg,
                                        txtColor = if (isInvMode) calcColors.activeToggleTxt else scientificBtnTxt,
                                        modifier = Modifier.weight(1f),
                                        fontWeight = FontWeight.Bold
                                    ) { viewModel.toggleInvMode() }

                                    KeypadButton(
                                        label = "e",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("e") }

                                    KeypadButton(
                                        label = "ln",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("ln") }

                                    KeypadButton(
                                        label = "log",
                                        bgColor = scientificBtnBg,
                                        txtColor = scientificBtnTxt,
                                        modifier = Modifier.weight(1f)
                                    ) { viewModel.handleKeyPress("log") }
                                }
                            }
                        }

                        // Collapsed key rows
                        // Row 1: AC, ( ), %, ÷
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                        ) {
                            KeypadButton(
                                label = "AC",
                                bgColor = calcColors.clearBtnBg,
                                txtColor = calcColors.clearBtnTxt,
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold
                            ) { viewModel.handleKeyPress("AC") }

                            KeypadButton(
                                label = "( )",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("( )") }

                            KeypadButton(
                                label = "%",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("%") }

                            KeypadButton(
                                label = "÷",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("÷") }
                        }

                        // Row 2: 7, 8, 9, ×
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                        ) {
                            KeypadButton(
                                label = "7",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("7") }

                            KeypadButton(
                                label = "8",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("8") }

                            KeypadButton(
                                label = "9",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("9") }

                            KeypadButton(
                                label = "×",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("×") }
                        }

                        // Row 3: 4, 5, 6, -
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                        ) {
                            KeypadButton(
                                label = "4",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("4") }

                            KeypadButton(
                                label = "5",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("5") }

                            KeypadButton(
                                label = "6",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("6") }

                            KeypadButton(
                                label = "-",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("-") }
                        }

                        // Row 4: 1, 2, 3, +
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                        ) {
                            KeypadButton(
                                label = "1",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("1") }

                            KeypadButton(
                                label = "2",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("2") }

                            KeypadButton(
                                label = "3",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("3") }

                            KeypadButton(
                                label = "+",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("+") }
                        }

                        // Row 5: 0, ., backspace, =
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keypadSpacing)
                        ) {
                            KeypadButton(
                                label = "0",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.handleKeyPress("0") }

                            KeypadButton(
                                label = decimalSeparator,
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f),
                                testTagOverride = "btn_."
                            ) { viewModel.handleKeyPress(decimalSeparator) }

                            KeypadButton(
                                label = "⌫",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f),
                                testTagOverride = "btn_backspace",
                                contentDescOverride = stringResource(R.string.desc_backspace),
                                iconContent = { BackspaceIcon(color = numberBtnTxt) }
                            ) { viewModel.handleKeyPress("⌫") }

                            KeypadButton(
                                label = "=",
                                bgColor = equalsBtnBg,
                                txtColor = equalsBtnTxt,
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold
                            ) { viewModel.handleKeyPress("=") }
                        }
                    }
                }
            }
        } else {
            // Dedicated Landscape Calculator View
            LandscapeCalculatorLayout(
                viewModel = viewModel,
                inputFieldValue = inputFieldValue,
                result = displayPreview,
                isRadMode = isRadMode,
                isInvMode = isInvMode,
                isResultState = isResultState,
                isEvaluating = isEvaluating,
                isCursorVisible = isCursorVisible,
                activeLocale = currentLocale,
                decimalSeparator = decimalSeparator,
                colors = calcColors,
                focusRequester = expressionFocusRequester,
                onEditableAttachedChange = { isEditableAttached = it }
            )
        }
    }
}
}
}
}

        if (showClearHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearHistoryDialog = false },
                title = {
                    Text(stringResource(R.string.history_clear_confirm))
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearHistory()
                            showClearHistoryDialog = false
                        },
                        modifier = Modifier.testTag("confirm_clear_history_button")
                    ) {
                        Text(stringResource(R.string.action_clear))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showClearHistoryDialog = false },
                        modifier = Modifier.testTag("cancel_clear_history_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showReportDialog) {
            ReportIssueDialog(
                viewModel = viewModel,
                onDismiss = { showReportDialog = false },
                isDark = isDark
            )
        }
    }
}

@Composable
fun InlineHistoryRow(
    item: HistoryEntry,
    onSelect: (String) -> Unit,
    onDelete: (Long) -> Unit,
    isDark: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val locale = resolveDisplayLocale(LocalConfiguration.current)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onSelect(item.expression) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onDelete(item.id) },
            modifier = Modifier.size(24.dp)
        ) {
            TrashIcon(
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(14.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = "${ExpressionFormatter.formatForDisplay(item.expression, locale)}= ${ExpressionFormatter.formatResultForDisplay(item.result, locale)}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    fontFeatureSettings = "tnum"
                ),
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TrashIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        // Draw top handle/lid accent of trash can
        drawLine(
            color = color,
            start = Offset(w * 0.35f, h * 0.18f),
            end = Offset(w * 0.65f, h * 0.18f),
            strokeWidth = 2.dp.toPx()
        )
        // Draw lid horizontal bar
        drawLine(
            color = color,
            start = Offset(w * 0.16f, h * 0.26f),
            end = Offset(w * 0.84f, h * 0.26f),
            strokeWidth = 2.dp.toPx()
        )
        // Draw main body of bin
        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.26f)
            lineTo(w * 0.30f, h * 0.85f)
            lineTo(w * 0.70f, h * 0.85f)
            lineTo(w * 0.76f, h * 0.26f)
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.dp.toPx()))
        // Inner vertical garbage stripes
        drawLine(
            color = color,
            start = Offset(w * 0.42f, h * 0.36f),
            end = Offset(w * 0.42f, h * 0.75f),
            strokeWidth = 1.6.dp.toPx()
        )
        drawLine(
            color = color,
            start = Offset(w * 0.58f, h * 0.36f),
            end = Offset(w * 0.58f, h * 0.75f),
            strokeWidth = 1.6.dp.toPx()
        )
    }
}

@Composable
fun HistoryIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val r = size.width / 2.4f
        drawCircle(
            color = color,
            radius = r,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x, center.y - r * 0.55f),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x + r * 0.45f, center.y),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
fun ThreeDotMenuIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val radius = 2.dp.toPx()
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        // Top Dot
        drawCircle(color = color, radius = radius, center = Offset(centerX, centerY - 6.dp.toPx()))
        // Center Dot
        drawCircle(color = color, radius = radius, center = Offset(centerX, centerY))
        // Bottom Dot
        drawCircle(color = color, radius = radius, center = Offset(centerX, centerY + 6.dp.toPx()))
    }
}

@Composable
fun LightModeIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        
        // Center sun body
        drawCircle(color = color, radius = 5.dp.toPx(), center = center, style = Stroke(width = 2.dp.toPx()))
        
        // 8 radiating sunburst ticks
        val numTicks = 8
        val innerF = 8.dp.toPx()
        val outerF = 11.dp.toPx()
        for (i in 0 until numTicks) {
            val angle = i * (2 * Math.PI / numTicks)
            val dx = Math.cos(angle).toFloat()
            val dy = Math.sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(center.x + dx * innerF, center.y + dy * innerF),
                end = Offset(center.x + dx * outerF, center.y + dy * outerF),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
fun DarkModeIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.15f)
            cubicTo(
                w * 0.15f, h * 0.25f,
                w * 0.15f, h * 0.75f,
                w * 0.5f, h * 0.85f
            )
            cubicTo(
                w * 0.35f, h * 0.75f,
                w * 0.35f, h * 0.25f,
                w * 0.5f, h * 0.15f
            )
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun SystemModeIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val r = size.width / 3f
        
        // Draw outline of the circle
        drawCircle(
            color = color,
            radius = r,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        
        // Fill the left half
        val path = Path().apply {
            addArc(
                oval = androidx.compose.ui.geometry.Rect(
                    center.x - r,
                    center.y - r,
                    center.x + r,
                    center.y + r
                ),
                startAngleDegrees = 90f,
                sweepAngleDegrees = 180f
            )
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun ChevronIcon(isExpanded: Boolean, modifier: Modifier = Modifier, color: Color) {
    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "chevronRotation"
    )
    Canvas(
        modifier = modifier
            .size(16.dp)
            .graphicsLayer { rotationZ = rotation }
    ) {
        val path = Path()
        val w = size.width
        val h = size.height
        // Arrow pointing downwards initially, rotated by rotationZ
        path.moveTo(w * 0.15f, h * 0.35f)
        path.lineTo(w * 0.5f, h * 0.68f)
        path.lineTo(w * 0.85f, h * 0.35f)
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun BackspaceIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.5f)
            lineTo(w * 0.38f, h * 0.2f)
            lineTo(w * 0.88f, h * 0.2f)
            lineTo(w * 0.88f, h * 0.8f)
            lineTo(w * 0.38f, h * 0.8f)
            close()
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.dp.toPx()))
        // Inner crossing line representing delete label
        drawLine(
            color = color,
            start = Offset(w * 0.48f, h * 0.38f),
            end = Offset(w * 0.72f, h * 0.62f),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = color,
            start = Offset(w * 0.72f, h * 0.38f),
            end = Offset(w * 0.48f, h * 0.62f),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
fun rememberVibrator(): (isSpecial: Boolean) -> Unit {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vibrator = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    return remember(vibrator, haptic) {
        { isSpecial ->
            try {
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val effect = if (isSpecial) {
                            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                        } else {
                            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                        }
                        vibrator.vibrate(effect)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(
                                if (isSpecial) 35L else 18L,
                                if (isSpecial) VibrationEffect.DEFAULT_AMPLITUDE else 120
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(if (isSpecial) 35L else 18L)
                    }
                } else {
                    haptic.performHapticFeedback(
                        if (isSpecial) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                    )
                }
            } catch (_: Exception) {
                try {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                } catch (_: Exception) { }
            }
        }
    }
}

/**
 * Returns a [Shape] whose corner percentage smoothly morphs between [restingPercent] (e.g. 50% pill)
 * and [pressedPercent] (e.g. 24% squircle) driven by Material 3 Expressive spring physics.
 * Corner reads occur inside [Shape.createOutline] to avoid per-frame recompositions during gestures.
 */
@Composable
fun rememberExpressiveMorphShape(
    isPressed: Boolean,
    restingPercent: Float = 50f,
    pressedPercent: Float = 28f
): Shape {
    val cornerPercentState = animateFloatAsState(
        targetValue = if (isPressed) pressedPercent else restingPercent,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expressiveShapeMorph"
    )
    return remember(cornerPercentState) {
        object : Shape {
            override fun createOutline(
                size: Size,
                layoutDirection: LayoutDirection,
                density: Density
            ): Outline {
                val pct = cornerPercentState.value.coerceIn(0f, 50f)
                if (pct >= 50f) {
                    return CircleShape.createOutline(size, layoutDirection, density)
                }
                val radiusPx = size.minDimension * (pct / 100f)
                return Outline.Rounded(
                    RoundRect(
                        rect = size.toRect(),
                        cornerRadius = CornerRadius(radiusPx, radiusPx)
                    )
                )
            }
        }
    }
}

@Composable
fun KeypadButton(
    label: String,
    bgColor: Color,
    txtColor: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Medium,
    shape: Shape = CircleShape,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp,
    testTagOverride: String? = null,
    contentDescOverride: String? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val buttonAspectRatio = LocalButtonAspectRatio.current
    val vibrate = rememberVibrator()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val motionScheme = MaterialTheme.motionScheme

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "btnScale"
    )

    val animatedBg by animateColorAsState(
        targetValue = if (isPressed) bgColor.copy(alpha = 0.85f) else bgColor,
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "btnColorAnim"
    )

    val morphingShape = rememberExpressiveMorphShape(
        isPressed = isPressed,
        restingPercent = 50f,
        pressedPercent = 28f
    )
    val activeShape = if (shape == CircleShape) morphingShape else shape

    val sizingModifier = when {
        buttonAspectRatio > 0f -> modifier.aspectRatio(buttonAspectRatio)
        buttonAspectRatio == 0f -> modifier.fillMaxHeight()
        else -> modifier
    }

    val buttonContentDescription = contentDescOverride ?: when (label) {
        "AC" -> stringResource(R.string.desc_clear_all)
        "C" -> stringResource(R.string.desc_clear)
        "⌫" -> stringResource(R.string.desc_backspace)
        "=" -> stringResource(R.string.desc_equals)
        "+" -> stringResource(R.string.desc_plus)
        "-" -> stringResource(R.string.desc_minus)
        "×" -> stringResource(R.string.desc_multiply)
        "÷" -> stringResource(R.string.desc_divide)
        "^" -> stringResource(R.string.desc_power)
        "√" -> stringResource(R.string.desc_square_root)
        "π" -> stringResource(R.string.desc_pi)
        "%" -> stringResource(R.string.desc_percentage)
        "!" -> stringResource(R.string.desc_factorial)
        else -> label
    }

    Box(
        modifier = sizingModifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(activeShape)
            .background(animatedBg)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true)
            ) {
                val isHeavy = label == "=" || label == "AC" || label == "C"
                vibrate(isHeavy)
                onClick()
            }
            .semantics {
                contentDescription = buttonContentDescription
            }
            .testTag(testTagOverride ?: "btn_$label"),
        contentAlignment = Alignment.Center
    ) {
        if (iconContent != null) {
            iconContent()
        } else {
            val effectiveFontSize = remember(fontSize, buttonAspectRatio, label) {
                if (buttonAspectRatio > 1.3f) {
                    if (label.length >= 4) 11.sp
                    else if (label.length >= 3) 13.sp
                    else 16.sp
                } else {
                    if (label.length >= 4) 13.sp
                    else if (label.length >= 3) 16.sp
                    else fontSize
                }
            }

            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = effectiveFontSize,
                    color = txtColor,
                    fontWeight = fontWeight
                )
            )
        }
    }
}

@Composable
fun HistoryRow(
    item: HistoryEntry,
    onSelect: (String) -> Unit,
    onDelete: (Long) -> Unit,
    isDark: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val locale = resolveDisplayLocale(LocalConfiguration.current)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colorScheme.surfaceContainer)
            .clickable { onSelect(item.expression) }
            .padding(vertical = 12.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = ExpressionFormatter.formatForDisplay(item.expression, locale),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = colorScheme.onSurfaceVariant,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "= ${ExpressionFormatter.formatResultForDisplay(item.result, locale)}",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        IconButton(
            onClick = { onDelete(item.id) }
        ) {
            TrashIcon(
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.EvaluationWavyIndicator(
    isEvaluating: Boolean,
    indicatorColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = isEvaluating,
        enter = fadeIn(animationSpec = motionScheme.fastEffectsSpec()),
        exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()),
        modifier = modifier
    ) {
        LinearWavyProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .testTag("evaluation_progress_indicator"),
            color = indicatorColor,
            trackColor = trackColor
        )
    }
}

/**
 * Shared Google Calculator-style interactive expression display backed by Compose [TextFieldState].
 * Features:
 * - Suppressed system keyboard via [InterceptPlatformTextInput] & null [LocalTextInputService].
 * - Native long-press scrubbing bubble + Copy/Paste context menu.
 * - Instant handle & toolbar collapse when any calculator keypad key or far-edge tap occurs.
 * - Pixel-exact single-line typography auto-scaling via [TextMeasurer] and [DisplayTypographyScaler].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CalculatorExpressionDisplay(
    fieldValue: TextFieldValue,
    keypadEventCounter: Int,
    cursorDismissSignal: Int,
    isResultState: Boolean = false,
    isCursorVisible: Boolean = true,
    onDisplayTap: () -> Unit = {},
    activeLocale: Locale = Locale.getDefault(),
    onFieldValueChange: (TextFieldValue) -> Unit,
    onEdgeTapSnapCursor: (Int) -> Unit,
    previewResult: String,
    inputSizeTiers: FloatArray,
    previewSizeTiers: FloatArray,
    inputBaseStyle: TextStyle,
    previewBaseStyle: TextStyle,
    textColor: Color,
    placeholderColor: Color,
    previewColor: Color,
    cursorColor: Color,
    focusRequester: FocusRequester,
    onEditableAttachedChange: (Boolean) -> Unit = {},
    resultSizeTiers: FloatArray = inputSizeTiers,
    resultBaseStyle: TextStyle = inputBaseStyle,
    onDisplayFitConfigChanged: (Float, Float, TextPaint, TextPaint, Locale) -> Unit = { _, _, _, _, _ -> },
    onVerifyFittedWidths: (Float, Float, Locale, (String) -> Float, (String) -> Float) -> Unit = { _, _, _, _, _ -> },
    modifier: Modifier = Modifier,
    contentVerticalArrangement: Arrangement.Vertical = Arrangement.Bottom,
    spaceBetweenInputAndPreview: Dp = 8.dp
) {
    val textFieldState = remember {
        TextFieldState(
            initialText = fieldValue.text,
            initialSelection = fieldValue.selection
        )
    }
    val latestLocale by rememberUpdatedState(activeLocale)
    val latestOnDisplayTap by rememberUpdatedState(onDisplayTap)
    val latestOnEdgeTapSnapCursor by rememberUpdatedState(onEdgeTapSnapCursor)
    val latestOnDisplayFitConfigChanged by rememberUpdatedState(onDisplayFitConfigChanged)
    val latestOnVerifyFittedWidths by rememberUpdatedState(onVerifyFittedWidths)
    val outputTransformation = remember {
        ThousandsOutputTransformation(localeProvider = { latestLocale })
    }
    val pasteSanitizingInputTransformation = remember {
        InputTransformation {
            val raw = asCharSequence().toString()
            val sanitized = ExpressionFormatter.normalizeLocalizedInput(raw, latestLocale)
            if (sanitized != raw) {
                val cursorEnd = selection.end.coerceIn(0, raw.length)
                val sanitizedPrefixLen = ExpressionFormatter.normalizeLocalizedInput(
                    raw.substring(0, cursorEnd),
                    latestLocale
                ).length.coerceIn(0, sanitized.length)
                replace(0, length, sanitized)
                selection = TextRange(sanitizedPrefixLen)
            }
        }
    }
    val inputScrollState = rememberScrollState()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val textToolbar = LocalTextToolbar.current
    val viewConfig = LocalViewConfiguration.current

    var lastTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var isHandleLikelyVisible by remember { mutableStateOf(false) }
    var isEditableAttached by remember { mutableStateOf(false) }
    val latestOnEditableAttachedChange by rememberUpdatedState(onEditableAttachedChange)
    var suppressSyncFromField by remember { mutableStateOf(false) }
    val latestFieldValue by rememberUpdatedState(fieldValue)

    // Sync programmatic ViewModel edits into Compose TextFieldState cleanly
    LaunchedEffect(fieldValue) {
        val currentText = textFieldState.text.toString()
        val currentSel = textFieldState.selection
        if (currentText != fieldValue.text || currentSel != fieldValue.selection) {
            val textChanged = currentText != fieldValue.text
            suppressSyncFromField = true
            try {
                textFieldState.edit {
                    if (textChanged) {
                        replace(0, length, fieldValue.text)
                    }
                    selection = fieldValue.selection
                }
            } finally {
                suppressSyncFromField = false
            }
            if (textChanged) {
                isHandleLikelyVisible = false
            }
        }
    }

    // Propagate interactive taps, drags, and clipboard pastes back to CalculatorViewModel
    LaunchedEffect(textFieldState) {
        snapshotFlow {
            TextFieldValue(
                text = textFieldState.text.toString(),
                selection = textFieldState.selection
            )
        }
            .distinctUntilChanged()
            .collect { updated ->
                if (!suppressSyncFromField && updated != latestFieldValue) {
                    onFieldValueChange(updated)
                }
            }
    }

    // Dismiss floating cursor bubble & Copy/Paste toolbar immediately on any keypad key or edge tap
    var lastKeypadCount by remember { mutableIntStateOf(keypadEventCounter) }
    var lastDismissSignal by remember { mutableIntStateOf(cursorDismissSignal) }

    LaunchedEffect(keypadEventCounter, cursorDismissSignal) {
        val keypadPressed = keypadEventCounter != lastKeypadCount
        val edgeDismissRequested = cursorDismissSignal != lastDismissSignal
        lastKeypadCount = keypadEventCounter
        lastDismissSignal = cursorDismissSignal

        if (!keypadPressed && !edgeDismissRequested) return@LaunchedEffect

        if (textToolbar.status == TextToolbarStatus.Shown) {
            textToolbar.hide()
        }

        if (isResultState) {
            isHandleLikelyVisible = false
            focusManager.clearFocus(force = true)
        } else if (isHandleLikelyVisible || edgeDismissRequested) {
            isHandleLikelyVisible = false
            focusManager.clearFocus(force = true)
            withFrameNanos { }
            if (!isResultState && isEditableAttached) {
                focusRequester.requestFocus()
            }
        }
    }

    // SideEffect runs synchronously during every successful recomposition, before layout/draw.
    // When isResultState flips false the SelectionContainer's inner Text node is about to be
    // removed; hiding the toolbar HERE (not in a coroutine) ensures that the
    // AndroidTextContextMenuToolbarProvider's SnapshotStateObserver never tries to call
    // positionInRoot / calculateBoundsInRoot on the now-detached LayoutCoordinate, which would
    // throw "LayoutCoordinate operations are only valid when isAttached is true".
    val toolbarRef = textToolbar
    SideEffect {
        if (!isResultState && toolbarRef.status == TextToolbarStatus.Shown) {
            toolbarRef.hide()
        }
    }

    LaunchedEffect(isResultState) {
        // Belt-and-suspenders: also hide on the coroutine side for cases where the toolbar
        // appears mid-transition (e.g. result tap activates selection handle then operator fires).
        if (textToolbar.status == TextToolbarStatus.Shown) {
            textToolbar.hide()
        }
        if (!isResultState) {
            isHandleLikelyVisible = false
            focusManager.clearFocus(force = true)
        }
    }

    val formattedInput = remember(fieldValue.text, activeLocale) {
        if (fieldValue.text.isEmpty()) "0" else ExpressionFormatter.formatForDisplay(fieldValue.text, activeLocale)
    }
    val formattedPreview = remember(previewResult, activeLocale) {
        ExpressionFormatter.formatResultForDisplay(previewResult, activeLocale)
    }

    BoxWithConstraints(modifier = modifier) {
        val containerWidth = maxWidth
        val availableWidthPx = with(density) { (maxWidth - 8.dp).toPx() }.coerceAtLeast(1f)
        val availableResultWidthPx = with(density) { (maxWidth - 10.dp).toPx() }.coerceAtLeast(1f)
        val activeInputSizeTiers = if (isResultState) resultSizeTiers else inputSizeTiers
        val activeInputFitWidthPx = if (isResultState) availableResultWidthPx else availableWidthPx
        val activeInputBaseStyle = if (isResultState) resultBaseStyle else inputBaseStyle

        val minResultFontSp = resultSizeTiers.lastOrNull() ?: 18f
        val minPreviewFontSp = previewSizeTiers.lastOrNull() ?: 18f

        val resultMinStyle = remember(minResultFontSp, resultBaseStyle) {
            resultBaseStyle.copy(
                fontSize = minResultFontSp.sp,
                lineHeight = (minResultFontSp * 1.15f).sp,
                fontFamily = FontFamily.SansSerif,
                fontFeatureSettings = "tnum"
            )
        }
        val previewMinStyle = remember(minPreviewFontSp, previewBaseStyle) {
            previewBaseStyle.copy(
                fontSize = minPreviewFontSp.sp,
                lineHeight = (minPreviewFontSp * 1.2f).sp,
                fontFamily = FontFamily.SansSerif,
                fontFeatureSettings = "tnum"
            )
        }

        val densityPx = density.density
        val fontScale = density.fontScale
        val resultMinPaint = remember(minResultFontSp, densityPx, fontScale, resultBaseStyle) {
            val weightInt = resultBaseStyle.fontWeight?.weight ?: 400
            val sansTypeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(Typeface.SANS_SERIF, weightInt, false)
            } else if (weightInt >= 600) {
                Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            } else {
                Typeface.SANS_SERIF
            }
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = sansTypeface
                textSize = minResultFontSp * densityPx * fontScale
                fontFeatureSettings = "tnum"
                if (resultBaseStyle.letterSpacing.isSp) {
                    letterSpacing = resultBaseStyle.letterSpacing.value / minResultFontSp
                }
            }
        }
        val previewMinPaint = remember(minPreviewFontSp, densityPx, fontScale, previewBaseStyle) {
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.SANS_SERIF
                textSize = minPreviewFontSp * densityPx * fontScale
                fontFeatureSettings = "tnum"
                if (previewBaseStyle.letterSpacing.isSp) {
                    letterSpacing = previewBaseStyle.letterSpacing.value / minPreviewFontSp
                }
            }
        }

        LaunchedEffect(availableResultWidthPx, availableWidthPx, resultMinPaint, previewMinPaint, activeLocale) {
            latestOnDisplayFitConfigChanged(
                availableResultWidthPx,
                availableWidthPx,
                resultMinPaint,
                previewMinPaint,
                activeLocale
            )
        }

        LaunchedEffect(
            isResultState,
            formattedInput,
            formattedPreview,
            availableResultWidthPx,
            availableWidthPx,
            resultMinStyle,
            previewMinStyle,
            activeLocale
        ) {
            latestOnVerifyFittedWidths(
                availableResultWidthPx,
                availableWidthPx,
                activeLocale,
                { candidate ->
                    textMeasurer.measure(
                        text = AnnotatedString(candidate),
                        style = resultMinStyle,
                        maxLines = 1,
                        softWrap = false
                    ).size.width.toFloat()
                },
                { candidate ->
                    textMeasurer.measure(
                        text = AnnotatedString(candidate),
                        style = previewMinStyle,
                        maxLines = 1,
                        softWrap = false
                    ).size.width.toFloat()
                }
            )
        }

        val fittedInputFontSp = remember(formattedInput, activeInputFitWidthPx, activeInputBaseStyle, activeInputSizeTiers) {
            DisplayTypographyScaler.selectFittingFontSizeSp(
                tiersSp = activeInputSizeTiers,
                maxWidthPx = activeInputFitWidthPx
            ) { candidateSp ->
                textMeasurer.measure(
                    text = AnnotatedString(formattedInput),
                    style = activeInputBaseStyle.copy(
                        fontSize = candidateSp.sp,
                        lineHeight = (candidateSp * 1.15f).sp,
                        fontFamily = FontFamily.SansSerif,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    softWrap = false
                ).size.width.toFloat()
            }
        }

        val fittedPreviewFontSp = remember(formattedPreview, availableWidthPx, previewBaseStyle, previewSizeTiers) {
            if (formattedPreview.isEmpty()) {
                previewSizeTiers.firstOrNull() ?: 32f
            } else {
                DisplayTypographyScaler.selectFittingFontSizeSp(
                    tiersSp = previewSizeTiers,
                    maxWidthPx = availableWidthPx
                ) { candidateSp ->
                    textMeasurer.measure(
                        text = AnnotatedString(formattedPreview),
                        style = previewBaseStyle.copy(
                            fontSize = candidateSp.sp,
                            lineHeight = (candidateSp * 1.2f).sp,
                            fontFamily = FontFamily.SansSerif,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        softWrap = false
                    ).size.width.toFloat()
                }
            }
        }

        val dynamicInputStyle = remember(fittedInputFontSp, activeInputBaseStyle, textColor) {
            activeInputBaseStyle.copy(
                fontSize = fittedInputFontSp.sp,
                lineHeight = (fittedInputFontSp * 1.15f).sp,
                color = textColor,
                textAlign = TextAlign.End,
                fontFamily = FontFamily.SansSerif,
                fontFeatureSettings = "tnum"
            )
        }

        val dynamicPreviewStyle = remember(fittedPreviewFontSp, previewBaseStyle, previewColor) {
            previewBaseStyle.copy(
                fontSize = fittedPreviewFontSp.sp,
                lineHeight = (fittedPreviewFontSp * 1.2f).sp,
                color = previewColor,
                textAlign = TextAlign.End,
                fontFamily = FontFamily.SansSerif,
                fontFeatureSettings = "tnum"
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = contentVerticalArrangement,
            horizontalAlignment = Alignment.End
        ) {
            val edgeAndScrubObserver = Modifier.pointerInput(viewConfig, density) {
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent(PointerEventPass.Final)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: continue
                        val downTime = down.uptimeMillis
                        val downPos = down.position
                        var maxDistSq = 0f
                        var lastPos = downPos
                        var upTime = downTime

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastPos = change.position
                            val dx = lastPos.x - downPos.x
                            val dy = lastPos.y - downPos.y
                            val distSq = dx * dx + dy * dy
                            if (distSq > maxDistSq) maxDistSq = distSq
                            upTime = change.uptimeMillis
                            if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                                break
                            }
                        }

                        val elapsed = upTime - downTime
                        val slopSq = viewConfig.touchSlop * viewConfig.touchSlop
                        val isQuickTap = elapsed < viewConfig.longPressTimeoutMillis && maxDistSq <= slopSq

                        if (!isQuickTap) {
                            // User long-pressed or scrubbed: keep native teardrop bubble & toolbar active
                            isHandleLikelyVisible = true
                        } else {
                            latestOnDisplayTap()
                            val edgeZonePx = with(density) { 20.dp.toPx() }
                            val scrollOffset = inputScrollState.value.toFloat()
                            val layout = lastTextLayout
                            val visibleLeft = layout?.getLineLeft(0)?.minus(scrollOffset)
                            val visibleRight = layout?.getLineRight(0)?.minus(scrollOffset)
                            val edgeTarget = DisplayTypographyScaler.resolveEdgeTapCursorIndex(
                                tapX = lastPos.x,
                                fieldWidthPx = size.width.toFloat(),
                                edgeZonePx = edgeZonePx,
                                lineLeftPx = visibleLeft,
                                lineRightPx = visibleRight,
                                textLength = textFieldState.text.length
                            )
                            if (edgeTarget != null) {
                                latestOnEdgeTapSnapCursor(edgeTarget)
                            } else {
                                isHandleLikelyVisible = true
                            }
                        }
                    }
                }
            }

            val activeCursorBrush = remember(isCursorVisible, cursorColor) {
                SolidColor(if (isCursorVisible) cursorColor else Color.Transparent)
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                // Keep SelectionContainer permanently attached so Compose 1.9's internal
                // AndroidTextContextMenuToolbarProvider never queries a detached
                // LayoutCoordinate when transitioning out of read-only result state.
                SelectionContainer(
                    modifier = if (isResultState) {
                        Modifier.fillMaxWidth()
                    } else {
                        Modifier
                            .size(0.dp)
                            .align(Alignment.TopStart)
                    }
                ) {
                    if (isResultState) {
                        // Evaluated result is strictly read-only: no cursor on tap, while preserving system copy on long-press
                        val resultScrollState = rememberScrollState()
                        LaunchedEffect(formattedInput, fittedInputFontSp) {
                            resultScrollState.scrollTo(resultScrollState.maxValue)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(resultScrollState),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = formattedInput,
                                style = dynamicInputStyle,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .widthIn(min = containerWidth)
                                    .padding(end = 2.dp)
                                    .testTag("calculation_input")
                            )
                        }
                    }
                }

                if (!isResultState) {
                    DisposableEffect(Unit) {
                        onDispose {
                            isEditableAttached = false
                            latestOnEditableAttachedChange(false)
                        }
                    }
                    InterceptPlatformTextInput(
                        interceptor = { _, _ ->
                            awaitCancellation()
                        }
                    ) {
                        @Suppress("DEPRECATION")
                        CompositionLocalProvider(LocalTextInputService provides null) {
                            BasicTextField(
                                state = textFieldState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                scrollState = inputScrollState,
                                textStyle = dynamicInputStyle,
                                cursorBrush = activeCursorBrush,
                                inputTransformation = pasteSanitizingInputTransformation,
                                outputTransformation = outputTransformation,
                                onTextLayout = { getResult ->
                                    lastTextLayout = getResult()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .magnifier(sourceCenter = { Offset.Unspecified })
                                    .then(edgeAndScrubObserver)
                                    .onGloballyPositioned { coords ->
                                        val attached = coords.isAttached
                                        if (isEditableAttached != attached) {
                                            isEditableAttached = attached
                                            latestOnEditableAttachedChange(attached)
                                        }
                                    }
                                    .focusRequester(focusRequester)
                                    .then(
                                        if (fieldValue.text.isNotEmpty()) {
                                            Modifier.testTag("calculation_input")
                                        } else {
                                            Modifier
                                        }
                                    ),
                                decorator = TextFieldDecorator { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        if (fieldValue.text.isEmpty()) {
                                            Text(
                                                text = "0",
                                                style = dynamicInputStyle.copy(color = placeholderColor),
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier
                                                    .padding(end = 2.dp)
                                                    .testTag("calculation_input")
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                }
            }

            val previewScrollState = rememberScrollState()
            LaunchedEffect(formattedPreview) {
                if (formattedPreview.isNotEmpty()) {
                    previewScrollState.animateScrollTo(previewScrollState.maxValue)
                }
            }

            val previewMotionScheme = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = formattedPreview,
                transitionSpec = {
                    (fadeIn(animationSpec = previewMotionScheme.fastEffectsSpec()) +
                        slideInVertically(animationSpec = previewMotionScheme.fastSpatialSpec()) { it / 3 })
                        .togetherWith(
                            fadeOut(animationSpec = previewMotionScheme.fastEffectsSpec())
                        )
                },
                label = "calculationPreviewAnim"
            ) { previewText ->
                if (previewText.isNotEmpty()) {
                    Column {
                        Spacer(modifier = Modifier.height(spaceBetweenInputAndPreview))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(previewScrollState),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Text(
                                text = previewText,
                                style = dynamicPreviewStyle,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("calculation_preview")
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LandscapeCalculatorLayout(
    viewModel: CalculatorViewModel,
    inputFieldValue: TextFieldValue,
    result: String,
    isRadMode: Boolean,
    isInvMode: Boolean,
    isResultState: Boolean = false,
    isEvaluating: Boolean = false,
    isCursorVisible: Boolean,
    activeLocale: Locale,
    decimalSeparator: String,
    colors: CalculatorColors,
    focusRequester: FocusRequester,
    onEditableAttachedChange: (Boolean) -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val vibrate = rememberVibrator()
    val keypadEventCounter by viewModel.keypadEventCounter.collectAsState()
    val cursorDismissSignal by viewModel.cursorDismissSignal.collectAsState()
    val displayBgColor = colors.displayBg
    val keypadBgColor = colors.keypadBg
    val numberBtnBg = colors.numberBtnBg
    val numberBtnTxt = colors.numberBtnTxt
    val operatorBtnBg = colors.operatorBtnBg
    val operatorBtnTxt = colors.operatorBtnTxt
    val scientificBtnBg = colors.scientificBtnBg
    val scientificBtnTxt = colors.scientificBtnTxt
    val equalsBtnBg = colors.equalsBtnBg
    val equalsBtnTxt = colors.equalsBtnTxt
    val activeSciBg = colors.activeToggleBg
    val activeSciTxt = colors.activeToggleTxt
    val alertBg = colors.clearBtnBg
    val alertTxt = colors.clearBtnTxt

    var isLandScientificExpanded by rememberSaveable { mutableStateOf(true) }
    val sciWeight by animateFloatAsState(
        targetValue = if (isLandScientificExpanded) 3f else 0.0001f,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "sciWeight"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top ~28% Screen Height: Dedicated Slim Horizontal Display Panel with guaranteed headroom
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.28f),
            shape = MaterialTheme.shapes.large,
            color = displayBgColor
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left Side: Material 3 Expressive SplitButton grouping Scientific/Basic & RAD/DEG toggles
                    val landSciToggleDesc = stringResource(
                        if (isLandScientificExpanded) R.string.desc_collapse_scientific else R.string.desc_expand_scientific
                    )
                    val angleToggleDesc = stringResource(
                        if (isRadMode) R.string.menu_switch_degrees else R.string.menu_switch_radians
                    )
                    SplitButtonLayout(
                        leadingButton = {
                            SplitButtonDefaults.TonalLeadingButton(
                                onClick = {
                                    vibrate(false)
                                    isLandScientificExpanded = !isLandScientificExpanded
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isLandScientificExpanded) {
                                        colorScheme.secondaryContainer
                                    } else {
                                        colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (isLandScientificExpanded) {
                                        colorScheme.onSecondaryContainer
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .semantics { contentDescription = landSciToggleDesc }
                                    .testTag("land_scientific_toggle")
                            ) {
                                ChevronIcon(
                                    isExpanded = isLandScientificExpanded,
                                    color = if (isLandScientificExpanded) {
                                        colorScheme.onSecondaryContainer
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (isLandScientificExpanded) R.string.mode_scientific else R.string.mode_basic
                                    ),
                                    style = MaterialTheme.typography.labelMediumEmphasized
                                )
                            }
                        },
                        trailingButton = {
                            SplitButtonDefaults.TonalTrailingButton(
                                checked = isRadMode,
                                onCheckedChange = {
                                    vibrate(false)
                                    viewModel.toggleRadMode()
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isRadMode) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (isRadMode) {
                                        colorScheme.onPrimaryContainer
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .semantics { contentDescription = angleToggleDesc }
                                    .testTag("land_angle_mode_toggle")
                            ) {
                                Text(
                                    text = if (isRadMode) "RAD" else "DEG",
                                    style = MaterialTheme.typography.labelSmallEmphasized
                                )
                            }
                        }
                    )

                    // Right Side: Interactive Cursor Expression & Live Preview
                    CalculatorExpressionDisplay(
                        fieldValue = inputFieldValue,
                        keypadEventCounter = keypadEventCounter,
                        cursorDismissSignal = cursorDismissSignal,
                        isResultState = isResultState,
                        isCursorVisible = isCursorVisible,
                        activeLocale = activeLocale,
                        onFieldValueChange = { viewModel.onInputFieldValueChange(it) },
                        onEdgeTapSnapCursor = { targetIndex -> viewModel.moveCursorTo(targetIndex, dismissHandle = true) },
                        previewResult = result,
                        inputSizeTiers = DisplayTypographyScaler.LANDSCAPE_INPUT_SIZES_SP,
                        resultSizeTiers = DisplayTypographyScaler.LANDSCAPE_RESULT_SIZES_SP,
                        previewSizeTiers = DisplayTypographyScaler.LANDSCAPE_PREVIEW_SIZES_SP,
                        inputBaseStyle = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Normal,
                            fontFeatureSettings = "tnum"
                        ),
                        resultBaseStyle = MaterialTheme.typography.headlineLargeEmphasized.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        previewBaseStyle = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Normal,
                            fontFeatureSettings = "tnum"
                        ),
                        textColor = colors.displayText,
                        placeholderColor = colors.displayPlaceholder,
                        previewColor = colors.displayPreview.copy(alpha = 0.78f),
                        cursorColor = colors.cursor,
                        focusRequester = focusRequester,
                        onEditableAttachedChange = onEditableAttachedChange,
                        onDisplayFitConfigChanged = viewModel::updateDisplayFitConfig,
                        onVerifyFittedWidths = viewModel::ensureResultFitsWidth,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 12.dp, end = 4.dp),
                        contentVerticalArrangement = Arrangement.Center,
                        spaceBetweenInputAndPreview = 2.dp
                    )
                }

                EvaluationWavyIndicator(
                    isEvaluating = isEvaluating,
                    indicatorColor = colors.cursor,
                    trackColor = colors.displayBg,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                )
            }
        }

        // Bottom ~72% Screen Height: Keypad Container (4-Row Google Calculator Landscape Grid)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.72f),
            shape = RoundedCornerShape(16.dp),
            color = keypadBgColor
        ) {
            CompositionLocalProvider(LocalButtonAspectRatio provides -1f) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val btnShape = CircleShape
                    val sciFontSize = 13.sp
                    val numFontSize = 18.sp

                    // Left Side: 3 Columns Scientific Functions (Collapsible, 4 rows)
                    if (sciWeight > 0.05f) {
                        Column(
                            modifier = Modifier
                                .weight(sciWeight)
                                .fillMaxHeight()
                                .clipToBounds()
                                .graphicsLayer {
                                    alpha = (sciWeight / 3f).coerceIn(0f, 1f)
                                },
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Row 1: [√] [Deg/Rad] [Inv]
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                KeypadButton(
                                    label = "√",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("√") }

                                KeypadButton(
                                    label = if (isRadMode) "Rad" else "Deg",
                                    bgColor = if (isRadMode) activeSciBg else scientificBtnBg,
                                    txtColor = if (isRadMode) activeSciTxt else scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    fontWeight = FontWeight.Bold,
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.toggleRadMode() }

                                KeypadButton(
                                    label = "Inv",
                                    bgColor = if (isInvMode) activeSciBg else scientificBtnBg,
                                    txtColor = if (isInvMode) activeSciTxt else scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    fontWeight = FontWeight.Bold,
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.toggleInvMode() }
                            }

                            // Row 2: [π] [sin/sin⁻¹] [e]
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                KeypadButton(
                                    label = "π",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("π") }

                                KeypadButton(
                                    label = if (isInvMode) "sin⁻¹" else "sin",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = 12.sp
                                ) { viewModel.handleKeyPress("sin") }

                                KeypadButton(
                                    label = "e",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("e") }
                            }

                            // Row 3: [^] [cos/cos⁻¹] [ln]
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                KeypadButton(
                                    label = "^",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("^") }

                                KeypadButton(
                                    label = if (isInvMode) "cos⁻¹" else "cos",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = 12.sp
                                ) { viewModel.handleKeyPress("cos") }

                                KeypadButton(
                                    label = "ln",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("ln") }
                            }

                            // Row 4: [!] [tan/tan⁻¹] [log]
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                KeypadButton(
                                    label = "!",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("!") }

                                KeypadButton(
                                    label = if (isInvMode) "tan⁻¹" else "tan",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = 12.sp
                                ) { viewModel.handleKeyPress("tan") }

                                KeypadButton(
                                    label = "log",
                                    bgColor = scientificBtnBg,
                                    txtColor = scientificBtnTxt,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    shape = btnShape,
                                    fontSize = sciFontSize
                                ) { viewModel.handleKeyPress("log") }
                            }
                        }
                    }

                    // Right Side: 5 Columns Primary Numeric & Operator Keypad (4 rows)
                    Column(
                        modifier = Modifier
                            .weight(5f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Row 1: [7] [8] [9] [AC] [×]
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeypadButton(
                                label = "7",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("7") }

                            KeypadButton(
                                label = "8",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("8") }

                            KeypadButton(
                                label = "9",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("9") }

                            KeypadButton(
                                label = "AC",
                                bgColor = alertBg,
                                txtColor = alertTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Bold,
                                shape = btnShape,
                                fontSize = 15.sp
                            ) { viewModel.handleKeyPress("AC") }

                            KeypadButton(
                                label = "×",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("×") }
                        }

                        // Row 2: [4] [5] [6] [( )] [-]
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeypadButton(
                                label = "4",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("4") }

                            KeypadButton(
                                label = "5",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("5") }

                            KeypadButton(
                                label = "6",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("6") }

                            KeypadButton(
                                label = "( )",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = 14.sp
                            ) { viewModel.handleKeyPress("( )") }

                            KeypadButton(
                                label = "-",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("-") }
                        }

                        // Row 3: [1] [2] [3] [%] [+]
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeypadButton(
                                label = "1",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("1") }

                            KeypadButton(
                                label = "2",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("2") }

                            KeypadButton(
                                label = "3",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("3") }

                            KeypadButton(
                                label = "%",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                fontSize = 16.sp
                            ) { viewModel.handleKeyPress("%") }

                            KeypadButton(
                                label = "+",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("+") }
                        }

                        // Row 4: [0] [.] [⌫] [÷] [=]
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeypadButton(
                                label = "0",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Medium,
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("0") }

                            KeypadButton(
                                label = decimalSeparator,
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Bold,
                                shape = btnShape,
                                fontSize = numFontSize,
                                testTagOverride = "btn_."
                            ) { viewModel.handleKeyPress(decimalSeparator) }

                            KeypadButton(
                                label = "⌫",
                                bgColor = numberBtnBg,
                                txtColor = numberBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                testTagOverride = "btn_backspace",
                                contentDescOverride = stringResource(R.string.desc_backspace),
                                iconContent = { BackspaceIcon(color = numberBtnTxt) }
                            ) { viewModel.handleKeyPress("⌫") }

                            KeypadButton(
                                label = "÷",
                                bgColor = operatorBtnBg,
                                txtColor = operatorBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = btnShape,
                                fontSize = numFontSize
                            ) { viewModel.handleKeyPress("÷") }

                            KeypadButton(
                                label = "=",
                                bgColor = equalsBtnBg,
                                txtColor = equalsBtnTxt,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                fontWeight = FontWeight.Bold,
                                shape = btnShape,
                                fontSize = 22.sp
                            ) { viewModel.handleKeyPress("=") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DropMenuItemScreenshotBlock(
    isScreenshotBlocked: Boolean,
    onToggle: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = {
            Row(
                modifier = Modifier.wrapContentWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.menu_block_screenshots),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.wrapContentWidth()
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 36.dp)
                        .wrapContentWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isScreenshotBlocked) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(if (isScreenshotBlocked) R.string.status_on else R.string.status_off),
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.wrapContentWidth(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (isScreenshotBlocked) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        },
        onClick = onToggle,
        modifier = Modifier
            .wrapContentWidth()
            .testTag("menu_block_screenshots")
    )
}


