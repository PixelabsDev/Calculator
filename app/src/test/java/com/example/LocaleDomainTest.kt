package com.example

import com.example.calculator.CalculatorMathException
import com.example.calculator.ExpressionFormatter
import com.example.calculator.ExpressionParser
import com.example.calculator.MathErrorType
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class LocaleDomainTest {
    @Test fun pastedNumbersRespectEachOperandAndLocalGrouping() {
        fun paste(text: String, locale: Locale) = ExpressionFormatter.normalizeLocalizedInput(text, locale)
        assertEquals("2.5+1", paste("2,5+1", Locale.US))
        assertEquals("2.5+1", paste("2,5+1", Locale.GERMANY))
        assertEquals("2500+1", paste("2.500+1", Locale.GERMANY))
        assertEquals("2500+1", paste("2,500+1", Locale.US))
        for (locale in listOf(Locale.US, Locale.GERMANY)) {
            assertEquals("1234.5+2345.6", paste("1,234.5+2.345,6", locale))
            assertEquals("0.125+0.125", paste("0,125+0.125", locale))
            assertEquals("1.234e5", paste("1,234e5", locale))
            assertEquals("1.234", ExpressionFormatter.normalizeForEvaluation("1.234", locale))
        }
        assertEquals("2.500", ExpressionFormatter.ambiguousPaste("2.500+1"))
        assertNull(ExpressionFormatter.ambiguousPaste("1.234e5"))
    }

    @Test fun inverseTrigRejectsBothSidesOutsideDomainInDegreesAndRadians() {
        for (rad in listOf(false, true)) {
            val parser = ExpressionParser(rad)
            for (function in listOf("asin", "acos")) {
                for (number in listOf("1,0000000000005", "-1,0000000000005")) {
                    val input = ExpressionFormatter.normalizeLocalizedInput("$function($number)", Locale.GERMANY)
                    val error = assertThrows(CalculatorMathException::class.java) { parser.evaluate(input) }
                    assertEquals(MathErrorType.UNDEFINED, error.errorType)
                }
                for (number in listOf("-1", "1", "0.9999999999995")) {
                    assertTrue(parser.evaluate("$function($number)").isFinite())
                }
            }
        }
    }
}
