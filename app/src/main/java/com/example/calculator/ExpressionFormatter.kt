package com.example.calculator

import android.text.TextPaint
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.AnnotatedString
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Formats arithmetic expressions with locale-aware grouping and decimal separators on the
 * presentation layer (e.g. "1000×1000" -> "1,000×1,000" in en-US, "2.5+2.5" -> "2,5+2,5" in fr-FR)
 * while keeping the underlying raw string canonical with '.' for [ExpressionParser] and Room DB.
 */
object ExpressionFormatter {

    private val NUMBER_TOKEN = Regex("""[0-9.,\u00a0\u202f]+""")
    private val AMBIGUOUS_NUMBER = Regex("""[1-9][0-9]{0,2}[.,][0-9]{3}""")
    private val FUNCTION_NAME_CASE_REGEX = Regex(
        """(asin|acos|atan|sqrt|sin|cos|tan|log|ln)\(""",
        RegexOption.IGNORE_CASE
    )
    private val INVISIBLE_CLIPBOARD_CHARS = setOf(
        '\u200B', // Zero-width space
        '\u200C', // Zero-width non-joiner
        '\u200D', // Zero-width joiner
        '\uFEFF', // BOM / Zero-width no-break space
        '\u2060', // Word joiner
        '\u200E', // Left-to-right mark
        '\u200F', // Right-to-left mark
        '\u00AD'  // Soft hyphen
    )

    data class FormattedMapping(
        val formattedText: String,
        val origToTrans: IntArray,
        val transToOrig: IntArray
    )

    fun localeSeparators(locale: Locale = Locale.getDefault()): Pair<Char, Char> {
        val symbols = DecimalFormatSymbols.getInstance(locale)
        return symbols.decimalSeparator to symbols.groupingSeparator
    }

    /**
     * Strips whitespace and invisible clipboard characters while preserving spaces between digits
     * for grouping validation. Normalizes Unicode dashes and math operators.
     */
    fun sanitizeInputText(raw: String, useDisplayOperators: Boolean = true): String {
        if (raw.isEmpty()) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i++]
            if (ch == ' ' || ch == '\u00a0' || ch == '\u202f') {
                val start = i - 1
                while (i < raw.length && raw[i] in " \u00a0\u202f") i++
                if (raw.getOrNull(start - 1)?.isDigit() == true && raw.getOrNull(i)?.isDigit() == true) {
                    // Preserve even repeated separators. Empty grouping segments are invalid.
                    repeat(i - start) { out.append('\u202f') }
                }
                continue
            }
            if (ch.isWhitespace() || ch in INVISIBLE_CLIPBOARD_CHARS) continue
            val normalizedChar = when (ch) {
                '−', '–', '—', '﹣', '－' -> '-'
                '*', '⋅', '∙', '✕', '✖' -> if (useDisplayOperators) '×' else '*'
                '/', '∕', '⁄' -> if (useDisplayOperators) '÷' else '/'
                '×' -> if (useDisplayOperators) '×' else '*'
                '÷' -> if (useDisplayOperators) '÷' else '/'
                else -> if (ch.isDigit()) '0' + ch.digitToInt() else ch
            }
            out.append(normalizedChar)
        }
        val compact = out.toString()
        return FUNCTION_NAME_CASE_REGEX.replace(compact) { match ->
            match.value.lowercase(Locale.ROOT)
        }
    }

    /**
     * Normalizes localized clipboard/keyboard input into canonical arithmetic syntax using '.'
     * as the decimal separator and strips whitespace, invisible characters, and locale grouping safely.
     */
    fun normalizeLocalizedInput(raw: String, locale: Locale = Locale.getDefault()): String {
        val (decimal, grouping) = localeSeparators(locale)
        val text = sanitizeInputText(raw)
        return normalizeNumbers(text, decimal, grouping)
    }

    private fun normalizeNumbers(
        text: String,
        decimal: Char,
        grouping: Char,
        canonical: Boolean = false
    ): String {
        val numberToken = if (decimal in ".," && grouping in ".,\u00a0\u202f") {
            NUMBER_TOKEN
        } else {
            Regex("[0-9.,\u00a0\u202f${Regex.escape(decimal.toString())}${Regex.escape(grouping.toString())}]+")
        }
        return numberToken.replace(text) { match ->
            val token = match.value
            if ((canonical && ',' !in token) || isScientificExponentStart(text, match.range.first)) {
                return@replace token
            }
            val marks = token.filterNot { it in '0'..'9' }
            if (marks.isEmpty()) return@replace token
            val last = token.lastIndexOf(marks.last())
            val separator = marks.last()
            val exponent = text.getOrNull(match.range.last + 1)?.lowercaseChar() == 'e'
            if (marks.any { it != separator }) {
                // A mixed token has one decimal mark, after all the grouping marks.
                val integer = token.substring(0, last)
                val group = marks.first()
                if ((separator == decimal || separator in ".,") && separator !in integer &&
                    isGroupedInteger(integer, group)
                ) {
                    return@replace integer.replace(group.toString(), "") + "." + token.substring(last + 1)
                }
                // Keep invalid punctuation visible so the parser reports a format error.
                return@replace token
            }
            val localGroup = separator == grouping || separator in "\u00a0\u202f"
            if ((marks.length > 1 || (localGroup && !exponent)) &&
                isGroupedInteger(token, separator)
            ) {
                token.replace(separator.toString(), "")
            } else if (separator == decimal || separator in ".,") {
                token.replace(separator, '.')
            } else {
                token
            }
        }
    }

    private fun isGroupedInteger(integer: String, separator: Char): Boolean {
        val groups = integer.split(separator)
        if (groups.size < 2 || groups.first().length !in 1..3 ||
            groups.first().first() == '0' || groups.last().length != 3 ||
            groups.any { group -> group.isEmpty() || group.any { it !in '0'..'9' } }
        ) return false
        val inner = groups.subList(1, groups.lastIndex)
        return inner.all { it.length == 3 } ||
            (groups.first().length <= 2 && inner.all { it.length == 2 })
    }

    fun ambiguousPaste(text: String): String? = NUMBER_TOKEN.findAll(text)
        .firstOrNull { AMBIGUOUS_NUMBER.matches(it.value) &&
            text.getOrNull(it.range.last + 1)?.lowercaseChar() != 'e' }?.value

    fun normalizeForEvaluation(expression: String, locale: Locale = Locale.getDefault()): String {
        val text = sanitizeInputText(expression, useDisplayOperators = false)
        val (decimal, grouping) = localeSeparators(locale)
        // Canonical dots must never be reinterpreted as grouping on replay or evaluation.
        val normalized = if (',' in text) normalizeNumbers(text, decimal, grouping, canonical = true) else text
        return normalized
            .replace("sin⁻¹", "asin")
            .replace("cos⁻¹", "acos")
            .replace("tan⁻¹", "atan")
    }

    /**
     * Returns true when a digit run at [digitStart] is part of a scientific notation exponent
     * (e.g., "2.84625968e+35655", "1e12", "1.5e-5"), where the exponent is preceded by a digit + [eE] (+ optional +/-).
     */
    private fun isScientificExponentStart(raw: CharSequence, digitStart: Int): Boolean {
        if (digitStart >= 2 &&
            (raw[digitStart - 1] == 'e' || raw[digitStart - 1] == 'E') &&
            raw[digitStart - 2].isDigit()
        ) {
            return true
        }
        if (digitStart >= 3 &&
            (raw[digitStart - 1] == '+' || raw[digitStart - 1] == '-') &&
            (raw[digitStart - 2] == 'e' || raw[digitStart - 2] == 'E') &&
            raw[digitStart - 3].isDigit()
        ) {
            return true
        }
        return false
    }

    /**
     * Returns ascending raw character indices where thousands separator commas should be inserted.
     * Skips fractional decimal runs, scientific notation exponents, and numbers with 3 or fewer digits.
     */
    fun findCommaInsertionPositions(raw: CharSequence): List<Int> {
        val len = raw.length
        if (len <= 3) return emptyList()

        val positions = ArrayList<Int>(len / 3)
        var i = 0
        while (i < len) {
            if (raw[i].isDigit()) {
                var runEnd = i
                while (runEnd < len && raw[runEnd].isDigit()) {
                    runEnd++
                }
                val runLen = runEnd - i
                val isFractional = i > 0 && raw[i - 1] == '.'
                val isExponent = isScientificExponentStart(raw, i)

                if (!isFractional && !isExponent && runLen > 3) {
                    for (k in i until runEnd) {
                        val remaining = runEnd - 1 - k
                        if (remaining > 0 && remaining % 3 == 0) {
                            positions.add(k + 1)
                        }
                    }
                }
                i = runEnd
            } else {
                i++
            }
        }
        return positions
    }

    fun formatForDisplay(raw: String, locale: Locale = Locale.getDefault()): String {
        if (raw.isEmpty()) return raw
        return formatWithMapping(raw, locale).formattedText
    }

    /**
     * Formats evaluated preview/result strings while skipping prose error messages
     * (e.g. "Division by zero", "tan(90°) is undefined").
     */
    fun formatResultForDisplay(rawResult: String, locale: Locale = Locale.getDefault()): String {
        if (rawResult.isEmpty()) return rawResult
        if (rawResult.any { it.isLetter() && it != 'e' && it != 'E' }) {
            return rawResult
        }
        return formatForDisplay(rawResult, locale)
    }

    fun formatWithMapping(raw: String, locale: Locale = Locale.getDefault()): FormattedMapping {
        val len = raw.length
        if (len == 0) {
            return FormattedMapping("", intArrayOf(0), intArrayOf(0))
        }

        val (decimalSep, groupingSep) = localeSeparators(locale)
        val commaPositions = findCommaInsertionPositions(raw)
        val out = StringBuilder(len + commaPositions.size)
        val origToTrans = IntArray(len + 1)
        val transToOrigList = ArrayList<Int>(len + commaPositions.size + 1)
        var commaIdx = 0

        for (i in 0 until len) {
            origToTrans[i] = out.length
            transToOrigList.add(i)
            val ch = raw[i]
            out.append(if (ch == '.') decimalSep else ch)

            val boundary = i + 1
            while (commaIdx < commaPositions.size && commaPositions[commaIdx] == boundary) {
                transToOrigList.add(boundary)
                out.append(groupingSep)
                commaIdx++
            }
        }

        origToTrans[len] = out.length
        transToOrigList.add(len)

        return FormattedMapping(
            formattedText = out.toString(),
            origToTrans = origToTrans,
            transToOrig = transToOrigList.toIntArray()
        )
    }
}

/**
 * Resolves graceful single-line font downscaling and far-edge tap snapping coordinates.
 */
object DisplayTypographyScaler {
    val PORTRAIT_INPUT_SIZES_SP = floatArrayOf(56f, 44f, 36f, 28f)
    val PORTRAIT_RESULT_SIZES_SP = floatArrayOf(56f, 44f, 36f, 28f, 22f, 18f)
    val PORTRAIT_PREVIEW_SIZES_SP = floatArrayOf(32f, 26f, 22f, 18f)

    val LANDSCAPE_INPUT_SIZES_SP = floatArrayOf(34f, 28f, 23f, 18f)
    val LANDSCAPE_RESULT_SIZES_SP = floatArrayOf(34f, 28f, 23f, 18f)
    val LANDSCAPE_PREVIEW_SIZES_SP = floatArrayOf(22f, 18f, 15f, 13f)

    private val SCIENTIFIC_SIG_FIG_TIERS = intArrayOf(10, 8, 6, 4)

    /**
     * Picks the largest size in [tiersSp] (descending) whose measured single-line pixel width
     * fits inside [maxWidthPx], flooring at the final tier so horizontal scrolling stays legible.
     */
    fun selectFittingFontSizeSp(
        tiersSp: FloatArray,
        maxWidthPx: Float,
        measureWidthPx: (fontSizeSp: Float) -> Float
    ): Float {
        if (tiersSp.isEmpty()) return 28f
        if (maxWidthPx <= 0f) return tiersSp.first()
        for (tierSp in tiersSp) {
            if (measureWidthPx(tierSp) <= maxWidthPx) {
                return tierSp
            }
        }
        return tiersSp.last()
    }

    /**
     * Measures [plainFormatted] with [paint] (configured at the minimum readable font size)
     * against [availableWidthPx]. If the full plain number fits, returns it; for decimal numbers
     * whose integer part fits, trims trailing decimal places via binary search; otherwise falls
     * back to [scientificFormatted] so no digit is ever clipped or forces horizontal scrolling.
     */
    fun fitResultToWidth(
        value: BigDecimal,
        plainFormatted: String,
        scientificFormatted: String,
        paint: TextPaint,
        availableWidthPx: Float,
        locale: Locale = Locale.getDefault()
    ): String {
        if (availableWidthPx <= 0f) return plainFormatted
        if (paint.measureText(plainFormatted) <= availableWidthPx) {
            return plainFormatted
        }

        val decimalSep = ExpressionFormatter.localeSeparators(locale).first
        val decIdx = when {
            plainFormatted.indexOf(decimalSep) >= 0 -> plainFormatted.indexOf(decimalSep)
            plainFormatted.indexOf('.') >= 0 -> plainFormatted.indexOf('.')
            else -> -1
        }
        if (decIdx < 0) {
            return scientificFormatted
        }

        val intPartFormatted = plainFormatted.substring(0, decIdx)
        if (paint.measureText(intPartFormatted) > availableWidthPx) {
            return scientificFormatted
        }

        val trimmedCanonical = trimDecimalToFitWidth(
            value = value,
            maxFracDigits = (plainFormatted.length - decIdx - 1).coerceAtLeast(1),
            availableWidthPx = availableWidthPx,
            locale = locale,
            measureDisplayWidthPx = { displayCandidate -> paint.measureText(displayCandidate) }
        )
        return if (trimmedCanonical != null) {
            ExpressionFormatter.formatForDisplay(trimmedCanonical, locale)
        } else {
            scientificFormatted
        }
    }

    /**
     * Width-adaptive formatter returning a canonical (dot-decimal, ungrouped) result string
     * verified by measuring its locale-formatted representation via [measureDisplayWidthPx].
     */
    fun fitCanonicalResultToWidth(
        value: BigDecimal,
        plainCanonical: String,
        availableWidthPx: Float,
        locale: Locale = Locale.getDefault(),
        scientificProvider: (sigFigs: Int) -> String,
        measureDisplayWidthPx: (String) -> Float
    ): String {
        if (availableWidthPx <= 0f) return plainCanonical

        val clean = value.stripTrailingZeros()
        if (clean.compareTo(BigDecimal.ZERO) == 0) return "0"

        val sciExp = clean.precision().toLong() - clean.scale().toLong() - 1L
        fun fittingScientific(): String {
            for (sigFigs in SCIENTIFIC_SIG_FIG_TIERS) {
                val candidate = scientificProvider(sigFigs)
                val candidateDisplay = ExpressionFormatter.formatForDisplay(candidate, locale)
                if (measureDisplayWidthPx(candidateDisplay) <= availableWidthPx) {
                    return candidate
                }
            }
            return scientificProvider(SCIENTIFIC_SIG_FIG_TIERS.last())
        }

        if (sciExp >= 30L || sciExp < -9L) {
            return fittingScientific()
        }

        val plainDisplay = ExpressionFormatter.formatForDisplay(plainCanonical, locale)
        if (measureDisplayWidthPx(plainDisplay) <= availableWidthPx) {
            return plainCanonical
        }

        val dotIdx = plainCanonical.indexOf('.')
        if (dotIdx < 0) {
            return fittingScientific()
        }

        val intPartDisplay = ExpressionFormatter.formatForDisplay(plainCanonical.substring(0, dotIdx), locale)
        if (measureDisplayWidthPx(intPartDisplay) > availableWidthPx) {
            return fittingScientific()
        }

        val maxFracDigits = (plainCanonical.length - dotIdx - 1).coerceAtLeast(1)
        return trimDecimalToFitWidth(
            value = clean,
            maxFracDigits = maxFracDigits,
            availableWidthPx = availableWidthPx,
            locale = locale,
            measureDisplayWidthPx = measureDisplayWidthPx
        ) ?: fittingScientific()
    }

    private fun trimDecimalToFitWidth(
        value: BigDecimal,
        maxFracDigits: Int,
        availableWidthPx: Float,
        locale: Locale,
        measureDisplayWidthPx: (String) -> Float
    ): String? {
        val clean = value.stripTrailingZeros()
        if (clean.compareTo(BigDecimal.ZERO) == 0) return "0"

        val isMagnitudeLessThanOne = clean.abs() < BigDecimal.ONE
        var low = 0
        var high = (maxFracDigits - 1).coerceAtLeast(0)
        var bestCanonical: String? = null

        while (low <= high) {
            val mid = (low + high) ushr 1
            val rounded = clean.setScale(mid, RoundingMode.HALF_UP).stripTrailingZeros()
            if (rounded.compareTo(BigDecimal.ZERO) == 0 && isMagnitudeLessThanOne) {
                low = mid + 1
                continue
            }
            val postExp = rounded.precision().toLong() - rounded.scale().toLong() - 1L
            if (postExp >= 30L) {
                high = mid - 1
                continue
            }
            val candCanonical = if (rounded.compareTo(BigDecimal.ZERO) == 0) "0" else rounded.toPlainString()
            val candDisplay = ExpressionFormatter.formatForDisplay(candCanonical, locale)
            if (measureDisplayWidthPx(candDisplay) <= availableWidthPx) {
                bestCanonical = candCanonical
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (bestCanonical != null && !(isMagnitudeLessThanOne && !bestCanonical.contains('.'))) {
            return bestCanonical
        }
        return null
    }

    /**
     * Determines whether a single quick tap landed on the far-left or far-right edge zone
     * (outside active digits) so the cursor snaps cleanly to 0 or [textLength] without locking a handle.
     * Returns null when tapping interior digits cleanly.
     */
    fun resolveEdgeTapCursorIndex(
        tapX: Float,
        fieldWidthPx: Float,
        edgeZonePx: Float,
        lineLeftPx: Float?,
        lineRightPx: Float?,
        textLength: Int
    ): Int? {
        if (textLength <= 0) return 0

        val glyphMargin = edgeZonePx * 0.25f
        val hitLeftEdge = tapX <= edgeZonePx ||
            (lineLeftPx != null && lineLeftPx > edgeZonePx && tapX < lineLeftPx - glyphMargin)
        if (hitLeftEdge) return 0

        val rightBoundary = if (lineRightPx != null) {
            minOf(fieldWidthPx, lineRightPx + glyphMargin)
        } else {
            fieldWidthPx - edgeZonePx
        }
        val hitRightEdge = tapX >= fieldWidthPx - edgeZonePx * 0.35f ||
            (lineRightPx != null && tapX >= lineRightPx + glyphMargin) ||
            (lineRightPx == null && tapX >= rightBoundary)
        if (hitRightEdge) return textLength

        return null
    }
}

/**
 * OutputTransformation for Compose Foundation `BasicTextField(state = TextFieldState)`
 * that renders locale grouping and decimal separators while keeping raw state invariant.
 */
class ThousandsOutputTransformation(
    private val localeProvider: () -> Locale = { Locale.getDefault() }
) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val (decimalSep, groupingSep) = ExpressionFormatter.localeSeparators(localeProvider())
        val text = asCharSequence()
        val positions = ExpressionFormatter.findCommaInsertionPositions(text)

        // Length-preserving '.' -> decimalSeparator swap first so grouping indices stay aligned
        if (decimalSep != '.') {
            val decimalStr = decimalSep.toString()
            for (i in 0 until text.length) {
                if (text[i] == '.') {
                    replace(i, i + 1, decimalStr)
                }
            }
        }

        val groupingStr = groupingSep.toString()
        for (i in positions.indices.reversed()) {
            val pos = positions[i]
            replace(pos, pos, groupingStr)
        }
    }
}

@Suppress("DEPRECATION")
class ThousandsSeparatorVisualTransformation(
    private val localeProvider: () -> Locale = { Locale.getDefault() }
) : androidx.compose.ui.text.input.VisualTransformation {
    override fun filter(text: AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val raw = text.text
        val mappingResult = ExpressionFormatter.formatWithMapping(raw, localeProvider())

        val offsetMapping = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val safe = offset.coerceIn(0, raw.length)
                return mappingResult.origToTrans[safe]
            }

            override fun transformedToOriginal(offset: Int): Int {
                val safe = offset.coerceIn(0, mappingResult.formattedText.length)
                return mappingResult.transToOrig[safe]
            }
        }

        return androidx.compose.ui.text.input.TransformedText(
            text = AnnotatedString(mappingResult.formattedText),
            offsetMapping = offsetMapping
        )
    }
}
