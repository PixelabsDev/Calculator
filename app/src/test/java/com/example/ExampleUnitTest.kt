package com.example

import com.example.calculator.CalculatorFormatException
import com.example.calculator.CalculatorMathException
import com.example.calculator.ExpressionParser
import com.example.calculator.MathErrorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.E

class ExampleUnitTest {

    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun expressionParser_basicAndScientific_isCorrect() {
        val parserRad = ExpressionParser(isRadMode = true)
        assertEquals(14.0, parserRad.evaluate("2+3×4"), 1e-9)
        assertEquals(1.0, parserRad.evaluate("sin(π ÷ 2)"), 1e-4)
        assertEquals(8.0, parserRad.evaluate("2^3"), 1e-9)
        assertEquals(120.0, parserRad.evaluate("5!"), 1e-9)
        assertEquals(5.0, parserRad.evaluate("√(25)"), 1e-9)
    }

    @Test
    fun expressionParser_implicitMultiplication_isCorrect() {
        val parserDeg = ExpressionParser(isRadMode = false)
        assertEquals(6.0, parserDeg.evaluate("2(3)"), 1e-9)
        assertEquals(6.0, parserDeg.evaluate("(2)(3)"), 1e-9)
        assertEquals(2 * PI, parserDeg.evaluate("2π"), 1e-9)
        assertEquals(2 * E, parserDeg.evaluate("2e"), 1e-9)
        assertEquals(6.0, parserDeg.evaluate("2√(9)"), 1e-9)
        assertEquals(1.0, parserDeg.evaluate("2sin(30)"), 1e-6)
        assertEquals(240.0, parserDeg.evaluate("5!2"), 1e-9)
        assertEquals(5.0, parserDeg.evaluate("10%50"), 1e-9)
    }

    @Test
    fun expressionParser_parenthesesAutobalance_isCorrect() {
        val parserDeg = ExpressionParser(isRadMode = false)
        assertEquals(0.5, parserDeg.evaluate("sin(30"), 1e-6)
        assertEquals(5.0, parserDeg.evaluate("(2+3"), 1e-9)
        assertEquals(20.0, parserDeg.evaluate("((2+3)×4"), 1e-9)
    }

    @Test
    fun expressionParser_trigonometryDegrees_isCorrect() {
        val parserDeg = ExpressionParser(isRadMode = false)
        assertEquals(0.0, parserDeg.evaluate("cos(90)"), 1e-9)
        assertEquals(0.0, parserDeg.evaluate("sin(180)"), 1e-9)
        assertEquals(1.0, parserDeg.evaluate("tan(45)"), 1e-6)
        assertEquals(90.0, parserDeg.evaluate("asin(1)"), 1e-6)
        assertEquals(0.0, parserDeg.evaluate("acos(1)"), 1e-6)
    }

    @Test
    fun expressionParser_edgeCases_throwsAppropriateExceptions() {
        val parserDeg = ExpressionParser(isRadMode = false)

        // Division by zero
        assertThrows(ArithmeticException::class.java) {
            parserDeg.evaluate("5 ÷ 0")
        }

        // tan(90°) undefined
        assertThrows(ArithmeticException::class.java) {
            parserDeg.evaluate("tan(90)")
        }

        // Square root of negative number
        assertThrows(ArithmeticException::class.java) {
            parserDeg.evaluate("√(-16)")
        }

        // Factorial of negative number
        assertThrows(ArithmeticException::class.java) {
            parserDeg.evaluate("(-5)!")
        }

        // asin out of range
        assertThrows(ArithmeticException::class.java) {
            parserDeg.evaluate("asin(2)")
        }
    }

    @Test
    fun tokenizer_distinguishesScientificExponentFromEulersConstant() {
        val parser = ExpressionParser(isRadMode = false)

        // Exact scientific notation literals (positive, implicit-positive, negative exponent)
        assertEquals(0, BigDecimal("8945522270000000000000").compareTo(parser.evaluateBigDecimal("8.94552227e21")))
        assertEquals(0, BigDecimal("8945522270000000000001").compareTo(parser.evaluateBigDecimal("8.94552227e21+1")))
        assertEquals(0, BigDecimal("2.84625968e+35655").compareTo(parser.evaluateBigDecimal("2.84625968e+35655")))
        assertEquals(0, BigDecimal("2.84625968e+35655").compareTo(parser.evaluateBigDecimal("2.84625968e35655")))
        assertEquals(0, BigDecimal("0.00003").compareTo(parser.evaluateBigDecimal("1.5e-5×2")))
        assertEquals(0, BigDecimal("20000000000").compareTo(parser.evaluateBigDecimal("2E+10")))

        // Euler's constant when standalone or not immediately followed by [+-]?[0-9]+
        assertEquals(E, parser.evaluate("e"), 1e-12)
        assertEquals(E, parser.evaluate("E"), 1e-12)
        assertEquals(2 * E, parser.evaluate("2e"), 1e-12)
        assertEquals(2 * E * E, parser.evaluate("2e^2"), 1e-12)
        assertEquals(E + 1.0, parser.evaluate("e+1"), 1e-12)
        assertEquals(5.0 * E * 2.0, parser.evaluate("5.e2"), 1e-12)

        assertTrue(ExpressionParser.isSingleNumericLiteral("8.94552227e21"))
        assertTrue(ExpressionParser.isSingleNumericLiteral("2.846259681e+35655"))
        assertTrue(ExpressionParser.isSingleNumericLiteral("2.846259681e35655"))
        assertTrue(ExpressionParser.isSingleNumericLiteral("-1.5e-5"))
        assertFalse(ExpressionParser.isSingleNumericLiteral("2e"))
        assertFalse(ExpressionParser.isSingleNumericLiteral("e"))
        assertFalse(ExpressionParser.isSingleNumericLiteral("5.e2"))
        assertFalse(ExpressionParser.isSingleNumericLiteral("8.94552227e21+1"))
    }

    @Test
    fun arbitraryPrecision_arithmeticAndPowersAndTranscendentals() {
        val parserRad = ExpressionParser(isRadMode = true)

        // Exact large decimal arithmetic without IEEE 754 drift
        val exactLarge = parserRad.evaluateBigDecimal("254.46^9×2")
        assertEquals(
            0,
            BigDecimal("8945522270460364707245.194422227926797312").compareTo(exactLarge)
        )

        // Large integer subtraction cancelling high-order digits
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(
                parserRad.evaluateBigDecimal("1234567890123456789012345-1234567890123456789012344")
            )
        )

        // Exact decimal addition & rational round-trip
        assertEquals(0, BigDecimal("0.3").compareTo(parserRad.evaluateBigDecimal("0.1+0.2")))
        val oneThirdTimesThree = parserRad.evaluateBigDecimal("(1÷3)×3").round(MathContext.DECIMAL128)
        assertEquals(0, BigDecimal.ONE.compareTo(oneThirdTimesThree))

        // Arbitrary-magnitude sqrt & log & fractional power beyond 1.79e308
        assertEquals(0, BigDecimal("1e500").compareTo(parserRad.evaluateBigDecimal("√(1e1000)")))
        assertEquals(0, BigDecimal("1000").compareTo(parserRad.evaluateBigDecimal("log(1e1000)").round(MathContext.DECIMAL128)))
        val fracPow = parserRad.evaluateBigDecimal("10^400.5")
        val fracExp = fracPow.precision().toLong() - fracPow.scale().toLong() - 1L
        assertEquals(400L, fracExp)
        val fracMant = fracPow.movePointLeft(400).toDouble()
        assertEquals(3.162277660168, fracMant, 1e-9)

        // Exact trig identities
        assertEquals(0, BigDecimal.ZERO.compareTo(parserRad.evaluateBigDecimal("sin(π)")))
        assertEquals(0, BigDecimal.ZERO.compareTo(parserRad.evaluateBigDecimal("cos(π÷2)")))
        val tanHalfPi = assertThrows(CalculatorMathException::class.java) {
            parserRad.evaluateBigDecimal("tan(π÷2)")
        }
        assertEquals(MathErrorType.UNDEFINED, tanHalfPi.errorType)

        // Huge exponent overflow protection
        val hugePow = assertThrows(CalculatorMathException::class.java) {
            parserRad.evaluateBigDecimal("2^999999999")
        }
        assertEquals(MathErrorType.VALUE_TOO_LARGE, hugePow.errorType)
    }

    @Test
    fun factorialEngine_supportsAllTiersUpTo9999() {
        val parser = ExpressionParser(isRadMode = false)

        // Tier 1 (0..20)
        assertEquals(0, BigDecimal.ONE.compareTo(parser.evaluateBigDecimal("0!")))
        assertEquals(0, BigDecimal("2432902008176640000").compareTo(parser.evaluateBigDecimal("20!")))

        // Tier 2 (21..170 exact BigInteger)
        assertEquals(0, BigDecimal("51090942171709440000").compareTo(parser.evaluateBigDecimal("21!")))
        assertEquals(0, BigDecimal("15511210043330985984000000").compareTo(parser.evaluateBigDecimal("25!")))
        val f170 = parser.evaluateBigDecimal("170!")
        assertEquals(306L, f170.precision().toLong() - f170.scale().toLong() - 1L)

        // Tier 3 (171..9999 via high-precision Stirling series)
        val f171 = parser.evaluateBigDecimal("171!")
        assertEquals(309L, f171.precision().toLong() - f171.scale().toLong() - 1L)
        assertEquals(1.241018070218, f171.movePointLeft(309).toDouble(), 1e-10)

        val f9999 = parser.evaluateBigDecimal("9999!")
        val exp9999 = f9999.precision().toLong() - f9999.scale().toLong() - 1L
        assertEquals(35655L, exp9999)
        assertEquals("2.846259680917", f9999.round(MathContext(13, RoundingMode.HALF_UP)).movePointLeft(35655).toPlainString())

        // Verify chaining 9999! ÷ 9999 recovers 9998!
        val f9998FromDiv = parser.evaluateBigDecimal("9999!÷9999")
        val f9998Direct = parser.evaluateBigDecimal("9998!")
        val relErr = f9998FromDiv.subtract(f9998Direct).abs()
            .divide(f9998Direct, MathContext.DECIMAL128)
            .toDouble()
        assertTrue("Expected < 1e-25 rel error, was $relErr", relErr < 1e-25)

        // Upper limit and invalid domains
        val tooLarge = assertThrows(CalculatorMathException::class.java) {
            parser.evaluateBigDecimal("10000!")
        }
        assertEquals(MathErrorType.VALUE_TOO_LARGE, tooLarge.errorType)

        val negFact = assertThrows(CalculatorMathException::class.java) {
            parser.evaluateBigDecimal("(-5)!")
        }
        assertEquals(MathErrorType.UNDEFINED, negFact.errorType)

        val negFracFact = assertThrows(CalculatorMathException::class.java) {
            parser.evaluateBigDecimal("(-1.5)!")
        }
        assertEquals(MathErrorType.UNDEFINED, negFracFact.errorType)

        // Malformed format errors still throw CalculatorFormatException
        assertThrows(CalculatorFormatException::class.java) {
            parser.evaluateBigDecimal("5e+")
        }
    }

    @Test
    fun constructiveReals_eliminatesCatastrophicCancellationAndSupportsLazyToStringFloatRep() {
        val parserRad = ExpressionParser(isRadMode = true)
        val parserDeg = ExpressionParser(isRadMode = false)

        // Exact elimination of catastrophic cancellation: (10^99999 + 1) - 10^99999 == 1
        val hugeCancelCR = parserRad.evaluateCR("(10^99999 + 1) - 10^99999")
        val hugeCancelRep = hugeCancelCR.toStringFloatRep(15, 10, -120)
        assertEquals(1, hugeCancelRep.sign)
        assertEquals("100000000000000", hugeCancelRep.mantissa)
        assertEquals(1, hugeCancelRep.exponent)
        assertEquals(0, BigDecimal.ONE.compareTo(parserRad.evaluateBigDecimal("(10^99999 + 1) - 10^99999")))

        // Elimination of cancellation across irrational square roots & transcendentals
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(
                parserRad.evaluateBigDecimal("(10^1000×√(2)+1)-10^1000×√(2)")
                    .round(MathContext.DECIMAL128)
            )
        )
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(
                parserRad.evaluateBigDecimal("(e^100+1)-e^100")
                    .round(MathContext.DECIMAL128)
            )
        )

        // Lazy evaluation of 10^99999 via toStringFloatRep without building a 100k-char decimal string
        val hugePowRep = parserRad.evaluateCR("10^99999").toStringFloatRep(10, 10, -120)
        assertEquals(1, hugePowRep.sign)
        assertEquals("1000000000", hugePowRep.mantissa)
        assertEquals(100000, hugePowRep.exponent)

        // Repeating decimal 1/3 formatted via toStringFloatRep
        val oneThirdRep = parserRad.evaluateCR("1÷3").toStringFloatRep(12, 10, -120)
        assertEquals(1, oneThirdRep.sign)
        assertEquals("333333333333", oneThirdRep.mantissa)
        assertEquals(0, oneThirdRep.exponent)

        // Trigonometric identities & inverse functions via UnaryCRFunction
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(
                parserRad.evaluateBigDecimal("sin(0.7)^2+cos(0.7)^2").round(MathContext.DECIMAL128)
            )
        )
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(
                parserDeg.evaluateBigDecimal("sin(37)^2+cos(37)^2").round(MathContext.DECIMAL128)
            )
        )
        assertEquals(
            0,
            BigDecimal("0.5").compareTo(
                parserRad.evaluateBigDecimal("atan(tan(0.5))").round(MathContext.DECIMAL128)
            )
        )

        // Exact zero/domain boundary protections inside CR graph evaluation
        assertEquals(
            MathErrorType.DIVIDE_BY_ZERO,
            assertThrows(CalculatorMathException::class.java) {
                parserRad.evaluateBigDecimal("5÷(2-2)")
            }.errorType
        )
        assertEquals(
            MathErrorType.UNDEFINED,
            assertThrows(CalculatorMathException::class.java) {
                parserRad.evaluateBigDecimal("ln(0)")
            }.errorType
        )
        assertEquals(
            MathErrorType.UNDEFINED,
            assertThrows(CalculatorMathException::class.java) {
                parserRad.evaluateBigDecimal("ln(-5)")
            }.errorType
        )
        assertEquals(
            MathErrorType.UNDEFINED,
            assertThrows(CalculatorMathException::class.java) {
                parserRad.evaluateBigDecimal("√(2-3)")
            }.errorType
        )
    }

    @Test
    fun constructiveReals_enforcesExponentAndSafeBitLimitsWithoutLossyFallback() {
        val parserRad = ExpressionParser(isRadMode = true)

        // Exponents > 99,999 or exceeding MAX_CR_SAFE_BITS must immediately throw VALUE_TOO_LARGE
        // rather than falling back to lossy Double estimates or outputting inaccurate cancellations
        val overflowExpressions = listOf(
            "10^100000",
            "(10^100000+1)-10^100000",
            "10^500000",
            "(10^500000+1)-10^500000",
            "2^100000",
            "2^999999999",
            "10^(-100000)",
            "10^99999.5",
            "(10^99999)^2",
            "10^99999×10^99999",
            "e^99999",
            "(1+1e-20)^(10^400)"
        )
        for (expr in overflowExpressions) {
            val ex = assertThrows("Expected VALUE_TOO_LARGE for $expr", CalculatorMathException::class.java) {
                parserRad.evaluateBigDecimal(expr)
            }
            assertEquals("Wrong errorType for $expr", MathErrorType.VALUE_TOO_LARGE, ex.errorType)
        }

        // Exact post-cancellation values remain usable in chained powers, factorials, and multiplications
        assertEquals(0, BigDecimal("32").compareTo(parserRad.evaluateBigDecimal("((10^99999+2)-10^99999)^5")))
        assertEquals(0, BigDecimal("120").compareTo(parserRad.evaluateBigDecimal("((10^99999+5)-10^99999)!")))
        assertEquals(0, BigDecimal("32").compareTo(parserRad.evaluateBigDecimal("2^((10^99999+5)-10^99999)")))
        val negCancel = parserRad.evaluateBigDecimal("10^(-99999)×10^99999").round(MathContext.DECIMAL128)
        assertEquals(0, BigDecimal.ONE.compareTo(negCancel))
    }
}
