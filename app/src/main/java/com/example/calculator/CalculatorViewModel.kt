package com.example.calculator

import android.app.Application
import android.content.Context
import android.text.TextPaint
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppDatabase
import com.example.data.HistoryEntry
import com.example.data.HistoryRepository
import com.example.report.ReportManager
import com.example.report.ReportSubmitState
import com.example.report.UserReport
import `in`.pixelabs.calculator.math.creals.CR
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class CalculatorViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val PREF_KEY_BLOCK_SCREENSHOTS = "block_screenshots_v2"
        private const val LEGACY_PREF_KEY_BLOCK_SCREENSHOTS = "screenshot_blocked"

        // Multi-character atomic tokens (ordered longest-first for unambiguous matching)
        private val FUNCTION_TOKENS = listOf(
            "sin⁻¹(", "cos⁻¹(", "tan⁻¹(",
            "sin(", "cos(", "tan(",
            "log(", "ln(", "√("
        )

        private val POSTFIX_MULTIPLY_TRIGGERS = setOf('π', 'e', ')', '%', '!')

        private val FRESH_START_NON_DIGIT_KEYS = setOf(
            ".", "(", "( )", "π", "e", "sin", "cos", "tan", "ln", "log", "√"
        )

        private const val MAX_FULL_DISPLAY_INTEGER_DIGITS = 30L
        private const val HISTORY_PAGE_SIZE = 100
        private const val TINY_SCIENTIFIC_EXP = -9L
    }

    private val prefs = application.getSharedPreferences("calculator_settings", Context.MODE_PRIVATE)
    private val repository: HistoryRepository
    private val _isScreenshotBlocked = MutableStateFlow(
        prefs.getBoolean(PREF_KEY_BLOCK_SCREENSHOTS, false)
    )
    val isScreenshotBlocked: StateFlow<Boolean> = _isScreenshotBlocked.asStateFlow()

    fun toggleScreenshotBlock() {
        val newVal = !_isScreenshotBlocked.value
        _isScreenshotBlocked.value = newVal
        prefs.edit().putBoolean(PREF_KEY_BLOCK_SCREENSHOTS, newVal).apply()
    }

    internal var reportManager = ReportManager(application)

    private val _reportSubmitState = MutableStateFlow<ReportSubmitState>(ReportSubmitState.Idle)
    val reportSubmitState: StateFlow<ReportSubmitState> = _reportSubmitState.asStateFlow()

    private var reportJob: Job? = null

    fun submitReportToSheet(
        category: String,
        title: String,
        description: String,
        email: String,
        includeDiagnostics: Boolean
    ) {
        if (reportJob?.isActive == true) return
        reportJob = viewModelScope.launch {
            _reportSubmitState.value = ReportSubmitState.Submitting
            val report = UserReport(
                category = category,
                title = title,
                description = description,
                email = email,
                includeDiagnostics = includeDiagnostics,
                isRadMode = _isRadMode.value
            )
            val result = reportManager.submitReportToSheet(report)
            ensureActive()
            val app = getApplication<Application>()
            _reportSubmitState.value = if (result.isSuccess) {
                ReportSubmitState.Success(app.getString(R.string.feedback_submit_success))
            } else {
                ReportSubmitState.Error(
                    result.exceptionOrNull()?.localizedMessage ?: app.getString(R.string.feedback_submit_failed)
                )
            }
        }
    }

    fun resetReportSubmitState() {
        reportJob?.cancel()
        reportJob = null
        _reportSubmitState.value = ReportSubmitState.Idle
    }

    fun createEmailIntent(category: String, title: String, description: String, email: String, includeDiagnostics: Boolean): android.content.Intent {
        val report = UserReport(
            category = category,
            title = title,
            description = description,
            email = email,
            includeDiagnostics = includeDiagnostics,
            isRadMode = _isRadMode.value
        )
        return reportManager.createEmailIntent(report)
    }

    fun getFormattedReportText(category: String, title: String, description: String, email: String, includeDiagnostics: Boolean): String {
        val report = UserReport(
            category = category,
            title = title,
            description = description,
            email = email,
            includeDiagnostics = includeDiagnostics,
            isRadMode = _isRadMode.value
        )
        return reportManager.getFormattedReportText(report)
    }

    init {
        val database = AppDatabase.getDatabase(application)
        repository = HistoryRepository(database.historyDao())

        // Purge deprecated legacy preference key from previous versions so existing devices default to OFF
        if (prefs.contains(LEGACY_PREF_KEY_BLOCK_SCREENSHOTS)) {
            prefs.edit().remove(LEGACY_PREF_KEY_BLOCK_SCREENSHOTS).apply()
        }
    }

    private val historyLimit = MutableStateFlow(HISTORY_PAGE_SIZE)

    fun loadEarlierHistory(loaded: Int) {
        if (loaded == historyLimit.value) historyLimit.value += HISTORY_PAGE_SIZE
    }

    fun resetHistoryWindow() {
        historyLimit.value = HISTORY_PAGE_SIZE
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val historyState: StateFlow<List<HistoryEntry>> = historyLimit
        .flatMapLatest { repository.recentHistory(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _inputState = MutableStateFlow("")
    val inputState: StateFlow<String> = _inputState.asStateFlow()

    private val _inputFieldState = MutableStateFlow(TextFieldValue(""))
    val inputFieldState: StateFlow<TextFieldValue> = _inputFieldState.asStateFlow()

    private val _keypadEventCounter = MutableStateFlow(0)
    val keypadEventCounter: StateFlow<Int> = _keypadEventCounter.asStateFlow()

    private val _cursorDismissSignal = MutableStateFlow(0)
    val cursorDismissSignal: StateFlow<Int> = _cursorDismissSignal.asStateFlow()

    private val _isResultState = MutableStateFlow(false)
    val isResultState: StateFlow<Boolean> = _isResultState.asStateFlow()

    // Compatibility alias preserved for existing callers and tests
    val isEvaluated: StateFlow<Boolean>
        get() = isResultState

    private val _isCursorVisible = MutableStateFlow(true)
    val isCursorVisible: StateFlow<Boolean> = _isCursorVisible.asStateFlow()

    private val _resultState = MutableStateFlow("")
    val resultState: StateFlow<String> = _resultState.asStateFlow()

    private var equalsErrorVisible = false
    private val _errorResId = MutableStateFlow<Int?>(null)
    val errorResId: StateFlow<Int?> = _errorResId.asStateFlow()

    private val _isRadMode = MutableStateFlow(prefs.getBoolean("rad_mode", false))
    val isRadMode: StateFlow<Boolean> = _isRadMode.asStateFlow()

    private val _isInvMode = MutableStateFlow(false)
    val isInvMode: StateFlow<Boolean> = _isInvMode.asStateFlow()

    private val _isScientificExpanded = MutableStateFlow(false)
    val isScientificExpanded: StateFlow<Boolean> = _isScientificExpanded.asStateFlow()

    private data class DisplayFitSpec(
        val availableInputWidthPx: Float,
        val availablePreviewWidthPx: Float,
        val inputMinPaint: TextPaint,
        val previewMinPaint: TextPaint,
        val locale: Locale
    )

    private var displayFitSpec: DisplayFitSpec? = null
    private val _lastEvaluatedValue = MutableStateFlow<BigDecimal?>(null)
    private val _lastPreviewValue = MutableStateFlow<BigDecimal?>(null)
    private var lastExpression: String? = null
    private var lastAngleMode = false
    private var _lastPreviewCR: ConstructiveResult? = null
    private var pendingEqualsJob: Job? = null
    private val _isEvaluating = MutableStateFlow(false)
    val isEvaluating: StateFlow<Boolean> = _isEvaluating.asStateFlow()
    internal var evaluationDispatcher: CoroutineDispatcher = Dispatchers.Default

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme_mode", null) } ?: ThemeMode.SYSTEM
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private fun setResultPreview(text: String) {
        _errorResId.value = null
        _resultState.value = text
    }

    private fun resolveErrorResId(t: Throwable): Int {
        return when (t) {
            is CalculatorMathException -> when (t.errorType) {
                MathErrorType.DIVIDE_BY_ZERO -> R.string.error_divide_by_zero
                MathErrorType.UNDEFINED -> R.string.error_undefined
                MathErrorType.VALUE_TOO_LARGE -> R.string.error_value_too_large
                MathErrorType.FORMAT -> R.string.error_format
            }
            is CalculatorFormatException, is IllegalArgumentException -> R.string.error_format
            is ArithmeticException -> R.string.error_undefined
            else -> R.string.error_format
        }
    }

    private fun setErrorPreview(t: Throwable) {
        val resId = resolveErrorResId(t)
        _errorResId.value = resId
        _resultState.value = getApplication<Application>().getString(resId)
    }

    init {
        // Collect both input values and angle mode to provide live, reactive calculation previews
        // using lazy Constructive Real (CR) evaluation and non-blocking background dispatch when heavy.
        viewModelScope.launch {
            combine(_inputState, _isRadMode) { currentInput, isRad ->
                Pair(currentInput, isRad)
            }.collectLatest { (currentInput, isRad) ->
                // A queued or suspended preview must never replace an explicit answer or error.
                fun canPublish() = currentInput == _inputState.value && isRad == _isRadMode.value &&
                    !_isResultState.value && !_isEvaluating.value && !equalsErrorVisible
                if (!canPublish()) return@collectLatest
                if (currentInput.isEmpty()) {
                    _lastPreviewCR = null
                    _lastPreviewValue.value = null
                    setResultPreview("")
                    return@collectLatest
                }
                try {
                    // Support live preview for open parentheses, auto-balance for partial strings
                    var parseInput = currentInput
                    val openParens = parseInput.count { it == '(' }
                    val closeParens = parseInput.count { it == ')' }
                    if (openParens > closeParens) {
                        parseInput += ")".repeat(openParens - closeParens)
                    }

                    // Avoid showing a preview if the input string is just a single number or constant
                    val isSingleNumber = ExpressionParser.isSingleNumericLiteral(parseInput)
                    val isSingleConstant = parseInput == "π" || parseInput == "e" || parseInput == "E"
                    if (isSingleNumber || isSingleConstant) {
                        _lastPreviewCR = null
                        _lastPreviewValue.value = null
                        setResultPreview("")
                        return@collectLatest
                    }

                    val evalResult = evaluateExpressionForTarget(parseInput, isRad, isPreview = true)
                    if (!canPublish()) return@collectLatest
                    _lastPreviewCR = evalResult.crResult
                    _lastPreviewValue.value = evalResult.compactValue
                    setResultPreview(evalResult.formatted)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CR.AbortedException) {
                    ensureActive()
                } catch (e: Throwable) {
                    if (!canPublish()) return@collectLatest
                    _lastPreviewCR = null
                    _lastPreviewValue.value = null
                    if (e is ArithmeticException) {
                        setErrorPreview(e)
                    } else {
                        // Keep resultState empty for incomplete typed states
                        setResultPreview("")
                    }
                }
            }
        }
    }

    private data class EvaluatedDisplayBundle(
        val crResult: ConstructiveResult,
        val compactValue: BigDecimal,
        val formatted: String
    )

    private suspend fun evaluateExpressionForTarget(
        expr: String,
        isRad: Boolean,
        isPreview: Boolean
    ): EvaluatedDisplayBundle {
        return if (ExpressionParser.isHeavyExpression(expr)) {
            withContext(evaluationDispatcher) {
                runInterruptible {
                    evaluateSyncBundle(expr, isRad, isPreview)
                }
            }
        } else {
            evaluateSyncBundle(expr, isRad, isPreview)
        }
    }

    private fun evaluateSyncBundle(
        expr: String,
        isRad: Boolean,
        isPreview: Boolean
    ): EvaluatedDisplayBundle {
        val parser = ExpressionParser(isRad)
        val crResult = parser.evaluateCRResult(expr)
        val compactValue = crResult.toBigDecimal()
        val formatted = formatResultForTarget(compactValue, isPreview = isPreview)
        return EvaluatedDisplayBundle(crResult, compactValue, formatted)
    }

    private fun cancelPendingEquals() {
        pendingEqualsJob?.cancel()
        pendingEqualsJob = null
        _isEvaluating.value = false
    }

    private fun updateInputField(
        newText: String,
        newCursor: Int = newText.length,
        evaluated: Boolean = false
    ) {
        if (!evaluated) {
            cancelPendingEquals()
            lastExpression = null
            _lastEvaluatedValue.value = null
        }
        val clamped = newCursor.coerceIn(0, newText.length)
        val snappedCursor = snapCursorOutOfFunctionTokens(newText, clamped)
        _inputFieldState.value = TextFieldValue(
            text = newText,
            selection = TextRange(snappedCursor)
        )
        equalsErrorVisible = false
        _isResultState.value = evaluated
        _inputState.value = newText
        _isCursorVisible.value = !evaluated
    }

    /**
     * Prevents placing the cursor inside multi-character function tokens like "sin(" or "cos⁻¹(",
     * keeping function tokens atomic just like Google Calculator.
     */
    private fun snapCursorOutOfFunctionTokens(text: String, rawCursor: Int): Int {
        val cursor = rawCursor.coerceIn(0, text.length)
        var i = 0
        while (i < text.length) {
            val matched = FUNCTION_TOKENS.firstOrNull { token ->
                text.startsWith(token, startIndex = i)
            }
            if (matched != null) {
                val end = i + matched.length
                if (cursor in (i + 1) until end) {
                    return if (cursor - i < end - cursor) i else end
                }
                i = end
            } else {
                i++
            }
        }
        return cursor
    }

    /**
     * Handles interactive cursor movement, text selection, or physical keyboard input
     * from the Compose expression [androidx.compose.foundation.text.BasicTextField].
     */
    fun onInputFieldValueChange(newValue: TextFieldValue, canonical: Boolean = false) {
        val current = _inputFieldState.value
        if (newValue.text == current.text) {
            if (_isResultState.value) {
                return
            }
            val snappedStart = snapCursorOutOfFunctionTokens(newValue.text, newValue.selection.start)
            val snappedEnd = snapCursorOutOfFunctionTokens(newValue.text, newValue.selection.end)
            val updated = newValue.copy(selection = TextRange(snappedStart, snappedEnd))
            _inputFieldState.value = updated
            return
        }

        if (canonical) {
            updateInputField(newValue.text, newValue.selection.end)
            return
        }
        // Physical keyboard / paste edits: sanitize whitespace/invisible chars and normalize symbols
        val rawText = newValue.text
        val rawCursor = newValue.selection.end.coerceIn(0, rawText.length)
        val cleaned = ExpressionFormatter.normalizeLocalizedInput(rawText)
        val cursor = if (rawCursor == rawText.length) {
            cleaned.length
        } else {
            ExpressionFormatter.normalizeLocalizedInput(rawText.substring(0, rawCursor))
                .length
                .coerceIn(0, cleaned.length)
        }
        updateInputField(cleaned, cursor)
    }

    // Room stores canonical dot decimals. Only external input needs grouping removal.
    fun restoreHistory(entry: HistoryEntry) {
        entry.isRadMode?.let(::setRadMode)
        updateInputField(ExpressionFormatter.sanitizeInputText(entry.expression))
        _cursorDismissSignal.value += 1
    }

    fun setInput(expression: String) {
        val cleaned = ExpressionFormatter.normalizeLocalizedInput(expression)
        updateInputField(cleaned, cleaned.length)
        _cursorDismissSignal.value += 1
    }

    /**
     * Finalized result displays are read-only; casual taps do not re-enable a blinking cursor.
     */
    fun onDisplayTapped() {
        // Read-only result state intentionally ignores casual taps.
    }

    /**
     * Moves the cursor explicitly (e.g. far-left / far-right edge tap snapping)
     * and optionally requests dismissal of any active teardrop drag handle.
     */
    fun moveCursorTo(rawIndex: Int, dismissHandle: Boolean = true) {
        if (_isResultState.value) {
            return
        }
        val current = _inputFieldState.value
        val clamped = rawIndex.coerceIn(0, current.text.length)
        val snapped = snapCursorOutOfFunctionTokens(current.text, clamped)
        if (current.selection != TextRange(snapped)) {
            _inputFieldState.value = current.copy(selection = TextRange(snapped))
        }
        if (current.text.isNotEmpty()) {
            _isCursorVisible.value = true
        }
        if (dismissHandle) {
            _cursorDismissSignal.value += 1
        }
    }

    fun toggleScientific() {
        _isScientificExpanded.value = !_isScientificExpanded.value
    }

    fun setScientificExpanded(expanded: Boolean) {
        _isScientificExpanded.value = expanded
    }

    fun toggleRadMode() {
        _keypadEventCounter.value += 1
        setRadMode(!_isRadMode.value)
    }

    fun setRadMode(isRad: Boolean) {
        if (isRad == _isRadMode.value) return
        cancelPendingEquals()
        equalsErrorVisible = false
        _isRadMode.value = isRad
        prefs.edit().putBoolean("rad_mode", isRad).apply()
    }

    fun toggleInvMode() {
        _keypadEventCounter.value += 1
        _isInvMode.value = !_isInvMode.value
    }

    fun toggleThemeMode() {
        val next = when (_themeMode.value) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    fun handleKeyPress(rawKey: String) {
        val decimalSepStr = ExpressionFormatter.localeSeparators().first.toString()
        val key = if (rawKey == decimalSepStr || rawKey == ",") "." else rawKey
        _keypadEventCounter.value += 1
        val field = _inputFieldState.value
        val current = field.text
        val selStart = min(field.selection.start, field.selection.end).coerceIn(0, current.length)
        val selEnd = max(field.selection.start, field.selection.end).coerceIn(0, current.length)
        val hasSelection = selStart != selEnd
        val isInResultState = _isResultState.value

        when (key) {
            "AC" -> {
                cancelPendingEquals()
                _lastPreviewCR = null
                _lastPreviewValue.value = null
                updateInputField("", 0)
                setResultPreview("")
                return
            }
            "⌫" -> {
                if (isInResultState) {
                    return
                }
                if (hasSelection) {
                    val newText = current.removeRange(selStart, selEnd)
                    updateInputField(newText, selStart)
                    return
                }
                if (selStart == 0) {
                    _isResultState.value = false
                    _isCursorVisible.value = true
                    return
                }

                val before = current.substring(0, selStart)
                val after = current.substring(selStart)

                // Slick multichar deletion for scientific functions left of cursor
                for (f in FUNCTION_TOKENS) {
                    if (before.endsWith(f)) {
                        val trimmedBefore = before.substring(0, before.length - f.length)
                        updateInputField(trimmedBefore + after, trimmedBefore.length)
                        return
                    }
                }
                val trimmedBefore = before.substring(0, before.length - 1)
                updateInputField(trimmedBefore + after, trimmedBefore.length)
                return
            }
            "=" -> {
                if (current.isEmpty() || isInResultState) return

                var evalInput = current
                val openCount = evalInput.count { it == '(' }
                val closeCount = evalInput.count { it == ')' }
                if (openCount > closeCount) {
                    evalInput += ")".repeat(openCount - closeCount)
                }

                cancelPendingEquals()
                val radMode = _isRadMode.value

                if (ExpressionParser.isHeavyExpression(evalInput)) {
                    _isEvaluating.value = true
                    lateinit var launchedJob: Job
                    launchedJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val bundle = withContext(evaluationDispatcher) {
                                runInterruptible {
                                    evaluateSyncBundle(evalInput, radMode, isPreview = false)
                                }
                            }
                            applyEqualsSuccess(current, evalInput, bundle)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: CR.AbortedException) {
                            ensureActive()
                        } catch (e: Throwable) {
                            applyEqualsFailure(e)
                        } finally {
                            if (pendingEqualsJob === launchedJob) {
                                pendingEqualsJob = null
                                _isEvaluating.value = false
                            }
                        }
                    }
                    pendingEqualsJob = launchedJob
                    launchedJob.start()
                    return
                }

                try {
                    val bundle = evaluateSyncBundle(evalInput, radMode, isPreview = false)
                    applyEqualsSuccess(current, evalInput, bundle)
                } catch (e: Throwable) {
                    applyEqualsFailure(e)
                }
                return
            }
        }

        // After evaluation (with no active selection), digits, decimals, constants, and prefix
        // functions start a fresh calculation; operators keep the evaluated result as operand 1.
        val shouldStartFresh = isInResultState &&
            !hasSelection &&
            (current == "Error" || isFreshStartKey(key))
        val before = when {
            shouldStartFresh -> ""
            isInResultState && !hasSelection && key in setOf("+", "-", "×", "÷", "^", "%", "!") ->
                continuationOperand(current)
            else -> current.substring(0, selStart)
        }
        val after = if (shouldStartFresh) "" else current.substring(selEnd)
        val lastBefore = before.lastOrNull()

        when (key) {
            "(" -> {
                val insert = if (lastBefore != null && lastBefore in POSTFIX_MULTIPLY_TRIGGERS) "×(" else "("
                updateInputField(before + insert + after, before.length + insert.length)
            }
            ")" -> {
                val openCount = before.count { it == '(' }
                val closeCount = before.count { it == ')' }
                if (openCount > closeCount && before.isNotEmpty() && !isOperator(lastBefore!!) && lastBefore != '(') {
                    updateInputField("$before)$after", before.length + 1)
                } else if (hasSelection) {
                    updateInputField(before + after, before.length)
                }
            }
            "( )" -> {
                val openCount = before.count { it == '(' }
                val closeCount = before.count { it == ')' }
                if (openCount > closeCount && lastBefore != null && lastBefore != '(' && !isOperator(lastBefore)) {
                    updateInputField("$before)$after", before.length + 1)
                } else {
                    val insert = if (lastBefore != null && lastBefore in POSTFIX_MULTIPLY_TRIGGERS) "×(" else "("
                    updateInputField(before + insert + after, before.length + insert.length)
                }
            }
            "+", "-", "×", "÷", "^" -> {
                if (before.isEmpty()) {
                    if (key == "-" && !after.startsWith("-")) {
                        updateInputField("-$after", 1)
                    } else if (hasSelection || shouldStartFresh) {
                        updateInputField(after, 0)
                    }
                    return
                }

                // Allow unary minus following multiply, divide, power, or open parenthesis
                if (key == "-" && (lastBefore == '×' || lastBefore == '÷' || lastBefore == '^' || lastBefore == '(')) {
                    updateInputField(before + key + after, before.length + 1)
                    return
                }

                if (lastBefore != null && isOperator(lastBefore)) {
                    val newBefore = if (before.length >= 2 && isOperator(before[before.length - 2])) {
                        before.substring(0, before.length - 2) + key
                    } else {
                        before.substring(0, before.length - 1) + key
                    }
                    updateInputField(newBefore + after, newBefore.length)
                } else if (lastBefore != '(') {
                    updateInputField(before + key + after, before.length + 1)
                } else if (hasSelection) {
                    updateInputField(before + after, before.length)
                }
            }
            "%" -> {
                if (lastBefore != null && (lastBefore.isDigit() || lastBefore == ')' || lastBefore == 'π' || lastBefore == 'e' || lastBefore == '!')) {
                    updateInputField("$before%$after", before.length + 1)
                } else if (hasSelection) {
                    updateInputField(before + after, before.length)
                }
            }
            "!" -> {
                if (lastBefore != null && (lastBefore.isDigit() || lastBefore == ')' || lastBefore == 'π' || lastBefore == 'e')) {
                    updateInputField("$before!$after", before.length + 1)
                } else if (hasSelection) {
                    updateInputField(before + after, before.length)
                }
            }
            "π", "e" -> {
                insertWithImplicitMultiply(before, after, key)
            }
            "sin", "cos", "tan", "ln", "log", "√" -> {
                val finalFunc = when (key) {
                    "sin" -> if (_isInvMode.value) "sin⁻¹(" else "sin("
                    "cos" -> if (_isInvMode.value) "cos⁻¹(" else "cos("
                    "tan" -> if (_isInvMode.value) "tan⁻¹(" else "tan("
                    "ln" -> "ln("
                    "log" -> "log("
                    "√" -> "√("
                    else -> key
                }
                insertWithImplicitMultiply(before, after, finalFunc)
            }
            "." -> {
                if (lastBefore in POSTFIX_MULTIPLY_TRIGGERS) {
                    val insert = "×0."
                    updateInputField(before + insert + after, before.length + insert.length)
                    return
                }

                if (numberTokenAtCursorHasDecimal(before, after)) {
                    if (hasSelection) {
                        updateInputField(before + after, before.length)
                    }
                    return
                }

                val insert = if (before.isEmpty() || !before.last().isDigit()) "0." else "."
                updateInputField(before + insert + after, before.length + insert.length)
            }
            else -> { // Standard digit input 0-9
                val insert = if (lastBefore != null && lastBefore in POSTFIX_MULTIPLY_TRIGGERS) {
                    "×$key"
                } else {
                    key
                }
                updateInputField(before + insert + after, before.length + insert.length)
            }
        }
    }

    // Keep the operand visible and replayable in history. A rounded display is
    // never substituted for the original expression. Parentheses also preserve
    // the sign of a negative result when applying powers or postfix operators.
    private fun continuationOperand(display: String): String {
        val value = _lastEvaluatedValue.value ?: return display
        val source = lastExpression ?: return display
        val changedMode = lastAngleMode != _isRadMode.value && source.hasAngleFunction()
        val operand = when {
            changedMode -> value.stripTrailingZeros().toString().lowercase(Locale.ROOT)
            display.toBigDecimalOrNull()?.compareTo(value) != 0 ||
                value.stripTrailingZeros().precision() >= ExpressionParser.CR_ROUND_MC.precision ||
                ('e' in display && !ExpressionParser.isSingleNumericLiteral(source)) -> return "($source)"
            else -> display
        }
        return if (operand.startsWith("-")) "($operand)" else operand
    }

    private fun String.hasAngleFunction() = contains("sin") || contains("cos") || contains("tan")

    private fun insertWithImplicitMultiply(before: String, after: String, token: String) {
        val lastBefore = before.lastOrNull()
        val insert = if (lastBefore != null && (lastBefore.isDigit() || lastBefore in POSTFIX_MULTIPLY_TRIGGERS)) {
            "×$token"
        } else {
            token
        }
        updateInputField(before + insert + after, before.length + insert.length)
    }

    private fun numberTokenAtCursorHasDecimal(before: String, after: String): Boolean {
        for (i in before.length - 1 downTo 0) {
            val ch = before[i]
            if (ch == '.') return true
            if (!ch.isDigit()) break
        }
        for (i in after.indices) {
            val ch = after[i]
            if (ch == '.') return true
            if (!ch.isDigit()) break
        }
        return false
    }

    private fun isFreshStartKey(key: String): Boolean {
        if (key.length == 1 && key[0].isDigit()) return true
        return key in FRESH_START_NON_DIGIT_KEYS
    }

    private fun applyEqualsSuccess(
        originalInput: String,
        evalInput: String,
        bundle: EvaluatedDisplayBundle
    ) {
        val rawResult = bundle.compactValue
        val formattedResult = bundle.formatted

        val isTrivial = originalInput == formattedResult ||
            (!originalInput.contains('e', ignoreCase = true) &&
                ExpressionParser.isSingleNumericLiteral(originalInput))
        if (!isTrivial) {
            val mode = _isRadMode.value.takeIf { evalInput.hasAngleFunction() }
            viewModelScope.launch {
                try {
                    repository.insert(
                        HistoryEntry(
                            expression = evalInput,
                            result = formattedResult,
                            isRadMode = mode
                        )
                    )
                } catch (t: Throwable) {
                    t.printStackTrace()
                }
            }
        }

        lastExpression = evalInput
        lastAngleMode = _isRadMode.value
        _lastEvaluatedValue.value = rawResult
        _lastPreviewCR = null
        _lastPreviewValue.value = null
        updateInputField(formattedResult, formattedResult.length, evaluated = true)
        setResultPreview("")
    }

    private fun applyEqualsFailure(e: Throwable) {
        equalsErrorVisible = true
        _lastPreviewCR = null
        _lastPreviewValue.value = null
        lastExpression = null
        _lastEvaluatedValue.value = null
        _isResultState.value = false
        _isCursorVisible.value = true
        setErrorPreview(e)
    }

    private fun isOperator(char: Char): Boolean {
        return char == '+' || char == '-' || char == '×' || char == '÷' || char == '^'
    }

    fun clearHistory() {
        viewModelScope.launch {
            try {
                repository.clearAll()
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            try {
                repository.deleteById(id)
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }
    }

    /**
     * Updates active width/font measurement constraints from the display UI and re-fits
     * any displayed result or live preview cleanly when screen size, orientation, or font scale changes.
     */
    fun updateDisplayFitConfig(
        availableInputWidthPx: Float,
        availablePreviewWidthPx: Float,
        inputMinPaint: TextPaint,
        previewMinPaint: TextPaint,
        locale: Locale = Locale.getDefault()
    ) {
        val current = displayFitSpec
        if (current != null &&
            current.availableInputWidthPx == availableInputWidthPx &&
            current.availablePreviewWidthPx == availablePreviewWidthPx &&
            current.inputMinPaint.textSize == inputMinPaint.textSize &&
            current.previewMinPaint.textSize == previewMinPaint.textSize &&
            current.inputMinPaint.letterSpacing == inputMinPaint.letterSpacing &&
            current.previewMinPaint.letterSpacing == previewMinPaint.letterSpacing &&
            current.locale == locale
        ) {
            return
        }

        displayFitSpec = DisplayFitSpec(
            availableInputWidthPx = availableInputWidthPx,
            availablePreviewWidthPx = availablePreviewWidthPx,
            inputMinPaint = TextPaint(inputMinPaint),
            previewMinPaint = TextPaint(previewMinPaint),
            locale = locale
        )

        val previewVal = _lastPreviewValue.value
        if (previewVal != null && _errorResId.value == null) {
            val fittedPreview = formatResultForTarget(previewVal, isPreview = true)
            if (fittedPreview != _resultState.value) {
                _resultState.value = fittedPreview
            }
        }

        val evalVal = _lastEvaluatedValue.value
        if (_isResultState.value && evalVal != null) {
            val fittedEval = formatResultForTarget(evalVal, isPreview = false)
            if (fittedEval != _inputFieldState.value.text) {
                updateInputField(fittedEval, fittedEval.length, evaluated = true)
            }
        }
    }

    /**
     * Performs synchronous subpixel verification using UI TextMeasurer lambdas without retaining
     * any UI/Compose references inside the ViewModel.
     */
    fun ensureResultFitsWidth(
        availableInputWidthPx: Float,
        availablePreviewWidthPx: Float,
        locale: Locale,
        measureInputWidthPx: (String) -> Float,
        measurePreviewWidthPx: (String) -> Float
    ) {
        val evalVal = _lastEvaluatedValue.value
        if (_isResultState.value && evalVal != null && availableInputWidthPx > 0f) {
            val fittedEval = formatResultWithMeasurer(
                value = evalVal,
                availableWidthPx = availableInputWidthPx,
                locale = locale,
                measureDisplayWidthPx = measureInputWidthPx
            )
            if (fittedEval != _inputFieldState.value.text) {
                updateInputField(fittedEval, fittedEval.length, evaluated = true)
            }
        }

        val previewVal = _lastPreviewValue.value
        if (previewVal != null && _errorResId.value == null && availablePreviewWidthPx > 0f) {
            val fittedPreview = formatResultWithMeasurer(
                value = previewVal,
                availableWidthPx = availablePreviewWidthPx,
                locale = locale,
                measureDisplayWidthPx = measurePreviewWidthPx
            )
            if (fittedPreview != _resultState.value) {
                _resultState.value = fittedPreview
            }
        }
    }

    private fun formatResultForTarget(value: BigDecimal, isPreview: Boolean): String {
        val spec = displayFitSpec ?: return formatResult(value)
        val widthPx = if (isPreview) spec.availablePreviewWidthPx else spec.availableInputWidthPx
        val paint = if (isPreview) spec.previewMinPaint else spec.inputMinPaint
        if (widthPx <= 0f) return formatResult(value)
        return formatResultWithMeasurer(
            value = value,
            availableWidthPx = widthPx,
            locale = spec.locale,
            measureDisplayWidthPx = { formattedDisplay -> paint.measureText(formattedDisplay) }
        )
    }

    private fun formatResultWithMeasurer(
        value: BigDecimal,
        availableWidthPx: Float,
        locale: Locale,
        measureDisplayWidthPx: (String) -> Float
    ): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        val clean = value.stripTrailingZeros()
        val sciExp = clean.precision().toLong() - clean.scale().toLong() - 1L
        val plainCandidate = formatResult(clean)
        return DisplayTypographyScaler.fitCanonicalResultToWidth(
            value = clean,
            plainCanonical = plainCandidate,
            availableWidthPx = availableWidthPx,
            locale = locale,
            scientificProvider = { sigFigs -> formatScientificBigDecimal(clean, sigFigs) },
            measureDisplayWidthPx = measureDisplayWidthPx
        )
    }

    /**
     * Formats arbitrary-precision calculation results:
     * - Full expanded decimal/integer output when the integer part fits within 30 digits
     *   and magnitude is at least 1e-9 (e.g. 254.46^9 * 2 -> full digits).
     * - Clean scientific notation with dynamic mantissa scaling when integers exceed 30 digits
     *   (e.g., 9999! -> 2.846259681e35655) or for tiny non-zero numbers (< 1e-9).
     */
    fun formatResult(value: BigDecimal): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"

        val clean = value.stripTrailingZeros()
        val sciExp = clean.precision().toLong() - clean.scale().toLong() - 1L

        if (sciExp >= MAX_FULL_DISPLAY_INTEGER_DIGITS || sciExp < TINY_SCIENTIFIC_EXP) {
            return formatScientificBigDecimal(clean, sciExp)
        }

        val displayRounded = clean.round(MathContext.DECIMAL128).stripTrailingZeros()
        if (displayRounded.compareTo(BigDecimal.ZERO) == 0) return "0"

        val postExp = displayRounded.precision().toLong() - displayRounded.scale().toLong() - 1L
        if (postExp >= MAX_FULL_DISPLAY_INTEGER_DIGITS || postExp < TINY_SCIENTIFIC_EXP) {
            return formatScientificBigDecimal(displayRounded, postExp)
        }
        return displayRounded.toPlainString()
    }

    private fun formatScientificBigDecimal(
        clean: BigDecimal,
        sciExp: Long,
        maxSigFigs: Int? = null
    ): String {
        val absExp = abs(sciExp)
        val defaultSigFigs = when {
            absExp >= 100_000L -> 8
            absExp >= 1_000L -> 10
            else -> 12
        }
        val sigFigs = maxSigFigs?.coerceIn(2, defaultSigFigs) ?: defaultSigFigs
        val rounded = clean.round(MathContext(sigFigs, RoundingMode.HALF_UP)).stripTrailingZeros()
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"

        val finalExp = rounded.precision().toLong() - rounded.scale().toLong() - 1L
        val digits = rounded.unscaledValue().abs().toString()
        val sign = if (rounded.signum() < 0) "-" else ""
        val mantissa = if (digits.length == 1) {
            digits
        } else {
            val frac = digits.substring(1).trimEnd('0')
            if (frac.isEmpty()) digits.substring(0, 1) else "${digits[0]}.$frac"
        }
        return "$sign${mantissa}e$finalExp"
    }

    private fun formatScientificBigDecimal(clean: BigDecimal, maxSigFigs: Int): String {
        val sciExp = clean.precision().toLong() - clean.scale().toLong() - 1L
        return formatScientificBigDecimal(clean, sciExp, maxSigFigs)
    }

    /**
     * Backwards-compatible Double formatter delegating to arbitrary-precision display formatting
     * after trimming IEEE-754 binary noise at 12 significant digits.
     */
    fun formatResult(value: Double): String {
        if (value.isNaN()) return getApplication<Application>().getString(R.string.error_undefined)
        if (value.isInfinite()) return getApplication<Application>().getString(R.string.error_value_too_large)
        if (abs(value) < 1e-15) return "0"
        return formatResult(BigDecimal(value, MathContext(12, RoundingMode.HALF_UP)))
    }
}

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}
