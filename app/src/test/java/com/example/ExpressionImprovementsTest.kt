package com.example

import com.example.calculator.CalculatorFormatException
import com.example.calculator.CalculatorMathException
import com.example.calculator.ExpressionFormatter
import com.example.calculator.ExpressionParser
import com.example.calculator.MathErrorType
import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExpressionImprovementsTest {
    private val parser = ExpressionParser(false)

    private fun assertValue(expected: String, expression: String) {
        assertEquals(expression.take(80), 0, BigDecimal(expected).compareTo(parser.evaluateBigDecimal(expression)))
    }

    @Test fun pasteAcceptsIndianAndWesternGroupsWithLocalDecimals() {
        for (locale in listOf(Locale.US, Locale.forLanguageTag("en-IN"), Locale.GERMANY, Locale.FRANCE)) {
            for ((input, expected) in mapOf(
                "1,00,000" to "100000",
                "12,34,567" to "1234567",
                "1,234,567" to "1234567",
                "12.34.567,25+1.234,75" to "1235802",
                "12,34,567.25+1,234.75" to "1235802",
                "2,5+2.5" to "5",
                "1 234 567,25" to "1234567.25",
                "12 34 567,25" to "1234567.25"
            )) {
                assertValue(expected, ExpressionFormatter.normalizeLocalizedInput(input, locale))
            }
        }
    }

    @Test fun nativeSeparatorsAndDigitsAreRecognized() {
        val arabic = Locale.forLanguageTag("ar-EG")
        val input = ExpressionFormatter.normalizeLocalizedInput("١٬٢٣٤٫٥٠+٠٫٥", arabic)
        assertValue("1235", input)
        assertEquals("1.234+2.5", ExpressionFormatter.normalizeForEvaluation("1.234+2,5", Locale.GERMANY))
    }

    @Test fun malformedGroupsRemainInvalid() {
        for (input in listOf(
            "1,2,345", "123,45,678", "1,234,56,789", "1,,000", "1,00,00",
            "12,34.56", "1.234.56,7", "12 34", "12  345", "12  345", "1e12,345", "1e12.345"
        )) {
            val normalized = ExpressionFormatter.normalizeLocalizedInput(input, Locale.US)
            assertThrows(input, CalculatorFormatException::class.java) { parser.evaluateBigDecimal(normalized) }
        }
    }

    @Test(timeout = 10_000) fun longSumsRemainPrecise() {
        assertValue("5000", List(5000) { "1" }.joinToString("+"))
        assertValue("625", List(5000) { "0.125" }.joinToString("+"))
        assertValue("-4998", List(5000) { "1" }.joinToString("-"))
        assertValue("5000", "10^99999+" + List(5000) { "1" }.joinToString("+") + "-10^99999")
    }

    @Test fun complexityLimitsAreDistinctFromSyntaxErrors() {
        assertValue("3", "(".repeat(50) + "1+2" + ")".repeat(50))
        for (input in listOf(
            "(".repeat(1000) + "1" + ")".repeat(1000),
            "√".repeat(1000) + "1",
            List(1000) { "1" }.joinToString("^"),
            "1" + "%".repeat(1000),
            List(50) { "1e99999" }.joinToString("+"),
            List(50_000) { "1" }.joinToString("+")
        )) {
            val error = assertThrows(CalculatorMathException::class.java) { parser.evaluateBigDecimal(input) }
            assertEquals(MathErrorType.EXPRESSION_TOO_COMPLEX, error.errorType)
        }
    }

    @Test fun repeatedNearTotalReductionsPreserveTinyResults() {
        assertValue("1e-150", "1" + "-99.99999999%".repeat(15))
    }

    @Test fun simplePercentagesApplyToTheRunningSubtotal() {
        for ((expression, expected) in mapOf(
            "18%" to "0.18",
            "1000+18%" to "1180",
            "1000+18%+10%" to "1298",
            "1000-20%-10%" to "720",
            "1000+18%-10%" to "1062",
            "1000*18%" to "180",
            "1000/10%" to "10000",
            "1000+18%*2" to "1000.36",
            "1000+18%(2)" to "1000.36",
            "1000+18%/2" to "1000.09",
            "1000+(18%)" to "1000.18",
            "1000+(18)%" to "1000.18",
            "1000+18%%" to "1000.0018",
            "1000+18%^2" to "1000.0324",
            "(500+500)+18%" to "1180",
            "1000*(1+0.18+0.10)" to "1280",
            "1+2*3+10%" to "7.7",
            "1000+1.25e1%" to "1125",
            "9007199254740993+100%" to "18014398509481986"
        )) {
            assertValue(expected, expression)
        }
    }
}
