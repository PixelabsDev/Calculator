package com.example.calculator

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class MathErrorType {
    DIVIDE_BY_ZERO,
    UNDEFINED,
    VALUE_TOO_LARGE,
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
 * High-performance arbitrary-precision mathematical expression parser for both basic and
 * scientific operations.
 *
 * Uses a dedicated lexer/tokenizer that cleanly distinguishes scientific notation exponents
 * (e.g., "8.94552227e21", "2.84625968e+35655", "1.5e-5") from Euler's constant ('e'),
 * evaluates arithmetic and integer powers with 50-digit BigDecimal precision, and computes
 * factorials up to 9999! across tiered exact (Long / BigInteger) and logarithmic Stirling paths.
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

    private var tokens: List<Token> = emptyList()
    private var tokenIndex: Int = 0
    private var recursionDepth: Int = 0

    fun evaluate(expression: String): Double {
        val bd = evaluateBigDecimal(expression)
        val asDouble = bd.toDouble()
        if (asDouble.isNaN()) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        if (asDouble.isInfinite()) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        return asDouble
    }

    fun evaluateBigDecimal(expression: String): BigDecimal {
        if (expression.isBlank()) return BigDecimal.ZERO

        var normalized = ExpressionFormatter.normalizeForEvaluation(expression)
        if (normalized.isEmpty()) return BigDecimal.ZERO

        // Auto-balance missing trailing parentheses if user left them open
        val openCount = normalized.count { it == '(' }
        val closeCount = normalized.count { it == ')' }
        if (openCount > closeCount) {
            normalized += ")".repeat(openCount - closeCount)
        }

        tokens = tokenize(normalized)
        if (tokens.isEmpty()) return BigDecimal.ZERO

        validateTokenSyntax(tokens)

        tokenIndex = 0
        recursionDepth = 0

        val result = parseExpression()
        if (tokenIndex < tokens.size) {
            throw CalculatorFormatException()
        }

        checkMagnitude(result)
        return result
    }

    private fun tokenize(expr: String): List<Token> {
        val out = ArrayList<Token>(expr.length)
        var i = 0
        val len = expr.length

        while (i < len) {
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
                    // Consume [eE][+-]?[0-9]+ as scientific exponent ONLY when immediately
                    // preceded by a digit (0-9) and followed by optional sign and >= 1 digit.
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
                    out.add(Token.NumberToken(expr.substring(start, i)))
                }
                c == 'e' || c == 'E' -> {
                    // Not consumed by a preceding number -> independent Euler's constant operand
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

    /**
     * Validates token adjacency (rejecting malformed binary pairs such as "5+-5", "5++5",
     * "8×÷2", empty "()", trailing operators) while preserving valid single-token scientific
     * literals (such as "2.84625968e+35655" and "1.5e-5") and valid unary minus after
     * '(', '*', '/', '^', '√', or at start of expression.
     */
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
                prev is Token.BinaryOpToken -> { // '*', '/', '^'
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
        if (recursionDepth >= MAX_RECURSION_DEPTH) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Expression too complex")
        }
        recursionDepth++
        return try {
            block()
        } finally {
            recursionDepth--
        }
    }

    // Expression -> Term ( ('+' | '-') Term )*
    private fun parseExpression(): BigDecimal = withRecursionGuard {
        var x = parseTerm()
        while (true) {
            when {
                eatBinaryOp('+') -> {
                    x = x.add(parseTerm(), INTERNAL_MC)
                    checkMagnitude(x)
                }
                eatBinaryOp('-') -> {
                    x = x.subtract(parseTerm(), INTERNAL_MC)
                    checkMagnitude(x)
                }
                else -> return@withRecursionGuard x
            }
        }
        x
    }

    // Term -> Factor ( ('*' | '/') Factor | [implicit] Factor )*
    private fun parseTerm(): BigDecimal {
        var x = parseFactor()
        while (true) {
            when {
                eatBinaryOp('*') -> {
                    x = x.multiply(parseFactor(), INTERNAL_MC)
                    checkMagnitude(x)
                }
                eatBinaryOp('/') -> {
                    val divisor = parseFactor()
                    if (divisor.compareTo(BigDecimal.ZERO) == 0) {
                        throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
                    }
                    x = x.divide(divisor, INTERNAL_MC)
                    checkMagnitude(x)
                }
                isNextFactorStart() -> {
                    x = x.multiply(parseFactor(), INTERNAL_MC)
                    checkMagnitude(x)
                }
                else -> return x
            }
        }
    }

    // Factor -> '-'? UnsignedFactor
    private fun parseFactor(): BigDecimal {
        if (eatBinaryOp('-')) {
            return parseUnsignedFactor().negate()
        }
        return parseUnsignedFactor()
    }

    // UnsignedFactor -> ( Number | Constant | '(' Expression ')' | Function '(' Expression ')' ) PostOps*
    private fun parseUnsignedFactor(): BigDecimal {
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
                if (tok.symbol == "π") PI_BD else E_BD
            }
            is Token.SqrtSymbolToken -> {
                tokenIndex++
                val arg = parseFunctionArgument()
                bigSqrt(arg)
            }
            is Token.NumberToken -> {
                tokenIndex++
                parseNumberLiteral(tok.raw)
            }
            is Token.FunctionToken -> {
                tokenIndex++
                val arg = parseFunctionArgument()
                evaluateFunction(tok.name, arg)
            }
            else -> throw CalculatorFormatException()
        }
        return parsePercentageAndFactorialAndPower(base)
    }

    private fun parseFunctionArgument(): BigDecimal {
        return if (eatLeftParen()) {
            val inner = parseExpression()
            if (!eatRightParen()) throw CalculatorFormatException()
            inner
        } else {
            parseFactor()
        }
    }

    private fun parsePercentageAndFactorialAndPower(initial: BigDecimal): BigDecimal {
        var x = initial
        while (true) {
            when {
                eatPostfixOp('%') -> {
                    x = x.multiply(ONE_HUNDREDTH_BD, INTERNAL_MC)
                }
                eatPostfixOp('!') -> {
                    x = factorial(x)
                }
                eatBinaryOp('^') -> {
                    val exponent = parseFactor()
                    x = powBigDecimal(x, exponent)
                }
                else -> return x
            }
        }
    }

    private fun parseNumberLiteral(raw: String): BigDecimal {
        val expIndex = raw.indexOfAny(charArrayOf('e', 'E'))
        if (expIndex >= 0) {
            val expStr = raw.substring(expIndex + 1)
            val expLong = expStr.toLongOrNull()
            if (expLong == null || expLong > MAX_ABS_EXP_DIGITS) {
                if (expStr.startsWith("-")) return BigDecimal.ZERO
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            if (expLong < -MAX_ABS_EXP_DIGITS) {
                return BigDecimal.ZERO
            }
        }
        return try {
            val bd = BigDecimal(raw, INTERNAL_MC)
            checkMagnitude(bd)
            bd
        } catch (_: NumberFormatException) {
            throw CalculatorFormatException()
        }
    }

    private fun evaluateFunction(func: String, arg: BigDecimal): BigDecimal {
        return when (func) {
            "sqrt" -> bigSqrt(arg)
            "sin" -> evalSin(arg)
            "cos" -> evalCos(arg)
            "tan" -> evalTan(arg)
            "asin" -> evalAsin(arg)
            "acos" -> evalAcos(arg)
            "atan" -> evalAtan(arg)
            "ln" -> {
                if (arg.compareTo(BigDecimal.ZERO) <= 0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                bigLn(arg).round(INTERNAL_MC)
            }
            "log" -> {
                if (arg.compareTo(BigDecimal.ZERO) <= 0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                bigLn(arg).divide(LN_10_BD, INTERNAL_MC)
            }
            else -> throw CalculatorFormatException()
        }
    }

    private fun reduceDegrees(arg: BigDecimal): BigDecimal {
        if (arg.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
        if (decimalExponent(arg) > MAX_TRIG_ARG_EXP) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        var rem = arg.remainder(BD_360, INTERNAL_MC)
        if (rem.compareTo(BigDecimal.ZERO) < 0) {
            rem = rem.add(BD_360, INTERNAL_MC)
        }
        if (rem.compareTo(BD_360) >= 0) {
            rem = rem.subtract(BD_360, INTERNAL_MC)
        }
        return rem
    }

    private fun reduceRadians(arg: BigDecimal): BigDecimal {
        if (arg.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
        if (decimalExponent(arg) > MAX_TRIG_ARG_EXP) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        var rem = arg.remainder(TWO_PI_BD, INTERNAL_MC)
        if (rem.compareTo(PI_BD) > 0) {
            rem = rem.subtract(TWO_PI_BD, INTERNAL_MC)
        } else if (rem.compareTo(NEG_PI_BD) < 0) {
            rem = rem.add(TWO_PI_BD, INTERNAL_MC)
        }
        return rem
    }

    private fun approxEqual(a: BigDecimal, b: BigDecimal, tol: BigDecimal = TRIG_ZERO_TOL): Boolean {
        return a.subtract(b, INTERNAL_MC).abs() < tol
    }

    private fun evalSin(arg: BigDecimal): BigDecimal {
        return if (isRadMode) {
            val rem = reduceRadians(arg)
            val absRem = rem.abs()
            when {
                absRem < TRIG_ZERO_TOL || approxEqual(absRem, PI_BD) -> BigDecimal.ZERO
                approxEqual(rem, HALF_PI_BD) -> BigDecimal.ONE
                approxEqual(rem, NEG_HALF_PI_BD) -> BigDecimal.ONE.negate()
                absRem < SMALL_ANGLE_RAD -> rem
                else -> roundTrigDouble(sin(rem.toDouble()))
            }
        } else {
            val deg = reduceDegrees(arg)
            when {
                approxEqual(deg, BigDecimal.ZERO) || approxEqual(deg, BD_180) || approxEqual(deg, BD_360) -> BigDecimal.ZERO
                approxEqual(deg, BD_90) -> BigDecimal.ONE
                approxEqual(deg, BD_270) -> BigDecimal.ONE.negate()
                approxEqual(deg, BD_30) || approxEqual(deg, BD_150) -> HALF_BD
                approxEqual(deg, BD_210) || approxEqual(deg, BD_330) -> HALF_BD.negate()
                else -> {
                    val rad = deg.multiply(PI_BD, INTERNAL_MC).divide(BD_180, INTERNAL_MC)
                    if (rad.abs() < SMALL_ANGLE_RAD) rad else roundTrigDouble(sin(rad.toDouble()))
                }
            }
        }
    }

    private fun evalCos(arg: BigDecimal): BigDecimal {
        return if (isRadMode) {
            val rem = reduceRadians(arg)
            val absRem = rem.abs()
            when {
                approxEqual(absRem, HALF_PI_BD) -> BigDecimal.ZERO
                absRem < TRIG_ZERO_TOL -> BigDecimal.ONE
                approxEqual(absRem, PI_BD) -> BigDecimal.ONE.negate()
                absRem < SMALL_ANGLE_RAD -> BigDecimal.ONE
                else -> roundTrigDouble(cos(rem.toDouble()))
            }
        } else {
            val deg = reduceDegrees(arg)
            when {
                approxEqual(deg, BD_90) || approxEqual(deg, BD_270) -> BigDecimal.ZERO
                approxEqual(deg, BigDecimal.ZERO) || approxEqual(deg, BD_360) -> BigDecimal.ONE
                approxEqual(deg, BD_180) -> BigDecimal.ONE.negate()
                approxEqual(deg, BD_60) || approxEqual(deg, BD_300) -> HALF_BD
                approxEqual(deg, BD_120) || approxEqual(deg, BD_240) -> HALF_BD.negate()
                else -> {
                    val rad = deg.multiply(PI_BD, INTERNAL_MC).divide(BD_180, INTERNAL_MC)
                    if (rad.abs() < SMALL_ANGLE_RAD) BigDecimal.ONE else roundTrigDouble(cos(rad.toDouble()))
                }
            }
        }
    }

    private fun evalTan(arg: BigDecimal): BigDecimal {
        return if (isRadMode) {
            val rem = reduceRadians(arg)
            val absRem = rem.abs()
            if (approxEqual(absRem, HALF_PI_BD)) {
                throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
            }
            when {
                absRem < TRIG_ZERO_TOL || approxEqual(absRem, PI_BD) -> BigDecimal.ZERO
                approxEqual(rem, QUARTER_PI_BD) || approxEqual(rem, NEG_THREE_QUARTER_PI_BD) -> BigDecimal.ONE
                approxEqual(rem, NEG_QUARTER_PI_BD) || approxEqual(rem, THREE_QUARTER_PI_BD) -> BigDecimal.ONE.negate()
                absRem < SMALL_ANGLE_RAD -> rem
                else -> roundTrigDouble(tan(rem.toDouble()))
            }
        } else {
            val deg = reduceDegrees(arg)
            val mod180 = deg.remainder(BD_180, INTERNAL_MC)
            if (approxEqual(mod180, BD_90)) {
                throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
            }
            when {
                approxEqual(mod180, BigDecimal.ZERO) || approxEqual(mod180, BD_180) -> BigDecimal.ZERO
                approxEqual(mod180, BD_45) -> BigDecimal.ONE
                approxEqual(mod180, BD_135) -> BigDecimal.ONE.negate()
                else -> {
                    val rad = deg.multiply(PI_BD, INTERNAL_MC).divide(BD_180, INTERNAL_MC)
                    if (rad.abs() < SMALL_ANGLE_RAD) rad else roundTrigDouble(tan(rad.toDouble()))
                }
            }
        }
    }

    private fun clampUnitArg(arg: BigDecimal): Double {
        var clamped = arg
        if (clamped > BigDecimal.ONE && clamped <= UNIT_CLAMP_MAX) {
            clamped = BigDecimal.ONE
        }
        if (clamped < BigDecimal.ONE.negate() && clamped >= UNIT_CLAMP_MIN) {
            clamped = BigDecimal.ONE.negate()
        }
        if (clamped < BigDecimal.ONE.negate() || clamped > BigDecimal.ONE) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        return clamped.toDouble()
    }

    private fun evalAsin(arg: BigDecimal): BigDecimal {
        val d = clampUnitArg(arg)
        if (!isRadMode) {
            if (d == 0.0) return BigDecimal.ZERO
            if (d == 1.0) return BD_90
            if (d == -1.0) return BD_90.negate()
            if (arg.compareTo(HALF_BD) == 0) return BD_30
            if (arg.compareTo(HALF_BD.negate()) == 0) return BD_30.negate()
        } else {
            if (d == 0.0) return BigDecimal.ZERO
            if (d == 1.0) return HALF_PI_BD
            if (d == -1.0) return NEG_HALF_PI_BD
        }
        val res = asin(d)
        return roundTrigDouble(if (isRadMode) res else Math.toDegrees(res))
    }

    private fun evalAcos(arg: BigDecimal): BigDecimal {
        val d = clampUnitArg(arg)
        if (!isRadMode) {
            if (d == 1.0) return BigDecimal.ZERO
            if (d == 0.0) return BD_90
            if (d == -1.0) return BD_180
            if (arg.compareTo(HALF_BD) == 0) return BD_60
            if (arg.compareTo(HALF_BD.negate()) == 0) return BD_120
        } else {
            if (d == 1.0) return BigDecimal.ZERO
            if (d == 0.0) return HALF_PI_BD
            if (d == -1.0) return PI_BD
        }
        val res = acos(d)
        return roundTrigDouble(if (isRadMode) res else Math.toDegrees(res))
    }

    private fun evalAtan(arg: BigDecimal): BigDecimal {
        if (arg.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
        if (arg.compareTo(BigDecimal.ONE) == 0) {
            return if (isRadMode) QUARTER_PI_BD else BD_45
        }
        if (arg.compareTo(BigDecimal.ONE.negate()) == 0) {
            return if (isRadMode) NEG_QUARTER_PI_BD else BD_45.negate()
        }
        val exp10 = decimalExponent(arg)
        if (exp10 > 25L) {
            val limit = if (isRadMode) HALF_PI_BD else BD_90
            return if (arg.signum() < 0) limit.negate() else limit
        }
        if (arg.abs() < SMALL_ANGLE_RAD) {
            return if (isRadMode) arg else arg.multiply(BD_180, INTERNAL_MC).divide(PI_BD, INTERNAL_MC)
        }
        val res = atan(arg.toDouble())
        return roundTrigDouble(if (isRadMode) res else Math.toDegrees(res))
    }

    private fun roundTrigDouble(value: Double): BigDecimal {
        if (value.isNaN()) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        if (value.isInfinite()) throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        return BigDecimal(value, TRIG_MC)
    }

    private fun bigSqrt(x: BigDecimal): BigDecimal {
        if (x.compareTo(BigDecimal.ZERO) < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        if (x.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO

        checkMagnitude(x)
        val exp10 = decimalExponent(x)
        val evenShift = if (exp10 % 2L == 0L) exp10 else exp10 - 1L
        val norm = x.movePointLeft(evenShift.toInt())
        val initialDouble = sqrt(norm.toDouble())

        var guess = BigDecimal.valueOf(initialDouble)
        val mc = SQRT_MC
        repeat(4) {
            guess = guess.add(norm.divide(guess, mc), mc).multiply(HALF_BD, mc)
        }
        return guess.movePointRight((evenShift / 2L).toInt()).round(INTERNAL_MC)
    }

    private fun powBigDecimal(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        val expSign = exponent.signum()
        val baseSign = base.signum()

        if (expSign == 0) return BigDecimal.ONE
        if (baseSign == 0) {
            if (expSign < 0) {
                throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
            }
            return BigDecimal.ZERO
        }
        if (base.compareTo(BigDecimal.ONE) == 0) return BigDecimal.ONE

        val isIntExp = isExactInteger(exponent)
        if (base.compareTo(BigDecimal.ONE.negate()) == 0) {
            if (!isIntExp) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
            return if (isEvenInteger(exponent)) BigDecimal.ONE else BigDecimal.ONE.negate()
        }

        if (baseSign < 0 && !isIntExp) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }

        // Exact integer exponent path using arbitrary-precision binary exponentiation
        if (isIntExp) {
            val expSci = decimalExponent(exponent)
            if (expSci <= 9L) {
                val longExp = exponent.stripTrailingZeros().longValueExact()
                if (longExp in -MAX_INT_POW..MAX_INT_POW) {
                    val intExp = longExp.toInt()
                    val absExp = abs(intExp)
                    val estLog10 = absExp.toDouble() * estimateLog10Abs(base)
                    if (intExp > 0 && estLog10 > MAX_ABS_EXP_DIGITS) {
                        throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
                    }
                    if (intExp > 0 && estLog10 < -MAX_ABS_EXP_DIGITS) {
                        return BigDecimal.ZERO
                    }
                    if (intExp < 0 && estLog10 > MAX_ABS_EXP_DIGITS) {
                        return BigDecimal.ZERO
                    }
                    if (intExp < 0 && estLog10 < -MAX_ABS_EXP_DIGITS) {
                        throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
                    }
                    val positivePower = base.pow(absExp, INTERNAL_MC)
                    val result = if (intExp < 0) {
                        if (positivePower.compareTo(BigDecimal.ZERO) == 0) {
                            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
                        }
                        BigDecimal.ONE.divide(positivePower, INTERNAL_MC)
                    } else {
                        positivePower
                    }
                    checkMagnitude(result)
                    return result
                }
            }
            // Huge integer exponent (> 10^9)
            val gtOne = base.abs() > BigDecimal.ONE
            return if ((gtOne && expSign > 0) || (!gtOne && expSign < 0)) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            } else {
                BigDecimal.ZERO
            }
        }

        // Exact high-precision square root path for x^(±0.5)
        if (exponent.compareTo(HALF_BD) == 0) {
            return bigSqrt(base)
        }
        if (exponent.compareTo(HALF_BD.negate()) == 0) {
            val s = bigSqrt(base)
            return BigDecimal.ONE.divide(s, INTERNAL_MC)
        }

        // General positive real power: base^exponent = exp(exponent * ln(base))
        val lnBase = bigLn(base)
        val prod = exponent.multiply(lnBase, LN_MC)
        return bigExp(prod)
    }

    /**
     * Computes ln(x) for x > 0 to ~45 significant decimal digits via base-10/base-2 range
     * reduction followed by artanh series: ln(m) = 2 * sum_{k>=0} u^(2k+1)/(2k+1), u=(m-1)/(m+1).
     */
    private fun bigLn(x: BigDecimal): BigDecimal {
        if (x.compareTo(BigDecimal.ONE) == 0) return BigDecimal.ZERO

        var m = x
        var exp10 = 0L
        var p2 = 0L

        if (m < LN_LOWER || m > LN_UPPER) {
            exp10 = decimalExponent(m)
            m = m.movePointLeft(exp10.toInt())
            while (m > LN_UPPER) {
                m = m.multiply(HALF_BD, LN_MC)
                p2++
            }
            while (m < LN_LOWER) {
                m = m.multiply(TWO_BD, LN_MC)
                p2--
            }
        }

        val u = m.subtract(BigDecimal.ONE, LN_MC).divide(m.add(BigDecimal.ONE, LN_MC), LN_MC)
        val u2 = u.multiply(u, LN_MC)
        var term = u
        var sum = u
        var denom = 3L
        for (iter in 0 until 64) {
            term = term.multiply(u2, LN_MC)
            val delta = term.divide(BigDecimal.valueOf(denom), LN_MC)
            if (delta.compareTo(BigDecimal.ZERO) == 0 || decimalExponent(delta) < -48L) break
            sum = sum.add(delta, LN_MC)
            denom += 2L
        }
        var lnRes = sum.multiply(TWO_BD, LN_MC)
        if (p2 != 0L) {
            lnRes = lnRes.add(BigDecimal.valueOf(p2).multiply(LN_2_BD, LN_MC), LN_MC)
        }
        if (exp10 != 0L) {
            lnRes = lnRes.add(BigDecimal.valueOf(exp10).multiply(LN_10_BD, LN_MC), LN_MC)
        }
        return lnRes
    }

    /**
     * Computes exp(x) to ~45 significant decimal digits via mod-ln(10) splitting,
     * repeated halving/squaring (6 steps), and Taylor series.
     */
    private fun bigExp(x: BigDecimal): BigDecimal {
        if (x.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ONE

        if (decimalExponent(x) > 8L) {
            if (x.signum() > 0) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            return BigDecimal.ZERO
        }

        val log10Val = x.divide(LN_10_BD, LN_MC)
        val approxLog10 = log10Val.toDouble()
        if (approxLog10 > MAX_ABS_EXP_DIGITS) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        if (approxLog10 < -MAX_ABS_EXP_DIGITS) {
            return BigDecimal.ZERO
        }

        // Safely extract integer floor of log10Val without calling toBigInteger on huge numbers
        // (approxLog10 is bounded within ±10_000_000, so log10Val has at most 8 integer digits)
        var exp10Long = log10Val.setScale(0, RoundingMode.FLOOR).longValueExact()
        var frac = log10Val.subtract(BigDecimal.valueOf(exp10Long), LN_MC)
        if (frac.signum() < 0) {
            exp10Long -= 1L
            frac = frac.add(BigDecimal.ONE, LN_MC)
        } else if (frac >= BigDecimal.ONE) {
            exp10Long += 1L
            frac = frac.subtract(BigDecimal.ONE, LN_MC)
        }

        if (exp10Long > MAX_ABS_EXP_DIGITS) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        if (exp10Long < -MAX_ABS_EXP_DIGITS) {
            return BigDecimal.ZERO
        }

        if (frac.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE.movePointRight(exp10Long.toInt())
        }

        val r = frac.multiply(LN_10_BD, LN_MC)
        // Halve r 6 times (div by 64) so Taylor series converges rapidly
        val s = r.divide(BD_64, LN_MC)
        var term = BigDecimal.ONE
        var sum = BigDecimal.ONE
        for (k in 1..40) {
            term = term.multiply(s, LN_MC).divide(BigDecimal.valueOf(k.toLong()), LN_MC)
            sum = sum.add(term, LN_MC)
            if (term.compareTo(BigDecimal.ZERO) == 0 || decimalExponent(term) < -48L) break
        }
        repeat(6) {
            sum = sum.multiply(sum, LN_MC)
        }
        return sum.movePointRight(exp10Long.toInt()).round(INTERNAL_MC)
    }

    /**
     * Tiered Factorial Engine (up to 9999!):
     * - Tier 1 (0 <= n <= 20): Fast exact 64-bit Long arithmetic.
     * - Tier 2 (21 <= n <= 170): Arbitrary-precision BigInteger -> exact BigDecimal.
     * - Tier 3 (171 <= n <= 9999): Logarithmic Stirling series in 48-digit BigDecimal
     *   (23+ exact digits at n=171, 39+ exact digits at n=9999).
     */
    private fun factorial(n: BigDecimal): BigDecimal {
        if (n.signum() < 0) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }
        if (decimalExponent(n) > 4L) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }

        if (isExactInteger(n)) {
            if (n > BD_MAX_FACTORIAL) {
                throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
            }
            val nInt = n.stripTrailingZeros().intValueExact()

            // Tier 1: exact Long (0! .. 20!)
            if (nInt <= 20) {
                var res = 1L
                for (i in 2..nInt) {
                    res *= i.toLong()
                }
                return BigDecimal.valueOf(res)
            }

            // Tier 2: exact BigInteger (21! .. 170!)
            if (nInt <= 170) {
                var res = BigInteger.ONE
                for (i in 2..nInt) {
                    res = res.multiply(BigInteger.valueOf(i.toLong()))
                }
                return BigDecimal(res)
            }

            // Tier 3: Logarithmic Stirling series (171! .. 9999!)
            val nBd = BigDecimal.valueOf(nInt.toLong())
            val nInv = BigDecimal.ONE.divide(nBd, LN_MC)
            val nInv2 = nInv.multiply(nInv, LN_MC)
            val nInv3 = nInv.multiply(nInv2, LN_MC)
            val nInv5 = nInv3.multiply(nInv2, LN_MC)
            val nInv7 = nInv5.multiply(nInv2, LN_MC)

            val correction = nInv.divide(BD_12, LN_MC)
                .subtract(nInv3.divide(BD_360, LN_MC), LN_MC)
                .add(nInv5.divide(BD_1260, LN_MC), LN_MC)
                .subtract(nInv7.divide(BD_1680, LN_MC), LN_MC)

            val lnFact = nBd.add(HALF_BD, LN_MC)
                .multiply(bigLn(nBd), LN_MC)
                .subtract(nBd, LN_MC)
                .add(HALF_LN_2PI_BD, LN_MC)
                .add(correction, LN_MC)

            return bigExp(lnFact)
        }

        // Positive non-integer factorial -> Lanczos Gamma(n + 1)
        if (n > BD_MAX_FACTORIAL) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
        val lnGamma = lgamma(n.toDouble() + 1.0)
        return bigExp(BigDecimal.valueOf(lnGamma))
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

    private fun isExactInteger(value: BigDecimal): Boolean {
        if (value.compareTo(BigDecimal.ZERO) == 0) return true
        return value.stripTrailingZeros().scale() <= 0
    }

    private fun isEvenInteger(value: BigDecimal): Boolean {
        val stripped = value.stripTrailingZeros()
        if (stripped.compareTo(BigDecimal.ZERO) == 0) return true
        if (stripped.scale() < 0) return true // Multiple of 10 -> always even
        return !stripped.unscaledValue().testBit(0)
    }

    private fun decimalExponent(value: BigDecimal): Long {
        if (value.compareTo(BigDecimal.ZERO) == 0) return Long.MIN_VALUE
        return value.precision().toLong() - value.scale().toLong() - 1L
    }

    private fun estimateLog10Abs(value: BigDecimal): Double {
        if (value.compareTo(BigDecimal.ZERO) == 0) return Double.NEGATIVE_INFINITY
        val exp10 = decimalExponent(value)
        val mant = value.abs().movePointLeft(exp10.toInt()).toDouble()
        return kotlin.math.log10(mant) + exp10.toDouble()
    }

    private fun checkMagnitude(value: BigDecimal) {
        if (value.compareTo(BigDecimal.ZERO) == 0) return
        val exp10 = decimalExponent(value)
        if (exp10 > MAX_ABS_EXP_DIGITS) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }
    }

    companion object {
        val INTERNAL_MC: MathContext = MathContext(50, RoundingMode.HALF_UP)
        private val LN_MC: MathContext = MathContext(48, RoundingMode.HALF_UP)
        private val SQRT_MC: MathContext = MathContext(60, RoundingMode.HALF_UP)
        private val TRIG_MC: MathContext = MathContext(15, RoundingMode.HALF_UP)

        private const val MAX_FACTORIAL = 9999
        private const val MAX_ABS_EXP_DIGITS = 10_000_000L
        private const val MAX_INT_POW = 999_999_999L
        private const val MAX_TRIG_ARG_EXP = 35L
        private const val MAX_RECURSION_DEPTH = 256

        private val KNOWN_FUNCTIONS = setOf(
            "sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "sqrt"
        )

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

        private val PI_BD = BigDecimal(
            "3.1415926535897932384626433832795028841971693993751058209749445923"
        )
        private val E_BD = BigDecimal(
            "2.7182818284590452353602874713526624977572470936999595749669676277"
        )
        private val LN_2_BD = BigDecimal(
            "0.6931471805599453094172321214581765680755001343602552541206800095"
        )
        private val LN_10_BD = BigDecimal(
            "2.3025850929940456840179914546843642076011014886287729760333279010"
        )
        private val HALF_LN_2PI_BD = BigDecimal(
            "0.9189385332046727417803297364056176398613974736377834128171515405"
        )

        private val TWO_BD = BigDecimal(2)
        private val HALF_BD = BigDecimal("0.5")
        private val ONE_HUNDREDTH_BD = BigDecimal("0.01")
        private val LN_LOWER = BigDecimal("0.7")
        private val LN_UPPER = BigDecimal("1.4")

        private val TWO_PI_BD = PI_BD.multiply(TWO_BD)
        private val NEG_PI_BD = PI_BD.negate()
        private val HALF_PI_BD = PI_BD.multiply(HALF_BD)
        private val NEG_HALF_PI_BD = HALF_PI_BD.negate()
        private val QUARTER_PI_BD = HALF_PI_BD.multiply(HALF_BD)
        private val NEG_QUARTER_PI_BD = QUARTER_PI_BD.negate()
        private val THREE_QUARTER_PI_BD = QUARTER_PI_BD.multiply(BigDecimal(3))
        private val NEG_THREE_QUARTER_PI_BD = THREE_QUARTER_PI_BD.negate()

        private val BD_12 = BigDecimal(12)
        private val BD_30 = BigDecimal(30)
        private val BD_45 = BigDecimal(45)
        private val BD_60 = BigDecimal(60)
        private val BD_64 = BigDecimal(64)
        private val BD_90 = BigDecimal(90)
        private val BD_120 = BigDecimal(120)
        private val BD_135 = BigDecimal(135)
        private val BD_150 = BigDecimal(150)
        private val BD_180 = BigDecimal(180)
        private val BD_210 = BigDecimal(210)
        private val BD_240 = BigDecimal(240)
        private val BD_270 = BigDecimal(270)
        private val BD_300 = BigDecimal(300)
        private val BD_330 = BigDecimal(330)
        private val BD_360 = BigDecimal(360)
        private val BD_1260 = BigDecimal(1260)
        private val BD_1680 = BigDecimal(1680)
        private val BD_MAX_FACTORIAL = BigDecimal(MAX_FACTORIAL)

        private val TRIG_ZERO_TOL = BigDecimal("1e-35")
        private val SMALL_ANGLE_RAD = BigDecimal("1e-20")
        private val UNIT_CLAMP_MAX = BigDecimal("1.000000000001")
        private val UNIT_CLAMP_MIN = BigDecimal("-1.000000000001")
    }
}
