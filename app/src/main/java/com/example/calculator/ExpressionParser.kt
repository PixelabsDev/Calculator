package com.example.calculator

import kotlin.math.*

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
 * High-performance, robust mathematical expression parser for both basic and scientific operations.
 * Supports:
 * - Basic arithmetic (+, -, ×, ÷)
 * - Exponentiation (^), percentage (%), factorial (!)
 * - Constants (π, e)
 * - Trigonometric & inverse functions (sin, cos, tan, sin⁻¹/asin, cos⁻¹/acos, tan⁻¹/atan)
 * - Natural & common logarithms (ln, log)
 * - Square root (√, sqrt)
 * - Implicit multiplication (e.g. 2π, 2(3), (2)(3), 2sin(30), 5!2)
 * - Angle mode selection (Degrees vs Radians)
 * - Strict operator syntax validation and standardized domain/overflow errors
 */
class ExpressionParser(private val isRadMode: Boolean) {

    private var pos = -1
    private var ch: Int = -1
    private var str: String = ""

    private fun isBinaryOperator(c: Char): Boolean {
        return c == '+' || c == '-' || c == '*' || c == '/' || c == '^'
    }

    /**
     * Rejects malformed consecutive binary operators (e.g., "5++5", "5+-5", "8×÷2"),
     * invalid leading/trailing operators (e.g., "5+"), and empty parentheses before parsing.
     * Preserves valid single unary minus at start or immediately following '(', '*', '/', '^', or '√'.
     */
    private fun validateOperatorSyntax(expr: String) {
        if (expr.isEmpty()) return

        val first = expr.first()
        if (first == '+' || first == '*' || first == '/' || first == '^' ||
            first == '%' || first == '!' || first == ')'
        ) {
            throw CalculatorFormatException()
        }

        val last = expr.last()
        if (isBinaryOperator(last)) {
            throw CalculatorFormatException()
        }

        for (i in 1 until expr.length) {
            val prev = expr[i - 1]
            val curr = expr[i]

            when {
                prev == '(' -> {
                    if (curr == '+' || curr == '*' || curr == '/' || curr == '^' ||
                        curr == '%' || curr == '!' || curr == ')'
                    ) {
                        throw CalculatorFormatException()
                    }
                }
                prev == '+' || prev == '-' -> {
                    if (isBinaryOperator(curr) || curr == '%' || curr == '!' || curr == ')') {
                        throw CalculatorFormatException()
                    }
                }
                prev == '*' || prev == '/' || prev == '^' -> {
                    if (curr == '+' || curr == '*' || curr == '/' || curr == '^' ||
                        curr == '%' || curr == '!' || curr == ')'
                    ) {
                        throw CalculatorFormatException()
                    }
                }
            }
        }
    }

    fun evaluate(expression: String): Double {
        if (expression.isBlank()) return 0.0

        // Normalize display separators, localized decimals, expression operators, and function names
        str = ExpressionFormatter.normalizeForEvaluation(expression)
        if (str.isEmpty()) return 0.0

        validateOperatorSyntax(str)

        // Auto-balance missing trailing parentheses if user left them open
        val openCount = str.count { it == '(' }
        val closeCount = str.count { it == ')' }
        if (openCount > closeCount) {
            str += ")".repeat(openCount - closeCount)
        }

        pos = -1
        ch = -1
        nextChar()

        val result = parseExpression()

        if (pos < str.length) {
            throw CalculatorFormatException()
        }

        if (result.isNaN()) {
            throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        }

        if (result.isInfinite()) {
            throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")
        }

        return result
    }

    private fun nextChar() {
        pos++
        ch = if (pos < str.length) str[pos].code else -1
    }

    private fun eat(charToEat: Int): Boolean {
        while (ch == ' '.code) nextChar()
        if (ch == charToEat) {
            nextChar()
            return true
        }
        return false
    }

    /**
     * Checks if the next character indicates the start of a factor for implicit multiplication.
     * Factors can start with: '(', digit, '.', 'π', 'e', '√', or an alphabetic function name.
     */
    private fun isNextFactorStart(): Boolean {
        while (ch == ' '.code) nextChar()
        if (ch == -1) return false
        val c = ch.toChar()
        if (c == '(' || c.isDigit() || c == '.' || c == 'π' || c == 'e' || c == '√') {
            return true
        }
        if (c in 'a'..'z') {
            return true
        }
        return false
    }

    // Grammar rule: Expression -> Term ( ('+' | '-') Term )*
    private fun parseExpression(): Double {
        var x = parseTerm()
        while (true) {
            when {
                eat('+'.code) -> x += parseTerm()
                eat('-'.code) -> x -= parseTerm()
                else -> return x
            }
        }
    }

    // Grammar rule: Term -> Factor ( ('*' | '/') Factor | [implicit] Factor )*
    private fun parseTerm(): Double {
        var x = parseFactor()
        while (true) {
            when {
                eat('*'.code) -> x *= parseFactor()
                eat('/'.code) -> {
                    val divisor = parseFactor()
                    if (abs(divisor) == 0.0) {
                        throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
                    }
                    x /= divisor
                }
                isNextFactorStart() -> {
                    // Implicit multiplication (e.g. 2π, 2(3), (2)(3), 2sin(30), etc.)
                    x *= parseFactor()
                }
                else -> return x
            }
        }
    }

    // Grammar rule: Factor -> '-'? UnsignedFactor (disallows stacked unary '+' or multiple unary '-' signs)
    private fun parseFactor(): Double {
        if (eat('-'.code)) return -parseUnsignedFactor()
        return parseUnsignedFactor()
    }

    // Grammar rule: UnsignedFactor -> ( Number | Constant | '(' Expression ')' | Function '(' Expression ')' ) PostOps*
    private fun parseUnsignedFactor(): Double {
        var x: Double
        val startPos = this.pos

        when {
            eat('('.code) -> {
                x = parseExpression()
                eat(')'.code)
                x = parsePercentageAndFactorialAndPower(x)
            }
            ch == 'π'.code -> {
                eat('π'.code)
                x = Math.PI
                x = parsePercentageAndFactorialAndPower(x)
            }
            ch == 'e'.code -> {
                eat('e'.code)
                x = Math.E
                x = parsePercentageAndFactorialAndPower(x)
            }
            ch == '√'.code -> {
                eat('√'.code)
                val arg = if (eat('('.code)) {
                    val v = parseExpression()
                    eat(')'.code)
                    v
                } else {
                    parseFactor()
                }
                if (arg < 0.0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                x = sqrt(arg)
                x = parsePercentageAndFactorialAndPower(x)
            }
            (ch >= '0'.code && ch <= '9'.code) || ch == '.'.code -> {
                while ((ch >= '0'.code && ch <= '9'.code) || ch == '.'.code) {
                    nextChar()
                }
                val numStr = str.substring(startPos, this.pos)
                x = try {
                    numStr.toDouble()
                } catch (_: NumberFormatException) {
                    throw CalculatorFormatException()
                }
                x = parsePercentageAndFactorialAndPower(x)
            }
            ch >= 'a'.code && ch <= 'z'.code -> {
                while (ch >= 'a'.code && ch <= 'z'.code) {
                    nextChar()
                }
                val func = str.substring(startPos, this.pos)
                val arg = if (eat('('.code)) {
                    val inner = parseExpression()
                    eat(')'.code)
                    inner
                } else {
                    parseFactor()
                }
                x = evaluateFunction(func, arg)
                x = parsePercentageAndFactorialAndPower(x)
            }
            else -> {
                throw CalculatorFormatException()
            }
        }

        return x
    }

    private fun evaluateFunction(func: String, arg: Double): Double {
        return when (func) {
            "sqrt" -> {
                if (arg < 0.0) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                sqrt(arg)
            }
            "sin" -> {
                if (isRadMode) {
                    sin(arg)
                } else {
                    val norm = (abs(arg) % 360.0)
                    if (abs(norm - 0.0) < 1e-9 || abs(norm - 180.0) < 1e-9 || abs(norm - 360.0) < 1e-9) {
                        0.0
                    } else if (abs(norm - 90.0) < 1e-9) {
                        if (arg >= 0) 1.0 else -1.0
                    } else if (abs(norm - 270.0) < 1e-9) {
                        if (arg >= 0) -1.0 else 1.0
                    } else {
                        sin(Math.toRadians(arg))
                    }
                }
            }
            "cos" -> {
                if (isRadMode) {
                    cos(arg)
                } else {
                    val norm = (abs(arg) % 360.0)
                    if (abs(norm - 90.0) < 1e-9 || abs(norm - 270.0) < 1e-9) {
                        0.0
                    } else if (abs(norm - 0.0) < 1e-9 || abs(norm - 360.0) < 1e-9) {
                        1.0
                    } else if (abs(norm - 180.0) < 1e-9) {
                        -1.0
                    } else {
                        cos(Math.toRadians(arg))
                    }
                }
            }
            "tan" -> {
                if (isRadMode) {
                    tan(arg)
                } else {
                    val norm = (abs(arg) % 180.0)
                    if (abs(norm - 90.0) < 1e-9) {
                        throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                    }
                    if (abs(norm - 0.0) < 1e-9 || abs(norm - 180.0) < 1e-9) {
                        0.0
                    } else if (abs(norm - 45.0) < 1e-9) {
                        if (arg >= 0) 1.0 else -1.0
                    } else if (abs(norm - 135.0) < 1e-9) {
                        if (arg >= 0) -1.0 else 1.0
                    } else {
                        tan(Math.toRadians(arg))
                    }
                }
            }
            "asin" -> {
                var clamped = arg
                if (clamped > 1.0 && clamped <= 1.0 + 1e-12) clamped = 1.0
                if (clamped < -1.0 && clamped >= -1.0 - 1e-12) clamped = -1.0
                if (clamped < -1.0 || clamped > 1.0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                val res = asin(clamped)
                if (isRadMode) res else Math.toDegrees(res)
            }
            "acos" -> {
                var clamped = arg
                if (clamped > 1.0 && clamped <= 1.0 + 1e-12) clamped = 1.0
                if (clamped < -1.0 && clamped >= -1.0 - 1e-12) clamped = -1.0
                if (clamped < -1.0 || clamped > 1.0) {
                    throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                }
                val res = acos(clamped)
                if (isRadMode) res else Math.toDegrees(res)
            }
            "atan" -> {
                val res = atan(arg)
                if (isRadMode) res else Math.toDegrees(res)
            }
            "ln" -> {
                if (arg <= 0.0) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                ln(arg)
            }
            "log" -> {
                if (arg <= 0.0) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                log10(arg)
            }
            else -> throw CalculatorFormatException()
        }
    }

    private fun parsePercentageAndFactorialAndPower(initial: Double): Double {
        var x = initial
        while (true) {
            when {
                eat('%'.code) -> {
                    x *= 0.01
                }
                eat('!'.code) -> {
                    x = factorial(x)
                }
                eat('^'.code) -> {
                    val exponent = parseFactor()
                    if (x < 0.0 && exponent != exponent.toLong().toDouble()) {
                        throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
                    }
                    if (x == 0.0 && exponent < 0.0) {
                        throw CalculatorMathException(MathErrorType.DIVIDE_BY_ZERO, "Can't divide by zero")
                    }
                    x = x.pow(exponent)
                }
                else -> return x
            }
        }
    }

    private fun factorial(n: Double): Double {
        if (n < 0.0) throw CalculatorMathException(MathErrorType.UNDEFINED, "Undefined")
        if (n > 170.0) throw CalculatorMathException(MathErrorType.VALUE_TOO_LARGE, "Value too large")

        val integerPart = n.toLong()
        if (n == integerPart.toDouble()) {
            if (integerPart == 0L || integerPart == 1L) return 1.0
            var result = 1.0
            for (i in 2..integerPart) {
                result *= i.toDouble()
            }
            return result
        }

        // Lanczos approximation for Gamma(n + 1)
        return exp(lgamma(n + 1.0))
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
}
