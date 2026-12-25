package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.calculator.CalculatorViewModel
import com.example.calculator.ExpressionParser
import com.example.data.HistoryEntry
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalculationRegressionTest {
    private val vm by lazy { CalculatorViewModel(ApplicationProvider.getApplicationContext<Application>()) }
    private fun press(vararg keys: String) = keys.forEach(vm::handleKeyPress)

    @Test fun continuingUsesTheOperandRegardlessOfDisplayWidth() {
        for (width in listOf(12f, 18f, 30f)) {
            vm.setInput("1÷3")
            press("=")
            vm.ensureResultFitsWidth(width, width, Locale.US, { it.length.toFloat() }, { it.length.toFloat() })
            press("=", "×", "3", "=")
            assertEquals("1", vm.inputState.value)
        }
        vm.setInput("10^30+1")
        press("=", "-", "1", "0", "^", "3", "0", "=")
        assertEquals("1", vm.inputState.value)
        vm.setInput("10^100+1")
        press("=", "-", "1", "0", "^", "1", "0", "0", "=")
        assertEquals("1", vm.inputState.value)
        vm.setInput("(-2)")
        press("=", "^", "2", "=")
        assertEquals("4", vm.inputState.value)
        vm.setInput("-2^2")
        press("=")
        assertEquals("-4", vm.inputState.value)
    }

    @Test fun largeLiteralsAndFactorialsLeaveTheMainThread() {
        assertTrue(ExpressionParser.isHeavyExpression("9999!"))
        assertTrue(ExpressionParser.isHeavyExpression("1e99999"))
        assertTrue(ExpressionParser.isHeavyExpression("10^9999"))
        assertFalse(ExpressionParser.isHeavyExpression("1+2"))
    }

    @Test fun historyUsesCanonicalDecimalsWhilePasteAcceptsGrouping() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            vm.setInput("1.234,5")
            assertEquals("1234.5", vm.inputState.value)
            vm.restoreHistory(HistoryEntry(expression = "1.234+1", result = "2.234"))
            press("=")
            assertEquals("2.234", vm.inputState.value)
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun changingLocaleKeepsCanonicalPercentageAndHistoryReplayConsistent() {
        val previousLocale = Locale.getDefault()
        val main = shadowOf(Looper.getMainLooper())
        try {
            Locale.setDefault(Locale.GERMANY)
            vm.setInput("1,00,000+18,5%")
            main.idle()
            assertEquals("100000+18.5%", vm.inputState.value)
            assertEquals("118500", vm.resultState.value)
            Locale.setDefault(Locale.US)
            press("=")
            assertEquals("118500", vm.inputState.value)
            vm.restoreHistory(HistoryEntry(expression = "100000+18.5%", result = "118500"))
            main.idle()
            assertEquals("118500", vm.resultState.value)
            press("+", "1", "0", "%", "=")
            assertEquals("130350", vm.inputState.value)
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test fun residualAfterCancellationIsNotZero() {
        val parser = ExpressionParser(false)
        for (exp in listOf(100, 200)) {
            assertEquals(0, BigDecimal("1e$exp").compareTo(parser.evaluateBigDecimal("1÷(1+1e-$exp-1)")))
        }
        assertThrows(ArithmeticException::class.java) { parser.evaluateBigDecimal("1÷(1+1e-100-1-1e-100)") }
    }

    @Test fun latePreviewCannotClearExplicitErrorsAndEditingResumesPreviews() {
        val preview = StandardTestDispatcher()
        val equals = StandardTestDispatcher()
        val main = shadowOf(Looper.getMainLooper())
        // Preview hides incomplete expressions. Equals must keep the explicit format error.
        vm.evaluationDispatcher = preview
        vm.setInput("5!++5")
        main.idle()
        vm.evaluationDispatcher = equals
        press("=")
        equals.scheduler.advanceUntilIdle()
        main.idle()
        assertEquals(R.string.error_format, vm.errorResId.value)
        preview.scheduler.advanceUntilIdle()
        main.idle()
        assertEquals(R.string.error_format, vm.errorResId.value)

        vm.setInput("10000!")
        press("=")
        equals.scheduler.advanceUntilIdle()
        main.idle()
        assertEquals(R.string.error_value_too_large, vm.errorResId.value)
        vm.setInput("2+3")
        main.idle()
        assertNull(vm.errorResId.value)
        assertEquals("5", vm.resultState.value)
    }

    @Test fun editingOrSwitchingModesInvalidatesPendingEquals() {
        val dispatcher = StandardTestDispatcher()
        vm.evaluationDispatcher = dispatcher
        fun drain() = repeat(3) {
            dispatcher.scheduler.advanceUntilIdle()
            shadowOf(Looper.getMainLooper()).idle()
        }
        vm.setInput("10^10000")
        press("=")
        assertTrue(vm.isEvaluating.value)
        press("⌫")
        drain()
        assertFalse(vm.isEvaluating.value)
        assertEquals("10^1000", vm.inputState.value)
        vm.setInput("sin(30)+0^10000")
        press("=")
        vm.toggleRadMode()
        drain()
        assertFalse(vm.isEvaluating.value)
        assertFalse(vm.isEvaluated.value)
        assertEquals("sin(30)+0^10000", vm.inputState.value)
    }
}
