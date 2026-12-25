package com.example.calculator

import `in`.pixelabs.calculator.math.creals.CR
import `in`.pixelabs.calculator.math.creals.StringFloatRep
import `in`.pixelabs.calculator.math.creals.UnaryCRFunction
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class MathErrorType {
    DIVIDE_BY_ZERO,
    UNDEFINED,
    VALUE_TOO_LARGE,
    EXPRESSION_TOO_COMPLEX,
    FORMAT
}

class CalculatorMathException(
    val errorType: MathErrorType,
    message: String
) : ArithmeticException(message)

class CalculatorFormatException(
    message: String = "Format error"
) : IllegalArgumentException(message)

/**
 * Lazy constructive-real evaluation result preserving Hans Boehm's [CR] alongside a safe
 * base-10 threshold so extreme small magnitudes (e.g., 1e-1000) resolve cleanly during
 * demand-driven [CR.toStringFloatRep] formatting without collapsing to zero or blocking on exact zero.
 */
data class ConstructiveResult(
    val cr: CR,
    val zeroThresholdExp10: Int = DEFAULT_ZERO_THRESHOLD_EXP10
) {
    fun toBigDecimal(
        precisionDigits: Int = ExpressionParser.CR_EVAL_PRECISION_DIGITS,
        roundingContext: MathContext = ExpressionParser.CR_ROUND_MC
    ): BigDecimal {
        return ExpressionParser.crToBigDecimal(
            cr = cr,
            precisionDigits = precisionDigits,
            zeroThresholdExp10 = zeroThresholdExp10,
            roundingContext = roundingContext
        )
    }

    companion object {
        const val DEFAULT_ZERO_THRESHOLD_EXP10 = -120
    }
}

/**
 * High-performance arbitrary-precision mathematical expression parser backed by
 * Hans-J. Boehm's Constructive Real (`com.hp.creals` / `in.pixelabs.calculator.math.creals`) engine.
 *
 * - Tokenizes expressions with unambiguous handling of scientific notation exponents
 *   (e.g., "8.94552227e21", "2.84625968e+35655", "1.5e-5") vs Euler's constant ('e').
 * - Builds lazy constructive real ([CR]) AST graphs eliminating catastrophic cancellation
 *   such as `(10^99999 + 1) - 10^99999 == 1`.
 * - Defers decimal expansion until formatting via [CR.toStringFloatRep].
 * - Preserves exact DEG/RAD trigonometry via [UnaryCRFunction] and factorials up to 9999!.
 */
class ExpressionParser(private val isRadMode: Boolean) {

    private sealed class Token {
        data class NumberToken(val raw: String) : Token()
        data class ConstantToken(val symbol: String) : Token()
        data class FunctionToken(val name: String) : Token()
        data object SqrtSymbolToken : Token()
        data class BinaryOpToken(val op: Char) : Token()
        data class PostfixOpToken(val op: Char) : Token()
        data object LeftParenToken : Token()
        data object RightParenToken : Token()
    }

    private data class RealNode(
        val cr: CR,
        val exactInt: BigInteger? = null,
        val log2Hint: Int? = null,
        val isKnownZero: Boolean = false,
        val graphDepth: Int = 0
    ) {
        // Cancellation can leave a residual much smaller than either operand.
        fun zeroSearchBit(minExp10: Int): Int {
            val literalFloor = (minExp10 * LOG2_10).roundToInt() - 64
            return minOf(-ZERO_DETECT_BITS, (log2Hint ?: 0) - 64, literalFloor)
                .coerceAtLeast(-MAX_CR_SAFE_BITS)
        }
    }

    private var tokens: List<Token> = emptyList()
    private var tokenIndex: Int = 0
    private var recursionDepth: Int = 0
    private var remainingLargeIntegerBits: Long = MAX_LARGE_INTEGER_BITS
    private var minNegativeExp10Hint: Int = ConstructiveResult.DEFAULT_ZERO_THRESHOLD_EXP10

    fun evaluate(expression: String): Double {
        val result = evaluateCRResult(expression)
        return try {
            val d = result.cr.toDouble()
            if (d.isNaN()) {
                throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
            }
            if (d.isInfinite()) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            d
        } catch (e: CR.PrecisionOverflowException) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large").initCause(e)
        } catch (e: CR.AbortedException) {
            throw e
        } catch (e: ArithmeticException) {
            if (e is CalculatorMathException) throw e
            throw mapCRArithmeticException(e)
        }
    }

    fun evaluateBigDecimal(expression: String): BigDecimal {
        val result = evaluateCRResult(expression)
        return try {
            result.toBigDecimal()
        } catch (e: CR.PrecisionOverflowException) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large").initCause(e)
        } catch (e: CR.AbortedException) {
            throw e
        } catch (e: ArithmeticException) {
            if (e is CalculatorMathException) throw e
            throw mapCRArithmeticException(e)
        }
    }

    fun evaluateCR(expression: String): CR = evaluateCRResult(expression).cr

    fun evaluateCRResult(expression: String): ConstructiveResult {
        if (expression.length > MAX_EXPRESSION_LENGTH) throw expressionTooComplex()
        checkInterrupted()
        if (expression.isBlank()) {
            return ConstructiveResult(CR.ZERO)
        }

        var normalized = ExpressionFormatter.normalizeForEvaluation(expression)
        if (normalized.isEmpty()) {
            return ConstructiveResult(CR.ZERO)
        }

        val openCount = normalized.count { it == '(' }
        val closeCount = normalized.count { it == ')' }
        if (openCount > closeCount) {
            normalized += ")".repeat(openCount - closeCount)
        }

        tokens = tokenize(normalized)
        if (tokens.isEmpty()) {
            return ConstructiveResult(CR.ZERO)
        }

        validateTokenSyntax(tokens)

        tokenIndex = 0
        recursionDepth = 0
        remainingLargeIntegerBits = MAX_LARGE_INTEGER_BITS
        minNegativeExp10Hint = ConstructiveResult.DEFAULT_ZERO_THRESHOLD_EXP10

        val node = try {
            parseExpression()
        } catch (e: CR.PrecisionOverflowException) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large").initCause(e)
        } catch (e: CR.AbortedException) {
            throw e
        } catch (e: ArithmeticException) {
            if (e is CalculatorMathException) throw e
            throw mapCRArithmeticException(e)
        }

        if (tokenIndex < tokens.size) {
            throw CalculatorFormatException()
        }

        val actualMsd = boundedIterMsd(node.cr, -ZERO_DETECT_BITS)
        if (actualMsd != Int.MIN_VALUE && abs(actualMsd) > MAX_CR_SAFE_BITS) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }

        return ConstructiveResult(
            cr = node.cr,
            zeroThresholdExp10 = minNegativeExp10Hint
        )
    }

    private fun tokenize(expr: String): List<Token> {
        val out = ArrayList<Token>(expr.length)
        var i = 0
        val len = expr.length

        while (i < len) {
            checkInterrupted()
            val c = expr[i]
            when {
                c == ' ' -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    var dotCount = 0
                    var hasDigit = false
                    while (i < len && (expr[i].isDigit() || expr[i] == '.')) {
                        if (expr[i] == '.') dotCount++ else hasDigit = true
                        i++
                    }
                    if (!hasDigit || dotCount > 1) {
                        throw CalculatorFormatException()
                    }
                    if (i < len && (expr[i] == 'e' || expr[i] == 'E') && expr[i - 1].isDigit()) {
                        var expIdx = i + 1
                        if (expIdx < len && (expr[expIdx] == '+' || expr[expIdx] == '-')) {
                            expIdx++
                        }
                        val digitsStart = expIdx
                        while (expIdx < len && expr[expIdx].isDigit()) {
                            expIdx++
                        }
                        if (expIdx > digitsStart) {
                            i = expIdx
                        }
                    }
                    if (out.lastOrNull() is Token.NumberToken) throw CalculatorFormatException()
                    out.add(Token.NumberToken(expr.substring(start, i)))
                }
                c == 'e' || c == 'E' -> {
                    out.add(Token.ConstantToken("e"))
                    i++
                }
                c == 'π' -> {
                    out.add(Token.ConstantToken("π"))
                    i++
                }
                c == '√' -> {
                    out.add(Token.SqrtSymbolToken)
                    i++
                }
                c == '(' -> {
                    out.add(Token.LeftParenToken)
                    i++
                }
                c == ')' -> {
                    out.add(Token.RightParenToken)
                    i++
                }
                c == '+' || c == '-' || c == '*' || c == '/' || c == '^' -> {
                    out.add(Token.BinaryOpToken(c))
                    i++
                }
                c == '%' || c == '!' -> {
                    out.add(Token.PostfixOpToken(c))
                    i++
                }
                c in 'a'..'z' -> {
                    val start = i
                    while (i < len && expr[i] in 'a'..'z') {
                        i++
                    }
                    val ident = expr.substring(start, i)
                    if (ident !in KNOWN_FUNCTIONS) {
                        throw CalculatorFormatException()
                    }
                    out.add(Token.FunctionToken(ident))
                }
                else -> throw CalculatorFormatException()
            }
        }
        return out
    }

    private fun validateTokenSyntax(tokenList: List<Token>) {
        if (tokenList.isEmpty()) return

        val first = tokenList.first()
        val invalidStart = first is Token.PostfixOpToken ||
            first is Token.RightParenToken ||
            (first is Token.BinaryOpToken && first.op != '-')
        if (invalidStart) {
            throw CalculatorFormatException()
        }

        val last = tokenList.last()
        val validEnd = last is Token.NumberToken ||
            last is Token.ConstantToken ||
            last is Token.RightParenToken ||
            last is Token.PostfixOpToken
        if (!validEnd) {
            throw CalculatorFormatException()
        }

        for (idx in 1 until tokenList.size) {
            val prev = tokenList[idx - 1]
            val curr = tokenList[idx]
            val currIsNonUnaryBinary = curr is Token.BinaryOpToken && curr.op != '-'

            when {
                prev is Token.LeftParenToken -> {
                    if (currIsNonUnaryBinary || curr is Token.PostfixOpToken || curr is Token.RightParenToken) {
                        throw CalculatorFormatException()
                    }
                }
                prev is Token.BinaryOpToken && (prev.op == '+' || prev.op == '-') -> {
                    if (curr is Token.BinaryOpToken || curr is Token.PostfixOpToken || curr is Token.RightParenToken) {
                        throw CalculatorFormatException()
                    }
                }
                prev is Token.BinaryOpToken -> {
                    if (currIsNonUnaryBinary || curr is Token.PostfixOpToken || curr is Token.RightParenToken) {
                        throw CalculatorFormatException()
                    }
                }
                prev is Token.FunctionToken || prev is Token.SqrtSymbolToken -> {
                    if (currIsNonUnaryBinary || curr is Token.PostfixOpToken || curr is Token.RightParenToken) {
                        throw CalculatorFormatException()
                    }
                }
            }
        }
    }

    private fun currentToken(): Token? = if (tokenIndex < tokens.size) tokens[tokenIndex] else null

    private fun eatBinaryOp(op: Char): Boolean {
        val tok = currentToken()
        if (tok is Token.BinaryOpToken && tok.op == op) {
            tokenIndex++
            return true
        }
        return false
    }

    private fun eatPostfixOp(op: Char): Boolean {
        val tok = currentToken()
        if (tok is Token.PostfixOpToken && tok.op == op) {
            tokenIndex++
            return true
        }
        return false
    }

    private fun eatLeftParen(): Boolean {
        if (currentToken() is Token.LeftParenToken) {
            tokenIndex++
            return true
        }
        return false
    }

    private fun eatRightParen(): Boolean {
        if (currentToken() is Token.RightParenToken) {
            tokenIndex++
            return true
        }
        return false
    }

    private fun isNextFactorStart(): Boolean {
        return when (currentToken()) {
            is Token.LeftParenToken,
            is Token.NumberToken,
            is Token.ConstantToken,
            is Token.SqrtSymbolToken,
            is Token.FunctionToken -> true
            else -> false
        }
    }

    private inline fun <T> withRecursionGuard(block: () -> T): T {
        if (recursionDepth >= MAX_RECURSION_DEPTH) throw expressionTooComplex()
        checkInterrupted()
        recursionDepth++
        return try {
            block()
        } finally {
            recursionDepth--
        }
    }

    // Expression -> Term ( ('+' | '-') Term )*
    private fun parseExpression(): RealNode {
        var subtotal = parseTerm()
        val additions = ArrayList<RealNode>()
        while (true) {
            val subtract = when {
                eatBinaryOp('+') -> false
                eatBinaryOp('-') -> true
                else -> return addSubtotal(subtotal, additions)
            }
            val start = tokenIndex
            val term = parseTerm()
            // A bare number followed by '%' is contextual only if it consumed the whole term.
            // Grouped terms and explicit or implicit multiplication retain ordinary fractions.
            val contextual = tokenIndex == start + 2 && tokens[start] is Token.NumberToken &&
                (tokens[start + 1] as? Token.PostfixOpToken)?.op == '%'
            if (contextual) {
                subtotal = addSubtotal(subtotal, additions)
                additions.clear()
                val factor = addNodes(exactInteger(BigInteger.ONE), if (subtract) negateNode(term) else term)
                // Near a 100% reduction, the factor can be much smaller than its operands.
                // Use its constructive magnitude so repeated reductions retain tiny results.
                val msd = if (subtract && (factor.log2Hint ?: Int.MAX_VALUE) <= 2) {
                    boundedIterMsd(factor.cr, factor.zeroSearchBit(minNegativeExp10Hint))
                } else {
                    Int.MIN_VALUE
                }
                subtotal = multiplyNodes(subtotal, if (msd == Int.MIN_VALUE) factor else factor.copy(log2Hint = msd))
            } else {
                additions.add(if (subtract) negateNode(term) else term)
            }
        }
    }

    private fun addSubtotal(subtotal: RealNode, additions: List<RealNode>): RealNode {
        if (additions.isEmpty()) return subtotal
        // A balanced sum only needs logarithmic stack depth when CR requests an approximation.
        // Combining signed terms is exact, even across very large cancellation.
        fun sum(from: Int, until: Int): RealNode {
            checkInterrupted()
            if (until - from == 1) return if (from == 0) subtotal else additions[from - 1]
            val middle = (from + until) ushr 1
            return addNodes(sum(from, middle), sum(middle, until))
        }
        return sum(0, additions.size + 1)
    }

    private fun addNodes(a: RealNode, b: RealNode): RealNode {
        if (a.isKnownZero) return b
        if (b.isKnownZero) return a
        if (a.exactInt != null && b.exactInt != null) return exactInteger(a.exactInt.add(b.exactInt))
        return RealNode(
            cr = a.cr.add(b.cr),
            log2Hint = combineAddLog2Hints(a.log2Hint, b.log2Hint),
            graphDepth = checkedGraphDepth(maxOf(a.graphDepth, b.graphDepth) + 1)
        )
    }

    private fun negateNode(node: RealNode): RealNode {
        if (node.isKnownZero) return node
        if (node.exactInt != null) return exactInteger(node.exactInt.negate())
        return node.copy(cr = node.cr.negate(), graphDepth = checkedGraphDepth(node.graphDepth + 1))
    }

    private fun exactInteger(value: BigInteger): RealNode = RealNode(
        cr = CR.valueOf(value),
        exactInt = keepCompactInt(value),
        log2Hint = if (value.signum() == 0) null else value.abs().bitLength() - 1,
        isKnownZero = value.signum() == 0
    )

    private fun checkedGraphDepth(depth: Int): Int {
        if (depth > MAX_GRAPH_DEPTH) throw expressionTooComplex()
        return depth
    }

    private fun expressionTooComplex() =
        CalculatorMathException(MathErrorType.EXPRESSION_TOO_COMPLEX, "Expression too complex")

    private fun chargeLargeInteger(estimatedBits: Long) {
        if (estimatedBits <= COMPACT_EXACT_MAX_BITS) return
        remainingLargeIntegerBits -= estimatedBits
        if (remainingLargeIntegerBits < 0) throw expressionTooComplex()
    }

    private fun checkInterrupted() {
        if (Thread.interrupted()) throw CR.AbortedException()
    }

    // Term -> Factor ( ('*' | '/') Factor | [implicit] Factor )*
    private fun parseTerm(): RealNode {
        var x = parseFactor()
        while (true) {
            when {
                eatBinaryOp('*') -> {
                    x = multiplyNodes(x, parseFactor())
                }
                eatBinaryOp('/') -> {
                    val divisor = parseFactor()
                    x = divideNodes(x, divisor)
                }
                isNextFactorStart() -> {
                    x = multiplyNodes(x, parseFactor())
                }
                else -> return x
            }
        }
    }

    private fun multiplyNodes(a: RealNode, b: RealNode): RealNode {
        if (a.isKnownZero || b.isKnownZero) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        val exactProd = if (a.exactInt != null && b.exactInt != null) {
            keepCompactInt(a.exactInt.multiply(b.exactInt))
        } else null
        if (exactProd != null) return exactInteger(exactProd)
        var hint = if (a.log2Hint != null && b.log2Hint != null) {
            safeAddInt(a.log2Hint, b.log2Hint)
        } else null
        if (hint != null && abs(hint) > MAX_CR_SAFE_BITS) {
            val actualLog2 = (safeLog2Abs(a) + safeLog2Abs(b)).roundToInt()
            if (abs(actualLog2) > MAX_CR_SAFE_BITS) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            hint = actualLog2
        }
        if (hint != null) {
            trackMinExp10FromLog2(hint)
        }
        return RealNode(
            cr = a.cr.multiply(b.cr),
            log2Hint = hint,
            graphDepth = checkedGraphDepth(maxOf(a.graphDepth, b.graphDepth) + 1)
        )
    }

    private fun divideNodes(dividend: RealNode, divisor: RealNode): RealNode {
        ensureNonZeroDivisor(divisor)
        if (dividend.isKnownZero) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        val exactQuot = if (dividend.exactInt != null && divisor.exactInt != null) {
            val dr = dividend.exactInt.divideAndRemainder(divisor.exactInt)
            if (dr[1].signum() == 0) keepCompactInt(dr[0]) else null
        } else null
        if (exactQuot != null) return exactInteger(exactQuot)
        var hint = if (dividend.log2Hint != null && divisor.log2Hint != null) {
            safeSubInt(dividend.log2Hint, divisor.log2Hint)
        } else null
        if (hint != null && abs(hint) > MAX_CR_SAFE_BITS) {
            val actualLog2 = (safeLog2Abs(dividend) - safeLog2Abs(divisor)).roundToInt()
            if (abs(actualLog2) > MAX_CR_SAFE_BITS) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            hint = actualLog2
        }
        if (hint != null) {
            trackMinExp10FromLog2(hint)
        }
        return RealNode(
            cr = dividend.cr.divide(divisor.cr),
            log2Hint = hint,
            graphDepth = checkedGraphDepth(maxOf(dividend.graphDepth, divisor.graphDepth) + 2)
        )
    }

    // Factor -> '-'? UnsignedFactor
    private fun parseFactor(): RealNode = withRecursionGuard {
        if (eatBinaryOp('-')) negateNode(parseUnsignedFactor()) else parseUnsignedFactor()
    }

    // UnsignedFactor -> ( Number | Constant | '(' Expression ')' | Function '(' Expression ')' ) PostOps*
    private fun parseUnsignedFactor(): RealNode {
        val tok = currentToken() ?: throw CalculatorFormatException()
        val base = when (tok) {
            is Token.LeftParenToken -> {
                tokenIndex++
                val v = parseExpression()
                if (!eatRightParen()) throw CalculatorFormatException()
                v
            }
            is Token.ConstantToken -> {
                tokenIndex++
                if (tok.symbol == "π") {
                    RealNode(cr = CR.PI, log2Hint = 2)
                } else {
                    RealNode(cr = CR_E, log2Hint = 2)
                }
            }
            is Token.SqrtSymbolToken -> {
                tokenIndex++
                val arg = parseFunctionArgument()
                evaluateBoundedFunction("sqrt", arg)
            }
            is Token.NumberToken -> {
                tokenIndex++
                parseNumberLiteral(tok.raw)
            }
            is Token.FunctionToken -> {
                tokenIndex++
                val arg = parseFunctionArgument()
                evaluateBoundedFunction(tok.name, arg)
            }
            else -> throw CalculatorFormatException()
        }
        return parsePercentageAndFactorialAndPower(base)
    }

    private fun parseFunctionArgument(): RealNode {
        return if (eatLeftParen()) {
            val inner = parseExpression()
            if (!eatRightParen()) throw CalculatorFormatException()
            inner
        } else {
            parseFactor()
        }
    }

    private fun parsePercentageAndFactorialAndPower(initial: RealNode): RealNode {
        var x = initial
        while (true) {
            when {
                eatPostfixOp('%') -> {
                    if (x.isKnownZero) {
                        x = RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
                    } else {
                        val hint = x.log2Hint?.minus(7)
                        if (hint != null) trackMinExp10FromLog2(hint)
                        x = RealNode(
                            cr = x.cr.multiply(CR_ONE_HUNDREDTH),
                            exactInt = null,
                            log2Hint = hint,
                            graphDepth = checkedGraphDepth(x.graphDepth + 1)
                        )
                    }
                }
                eatPostfixOp('!') -> {
                    x = factorialNode(x)
                }
                eatBinaryOp('^') -> {
                    val exponent = parseFactor()
                    // Binary exponentiation can add several lazy multiplication layers.
                    val depth = checkedGraphDepth(maxOf(x.graphDepth, exponent.graphDepth) + POWER_GRAPH_DEPTH)
                    x = powNodes(x, exponent).let { if (it.exactInt != null) it else it.copy(graphDepth = depth) }
                }
                else -> return x
            }
        }
    }

    private fun parseNumberLiteral(raw: String): RealNode {
        val eIdx = raw.indexOfAny(charArrayOf('e', 'E'))
        val mantissaStr: String
        val explicitExp10: Long
        if (eIdx >= 0) {
            mantissaStr = raw.substring(0, eIdx)
            val expStr = raw.substring(eIdx + 1)
            val parsedExp = expStr.toLongOrNull()
                ?: throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            explicitExp10 = parsedExp
        } else {
            mantissaStr = raw
            explicitExp10 = 0L
        }

        val dotIdx = mantissaStr.indexOf('.')
        val intPart: String
        val fracPart: String
        if (dotIdx >= 0) {
            intPart = mantissaStr.substring(0, dotIdx)
            fracPart = mantissaStr.substring(dotIdx + 1)
        } else {
            intPart = mantissaStr
            fracPart = ""
        }

        val digits = intPart + fracPart
        val unscaled = try {
            BigInteger(digits)
        } catch (_: NumberFormatException) {
            throw CalculatorFormatException()
        }

        if (unscaled.signum() == 0) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }

        val totalExp10 = explicitExp10 - fracPart.length.toLong()
        if (totalExp10 !in -MAX_SAFE_EXP10..MAX_SAFE_EXP10) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }

        chargeLargeInteger(unscaled.bitLength().toLong() + (abs(totalExp10) * LOG2_10).toLong())
        val bitLenMinusOne = (unscaled.bitLength() - 1).coerceAtLeast(0)
        val approxLog2 = bitLenMinusOne.toDouble() + totalExp10.toDouble() * LOG2_10
        val log2Hint = approxLog2.roundToInt()
        trackMinExp10(totalExp10.toInt())

        if (totalExp10 >= 0L) {
            val expInt = totalExp10.toInt()
            val crVal = if (expInt == 0) {
                CR.valueOf(unscaled)
            } else {
                CR.valueOf(unscaled).multiply(crPow10(expInt))
            }
            val compactExact = if (unscaled.bitLength() + (expInt * LOG2_10).toInt() <= COMPACT_EXACT_MAX_BITS) {
                keepCompactInt(unscaled.multiply(BigInteger.TEN.pow(expInt)))
            } else null
            return RealNode(
                cr = crVal,
                exactInt = compactExact,
                log2Hint = log2Hint,
                isKnownZero = false
            )
        }

        val denomExpInt = (-totalExp10).toInt()
        val crVal = CR.valueOf(unscaled).divide(crPow10(denomExpInt))
        return RealNode(
            cr = crVal,
            exactInt = null,
            log2Hint = log2Hint,
            isKnownZero = false
        )
    }

    private fun evaluateBoundedFunction(func: String, arg: RealNode): RealNode {
        val depth = checkedGraphDepth(arg.graphDepth + FUNCTION_GRAPH_DEPTH)
        val result = evaluateFunction(func, arg)
        return if (result.exactInt != null) result else result.copy(graphDepth = depth)
    }

    private fun evaluateFunction(func: String, arg: RealNode): RealNode {
        return when (func) {
            "sqrt" -> sqrtNode(arg)
            "sin" -> evalSin(arg)
            "cos" -> evalCos(arg)
            "tan" -> evalTan(arg)
            "asin" -> evalAsin(arg)
            "acos" -> evalAcos(arg)
            "atan" -> evalAtan(arg)
            "ln" -> {
                if (boundedSignum(arg) <= 0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                RealNode(
                    cr = UnaryCRFunction.lnFunction.execute(arg.cr),
                    log2Hint = estimateLnLog2Hint(arg)
                )
            }
            "log" -> {
                if (boundedSignum(arg) <= 0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                RealNode(
                    cr = UnaryCRFunction.lnFunction.execute(arg.cr).divide(CR_LN10),
                    log2Hint = estimateLnLog2Hint(arg)
                )
            }
            else -> throw CalculatorFormatException()
        }
    }

    private fun sqrtNode(arg: RealNode): RealNode {
        val sign = boundedSignum(arg)
        if (sign < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        if (sign == 0) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        val hint = arg.log2Hint?.div(2)
        if (hint != null) trackMinExp10FromLog2(hint)
        return RealNode(
            cr = UnaryCRFunction.sqrtFunction.execute(arg.cr),
            exactInt = null,
            log2Hint = hint,
            isKnownZero = false
        )
    }

    private fun toRadiansForTrig(arg: RealNode): CR {
        val msd = safeArgMsdForTrig(arg)
        if (msd > MAX_TRIG_ARG_BITS) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        return if (isRadMode) {
            arg.cr
        } else {
            // Exact degree modulo 360 reduction when exact integer avoids unnecessary large PI scaling
            val exactDeg = arg.exactInt
            if (exactDeg != null) {
                val mod360 = exactDeg.mod(BIG_360).toInt()
                CR.valueOf(mod360).multiply(CR.PI).divide(CR_180)
            } else {
                arg.cr.multiply(CR.PI).divide(CR_180)
            }
        }
    }

    private fun evalSin(arg: RealNode): RealNode {
        if (!isRadMode && arg.exactInt != null) {
            when (arg.exactInt.mod(BIG_360).toInt()) {
                0, 180 -> return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
                90 -> return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
                270 -> return RealNode(CR.ONE.negate(), BigInteger.ONE.negate(), 0, isKnownZero = false)
                30, 150 -> return RealNode(CR_HALF, null, -1, isKnownZero = false)
                210, 330 -> return RealNode(CR_HALF.negate(), null, -1, isKnownZero = false)
            }
        }
        val rad = toRadiansForTrig(arg)
        return RealNode(cr = UnaryCRFunction.sinFunction.execute(rad), log2Hint = 0)
    }

    private fun evalCos(arg: RealNode): RealNode {
        if (!isRadMode && arg.exactInt != null) {
            when (arg.exactInt.mod(BIG_360).toInt()) {
                90, 270 -> return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
                0 -> return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
                180 -> return RealNode(CR.ONE.negate(), BigInteger.ONE.negate(), 0, isKnownZero = false)
                60, 300 -> return RealNode(CR_HALF, null, -1, isKnownZero = false)
                120, 240 -> return RealNode(CR_HALF.negate(), null, -1, isKnownZero = false)
            }
        }
        val rad = toRadiansForTrig(arg)
        return RealNode(cr = UnaryCRFunction.cosFunction.execute(rad), log2Hint = 0)
    }

    private fun evalTan(arg: RealNode): RealNode {
        if (!isRadMode && arg.exactInt != null) {
            val mod180 = arg.exactInt.mod(BIG_180).toInt()
            when (mod180) {
                90 -> throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                0 -> return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
                45 -> return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
                135 -> return RealNode(CR.ONE.negate(), BigInteger.ONE.negate(), 0, isKnownZero = false)
            }
        }
        val rad = toRadiansForTrig(arg)
        val cosVal = UnaryCRFunction.cosFunction.execute(rad)
        if (boundedIterMsd(cosVal, -ZERO_DETECT_BITS) == Int.MIN_VALUE) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        val sinVal = UnaryCRFunction.sinFunction.execute(rad)
        return RealNode(cr = sinVal.divide(cosVal), log2Hint = 4)
    }

    private fun checkedUnitCR(arg: RealNode): CR {
        // Check the constructive value before rounding the displayed result.
        val precision = arg.zeroSearchBit(minNegativeExp10Hint)
        if (arg.cr.compareTo(CR.ONE, precision) > 0 || arg.cr.compareTo(CR_NEG_ONE, precision) < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        return arg.cr
    }

    private fun evalAsin(arg: RealNode): RealNode {
        val unitValue = checkedUnitCR(arg)
        if (unitValue.compareTo(CR.ONE, -200) == 0) {
            return if (isRadMode) {
                RealNode(cr = CR_HALF_PI, log2Hint = 1)
            } else {
                RealNode(cr = CR.valueOf(90), exactInt = BigInteger.valueOf(90), log2Hint = 7)
            }
        }
        if (unitValue.compareTo(CR_NEG_ONE, -200) == 0) {
            return if (isRadMode) {
                RealNode(cr = CR_HALF_PI.negate(), log2Hint = 1)
            } else {
                RealNode(cr = CR.valueOf(-90), exactInt = BigInteger.valueOf(-90), log2Hint = 7)
            }
        }
        val radRes = UnaryCRFunction.asinFunction.execute(unitValue)
        return if (isRadMode) {
            RealNode(cr = radRes, log2Hint = 1)
        } else {
            RealNode(cr = radRes.multiply(CR_180).divide(CR.PI), log2Hint = 7)
        }
    }

    private fun evalAcos(arg: RealNode): RealNode {
        val unitValue = checkedUnitCR(arg)
        if (unitValue.compareTo(CR.ONE, -200) == 0) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        if (unitValue.compareTo(CR_NEG_ONE, -200) == 0) {
            return if (isRadMode) {
                RealNode(cr = CR.PI, log2Hint = 2)
            } else {
                RealNode(cr = CR.valueOf(180), exactInt = BigInteger.valueOf(180), log2Hint = 8)
            }
        }
        val radRes = UnaryCRFunction.acosFunction.execute(unitValue)
        return if (isRadMode) {
            RealNode(cr = radRes, log2Hint = 2)
        } else {
            RealNode(cr = radRes.multiply(CR_180).divide(CR.PI), log2Hint = 8)
        }
    }

    private fun evalAtan(arg: RealNode): RealNode {
        if (arg.isKnownZero) {
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        val log2 = safeLog2Abs(arg)
        if (log2 > 512.0) {
            val sign = boundedSignum(arg)
            val radLimit = if (sign < 0) CR_HALF_PI.negate() else CR_HALF_PI
            return if (isRadMode) {
                RealNode(cr = radLimit, log2Hint = 1)
            } else {
                val degInt = if (sign < 0) -90 else 90
                RealNode(cr = CR.valueOf(degInt), exactInt = BigInteger.valueOf(degInt.toLong()), log2Hint = 7)
            }
        }
        val radRes = UnaryCRFunction.atanFunction.execute(arg.cr)
        return if (isRadMode) {
            RealNode(cr = radRes, log2Hint = 1)
        } else {
            RealNode(cr = radRes.multiply(CR_180).divide(CR.PI), log2Hint = 7)
        }
    }

    private fun powNodes(base: RealNode, exponent: RealNode): RealNode {
        val expSign = boundedSignum(exponent)
        val baseSign = boundedSignum(base)

        if (expSign == 0) {
            return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
        }
        if (baseSign == 0) {
            if (expSign < 0) {
                throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
            }
            return RealNode(CR.ZERO, BigInteger.ZERO, null, isKnownZero = true)
        }
        if (base.exactInt == BigInteger.ONE || base.cr === CR.ONE) {
            return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
        }

        // Enforce Google-Calculator-aligned exponent threshold constructively without Double fallback
        val expExactQuick = exponent.exactInt
        if (expExactQuick != null) {
            if (expExactQuick.abs() > BIG_MAX_POWER_EXPONENT) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
        } else {
            val absExpCR = if (expSign < 0) exponent.cr.negate() else exponent.cr
            if (absExpCR.compareTo(CR_MAX_POWER_EXPONENT, -32) > 0) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
        }

        val baseLog2 = safeLog2Abs(base)
        val exactExp = expExactQuick ?: detectSmallExactInteger(exponent)
        if (exactExp != null) {
            if (exactExp.signum() == 0) {
                return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
            }
            if (exactExp.abs() > BIG_MAX_POWER_EXPONENT) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            val expInt = exactExp.toInt()
            val absExp = abs(expInt)
            val estLog2 = expInt.toDouble() * baseLog2
            if (!estLog2.isFinite() || abs(estLog2) > MAX_CR_SAFE_BITS) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }

            val finalLog2Hint = estLog2.roundToInt()
            trackMinExp10FromLog2(finalLog2Hint)

            if (base.exactInt != null && abs(finalLog2Hint) <= DIRECT_EXACT_INT_MAX_BITS) {
                chargeLargeInteger(abs(finalLog2Hint).toLong() + 1)
                val exactPowBigInt = base.exactInt.pow(absExp)
                if (exactPowBigInt.bitLength() - 1 > MAX_CR_SAFE_BITS) {
                    throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
                }
                val resultCR = if (expInt < 0) {
                    ensureNonZeroDivisor(base)
                    CR.valueOf(exactPowBigInt).inverse()
                } else {
                    CR.valueOf(exactPowBigInt)
                }
                val exactResultInt = if (expInt >= 0) keepCompactInt(exactPowBigInt) else null
                return RealNode(
                    cr = resultCR,
                    exactInt = exactResultInt,
                    log2Hint = if (expInt < 0) -(exactPowBigInt.bitLength() - 1) else (exactPowBigInt.bitLength() - 1),
                    isKnownZero = false
                )
            }

            if (abs(estLog2) > MAX_TRANSCENDENTAL_POW_BITS) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            val powCR = crBinaryPow(base.cr, absExp)
            val resultCR = if (expInt < 0) {
                ensureNonZeroDivisor(base)
                powCR.inverse()
            } else {
                powCR
            }
            return RealNode(
                cr = resultCR,
                exactInt = null,
                log2Hint = finalLog2Hint,
                isKnownZero = false
            )
        }

        // Non-integer exponent on negative base is undefined in real domain
        if (baseSign < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }

        // High-precision CR square root fast-path for exact x^(±0.5)
        if (exponent.cr.compareTo(CR_HALF, -320) == 0) {
            return sqrtNode(base)
        }
        if (exponent.cr.compareTo(CR_HALF.negate(), -320) == 0) {
            val s = sqrtNode(base)
            return RealNode(cr = s.cr.inverse(), log2Hint = s.log2Hint?.unaryMinus())
        }

        // Constructively bounded bit estimate for non-integer exponents (never falls back to lossy Double)
        val expBounded = boundedDoubleFromSmallCR(exponent.cr, expSign)
        val estLog2 = expBounded * baseLog2
        if (!estLog2.isFinite() || abs(estLog2) > MAX_TRANSCENDENTAL_POW_BITS || abs(estLog2) > MAX_CR_SAFE_BITS) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        val finalLog2Hint = estLog2.roundToInt()
        trackMinExp10FromLog2(finalLog2Hint)

        val resultCR = base.cr.ln().multiply(exponent.cr).exp()
        return RealNode(cr = resultCR, log2Hint = finalLog2Hint, isKnownZero = false)
    }

    /**
     * Exact constructive real factorial up to 9999!:
     * - Negative numbers throw [MathErrorType.UNDEFINED]
     * - Values > 9999 throw [MathErrorType.VALUE_TOO_LARGE]
     * - Integers `0..20` via Long, `21..170` via sequential BigInteger,
     *   `171..9999` via exact divide-and-conquer binary product tree wrapped in [CR.valueOf]
     * - Positive non-integers via Lanczos Gamma(n + 1) mapped into [CR.exp]
     */
    private fun factorialNode(n: RealNode): RealNode {
        val sign = boundedSignum(n)
        if (sign < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        if (sign == 0) {
            return RealNode(CR.ONE, BigInteger.ONE, 0, isKnownZero = false)
        }

        val actualMsd = boundedIterMsd(n.cr, -40)
        if (actualMsd != Int.MIN_VALUE && actualMsd > 14) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        if (n.cr.compareTo(CR_MAX_FACTORIAL, -20) > 0) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }

        val intVal = n.exactInt ?: detectSmallExactInteger(n)
        if (intVal != null) {
            if (intVal > BIG_MAX_FACTORIAL) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            val nInt = intVal.toInt()
            if (nInt <= 20) {
                var res = 1L
                for (i in 2..nInt) res *= i.toLong()
                val bi = BigInteger.valueOf(res)
                return RealNode(CR.valueOf(bi), keepCompactInt(bi), bi.bitLength() - 1, false)
            }
            if (nInt <= 170) {
                var res = BigInteger.ONE
                for (i in 2..nInt) res = res.multiply(BigInteger.valueOf(i.toLong()))
                return RealNode(CR.valueOf(res), keepCompactInt(res), res.bitLength() - 1, false)
            }
            // n! is bounded above by n^n.
            chargeLargeInteger(nInt.toLong() * intVal.bitLength())
            val factBigInt = factorialProductRange(2, nInt)
            return RealNode(
                cr = CR.valueOf(factBigInt),
                exactInt = null,
                log2Hint = factBigInt.bitLength() - 1,
                isKnownZero = false
            )
        }

        val lnGamma = lgamma(n.cr.toDouble() + 1.0)
        val log2Hint = (lnGamma / LN_2_DOUBLE).roundToInt()
        return RealNode(cr = CR.valueOf(lnGamma).exp(), log2Hint = log2Hint, isKnownZero = false)
    }

    private fun factorialProductRange(low: Int, high: Int): BigInteger {
        if (low > high) return BigInteger.ONE
        if (low == high) return BigInteger.valueOf(low.toLong())
        if (high - low <= 16) {
            var res = BigInteger.valueOf(low.toLong())
            for (i in (low + 1)..high) {
                res = res.multiply(BigInteger.valueOf(i.toLong()))
            }
            return res
        }
        val mid = (low + high) ushr 1
        return factorialProductRange(low, mid).multiply(factorialProductRange(mid + 1, high))
    }

    private fun lgamma(x: Double): Double {
        val p = doubleArrayOf(
            0.99999999999980993, 676.5203681218851, -1259.1392167224028,
            771.32342877765313, -176.61502916214059, 12.507343278686905,
            -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
        )
        var y = x
        if (y < 0.5) {
            val sinVal = sin(PI * y)
            if (abs(sinVal) == 0.0) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
            return ln(PI / (sinVal * exp(lgamma(1.0 - y))))
        }
        y -= 1.0
        var a = p[0]
        val t = y + 7.5
        for (i in 1..8) {
            a += p[i] / (y + i)
        }
        return ln(sqrt(2 * PI) * a) + (y + 0.5) * ln(t) - t
    }

    private fun crPow10(exp: Int): CR {
        if (exp == 0) return CR.ONE
        return if (exp <= DIRECT_POW10_LIMIT) {
            CR.valueOf(BigInteger.TEN.pow(exp))
        } else {
            crBinaryPow(CR_TEN, exp)
        }
    }

    private fun crBinaryPow(base: CR, exponent: Int): CR {
        if (exponent == 0) return CR.ONE
        if (exponent == 1) return base
        var result = CR.ONE
        var current = base
        var e = exponent
        while (e > 0) {
            if ((e and 1) == 1) {
                result = if (result === CR.ONE) current else result.multiply(current)
            }
            e = e ushr 1
            if (e > 0) {
                current = current.multiply(current)
            }
        }
        return result
    }

    private fun boundedIterMsd(cr: CR, minBit: Int): Int {
        var prec = 0
        while (prec > minBit) {
            val appr = cr.get_appr(prec - 1).abs()
            if (appr > BigInteger.ONE) {
                return (prec - 1) + appr.bitLength() - 1
            }
            if (Thread.interrupted() || CR.please_stop) {
                throw CR.AbortedException()
            }
            prec = (prec * 3) / 2 - 16
        }
        val finalAppr = cr.get_appr(minBit - 1).abs()
        return if (finalAppr <= BigInteger.ONE) {
            Int.MIN_VALUE
        } else {
            (minBit - 1) + finalAppr.bitLength() - 1
        }
    }

    private fun ensureNonZeroDivisor(divisor: RealNode) {
        if (divisor.isKnownZero) {
            throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
        }
        val msd = boundedIterMsd(divisor.cr, divisor.zeroSearchBit(minNegativeExp10Hint))
        if (msd == Int.MIN_VALUE) {
            throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
        }
    }

    private fun boundedSignum(node: RealNode): Int {
        if (node.isKnownZero) return 0
        val msd = boundedIterMsd(node.cr, node.zeroSearchBit(minNegativeExp10Hint))
        if (msd == Int.MIN_VALUE) return 0
        return node.cr.signum(msd - 4)
    }

    private fun detectSmallExactInteger(node: RealNode): BigInteger? {
        if (node.isKnownZero) return BigInteger.ZERO
        val actualMsd = boundedIterMsd(node.cr, -32)
        if (actualMsd == Int.MIN_VALUE || actualMsd > COMPACT_EXACT_MAX_BITS) return null
        val appr0 = node.cr.get_appr(0)
        if (appr0.bitLength() > COMPACT_EXACT_MAX_BITS) return null
        for (candidate in listOf(appr0.subtract(BigInteger.ONE), appr0, appr0.add(BigInteger.ONE))) {
            if (candidate.signum() != 0 && node.cr.compareTo(CR.valueOf(candidate), -ZERO_DETECT_BITS) == 0) {
                return candidate
            }
        }
        return null
    }

    private fun safeArgMsdForTrig(arg: RealNode): Int {
        val hint = arg.log2Hint
        if (hint != null && hint > MAX_TRIG_ARG_BITS + 2) {
            val trueMsd = boundedIterMsd(arg.cr, -ZERO_DETECT_BITS)
            return if (trueMsd == Int.MIN_VALUE) 0 else trueMsd
        }
        if (arg.isKnownZero) return Int.MIN_VALUE
        val msd = boundedIterMsd(arg.cr, -ZERO_DETECT_BITS)
        return if (msd == Int.MIN_VALUE) 0 else msd
    }

    private fun exactBigIntLog2(value: BigInteger): Double {
        val absVal = value.abs()
        val bitLen = absVal.bitLength()
        if (bitLen == 0) return -1000.0
        val shift = (bitLen - 53).coerceAtLeast(0)
        val mant = absVal.shiftRight(shift).toDouble()
        return shift.toDouble() + ln(mant) / LN_2_DOUBLE
    }

    private fun safeLog2Abs(node: RealNode): Double {
        if (node.isKnownZero) return -1000.0
        if (node.exactInt != null) {
            return exactBigIntLog2(node.exactInt)
        }
        val msd = boundedIterMsd(node.cr, node.zeroSearchBit(minNegativeExp10Hint))
        if (msd == Int.MIN_VALUE) return -1000.0
        val prec = msd - 52
        val scaled = node.cr.get_appr(prec).abs()
        if (scaled.signum() == 0) return msd.toDouble()
        return prec.toDouble() + exactBigIntLog2(scaled)
    }

    private fun boundedDoubleFromSmallCR(cr: CR, sign: Int): Double {
        val absCR = if (sign < 0) cr.negate() else cr
        val scaled = absCR.get_appr(-64)
        val bitLen = scaled.bitLength()
        val shift = (bitLen - 53).coerceAtLeast(0)
        val mant = scaled.shiftRight(shift).toDouble()
        val mag = Math.scalb(mant, shift - 64)
        return if (sign < 0) -mag else mag
    }

    private fun estimateLnLog2Hint(arg: RealNode): Int? {
        val h = arg.log2Hint ?: return 4
        if (abs(h) <= 1) return 2
        val approxAbs = abs(h.toDouble()) * LN_2_DOUBLE
        return if (approxAbs < 1.0) 0 else (kotlin.math.log2(approxAbs).roundToInt() + 1)
    }

    private fun keepCompactInt(bi: BigInteger): BigInteger? {
        return if (bi.bitLength() <= COMPACT_EXACT_MAX_BITS) bi else null
    }

    private fun combineAddLog2Hints(a: Int?, b: Int?): Int? {
        if (a == null || b == null) return null
        return maxOf(a, b) + 1
    }

    private fun safeAddInt(a: Int, b: Int): Int {
        return (a.toLong() + b.toLong()).coerceIn(-MAX_CR_SAFE_BITS.toLong() * 2, MAX_CR_SAFE_BITS.toLong() * 2).toInt()
    }

    private fun safeSubInt(a: Int, b: Int): Int {
        return (a.toLong() - b.toLong()).coerceIn(-MAX_CR_SAFE_BITS.toLong() * 2, MAX_CR_SAFE_BITS.toLong() * 2).toInt()
    }

    private fun trackMinExp10FromLog2(log2Val: Int) {
        val exp10 = (log2Val.toDouble() / LOG2_10).roundToInt()
        trackMinExp10(exp10)
    }

    private fun trackMinExp10(exp10: Int) {
        if (exp10 < minNegativeExp10Hint) {
            minNegativeExp10Hint = (exp10 - 20).coerceAtLeast(-MAX_SAFE_EXP10.toInt() - 20)
        }
    }

    private fun mapCRArithmeticException(e: ArithmeticException): CalculatorMathException {
        val msg = e.message?.lowercase().orEmpty()
        return when {
            msg.contains("divide") || msg.contains("zero") ->
                CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
            msg.contains("overflow") || msg.contains("infinite") ->
                CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            else ->
                CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
    }

    companion object {
        const val CR_EVAL_PRECISION_DIGITS = 50
        val CR_ROUND_MC: MathContext = MathContext(42, RoundingMode.HALF_UP)

        private const val ZERO_DETECT_BITS = 320
        private const val COMPACT_EXACT_MAX_BITS = 256
        private const val MAX_POWER_EXPONENT = 99_999
        private const val MAX_CR_SAFE_BITS = 350_000
        private const val MAX_TRANSCENDENTAL_POW_BITS = 32_768
        private const val DIRECT_EXACT_INT_MAX_BITS = MAX_CR_SAFE_BITS
        private const val DIRECT_POW10_LIMIT = 100_000
        private const val MAX_FACTORIAL = 9999
        private const val MAX_SAFE_EXP10 = 100_000L
        private const val MAX_TRIG_ARG_BITS = 128
        internal const val MAX_EXPRESSION_LENGTH = 32_768
        private const val MAX_RECURSION_DEPTH = 96
        private const val MAX_GRAPH_DEPTH = 128
        // Bound cumulative allocation for expressions containing many huge exact operands.
        private const val MAX_LARGE_INTEGER_BITS = 8_000_000L
        private const val FUNCTION_GRAPH_DEPTH = 8
        private const val POWER_GRAPH_DEPTH = 20
        private const val LOG2_10 = 3.321928094887362
        private const val LN_2_DOUBLE = 0.6931471805599453

        private val BIG_180 = BigInteger.valueOf(180)
        private val BIG_360 = BigInteger.valueOf(360)
        private val BIG_MAX_FACTORIAL = BigInteger.valueOf(MAX_FACTORIAL.toLong())
        private val BIG_MAX_POWER_EXPONENT = BigInteger.valueOf(MAX_POWER_EXPONENT.toLong())

        private val CR_TEN = CR.valueOf(10)
        private val CR_180 = CR.valueOf(180)
        private val CR_HALF = CR.valueOf(2).inverse()
        private val CR_ONE_HUNDREDTH = CR.valueOf(100).inverse()
        private val CR_HALF_PI = CR.PI.shiftRight(1)
        private val CR_NEG_ONE = CR.ONE.negate()
        private val CR_E = CR.ONE.exp()
        private val CR_LN10 = CR_TEN.ln()
        private val CR_MAX_FACTORIAL = CR.valueOf(MAX_FACTORIAL)
        private val CR_MAX_POWER_EXPONENT = CR.valueOf(MAX_POWER_EXPONENT)

        private val KNOWN_FUNCTIONS = setOf(
            "sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "sqrt"
        )

        private val HEAVY_EXPONENT_REGEX = Regex("""(?:\^\s*\(?\s*|[eE])[+-]?\d{4,}""")

        private val SINGLE_NUMBER_REGEX = Regex(
            """^-?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:(?<=[0-9])[eE][+-]?[0-9]+)?$"""
        )

        /**
         * Returns true if [expression] represents a single standalone numeric literal
         * (including scientific notation such as "2.84625968e+35655" or "8.94552227e21"),
         * rather than a multi-token expression or Euler constant ("2e", "e").
         */
        fun isSingleNumericLiteral(expression: String): Boolean {
            if (expression.isBlank()) return false
            val normalized = ExpressionFormatter.normalizeForEvaluation(expression)
            return SINGLE_NUMBER_REGEX.matches(normalized)
        }

        /**
         * Identifies potentially heavy arbitrary-precision constructive real evaluations
         * (such as extreme exponents `10^99999`) that should run off the UI thread.
         */
        fun isHeavyExpression(expression: String): Boolean {
            if (expression.length > 120) return true
            return '!' in expression || HEAVY_EXPONENT_REGEX.containsMatchIn(expression)
        }

        /**
         * Evaluates a constructive real [cr] lazily to [precisionDigits] significant decimal digits
         * using [CR.toStringFloatRep] without expanding giant intermediate integer strings in memory,
         * and returns a rounded [BigDecimal] suitable for display formatting and width fitting.
         */
        fun crToBigDecimal(
            cr: CR,
            precisionDigits: Int = CR_EVAL_PRECISION_DIGITS,
            zeroThresholdExp10: Int = ConstructiveResult.DEFAULT_ZERO_THRESHOLD_EXP10,
            roundingContext: MathContext = CR_ROUND_MC
        ): BigDecimal {
            val safeDigits = precisionDigits.coerceIn(10, 80)
            val safeZeroM = zeroThresholdExp10.coerceIn(-MAX_SAFE_EXP10.toInt() - 100, -30)
            val rep: StringFloatRep = cr.toStringFloatRep(safeDigits, 10, safeZeroM)
            if (rep.sign == 0 || rep.mantissa == "0") {
                return BigDecimal.ZERO
            }
            val signedMantissa = if (rep.sign < 0) "-${rep.mantissa}" else rep.mantissa
            val scale = rep.mantissa.length - rep.exponent
            return BigDecimal(BigInteger(signedMantissa), scale).round(roundingContext)
        }
    }
}
