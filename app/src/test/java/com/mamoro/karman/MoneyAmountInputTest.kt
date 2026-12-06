package com.mamoro.karman

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class MoneyAmountInputTest {
    @Test fun fourDigitsKeepTheCursorAfterTheLastDigit() {
        val result = MoneyAmountVisualTransformation.filter(AnnotatedString("1234"))
        assertEquals("1 234", result.text.text)
        assertEquals(5, result.offsetMapping.originalToTransformed(4))
        assertEquals(4, result.offsetMapping.transformedToOriginal(5))
    }

    @Test fun everyCursorPositionRoundTripsAcrossAllGroupingBoundaries() {
        for (digits in 0..13) for (fraction in listOf("", ".", ".5", ".56")) {
            val raw = "1234567890123".take(digits) + fraction
            val result = MoneyAmountVisualTransformation.filter(AnnotatedString(raw))
            val mapping = result.offsetMapping
            val positions = (0..raw.length).map(mapping::originalToTransformed)
            assertEquals(positions.sorted(), positions)
            for (offset in 0..raw.length) {
                assertEquals("$raw at $offset", offset,
                    mapping.transformedToOriginal(mapping.originalToTransformed(offset)))
            }
            assertEquals(result.text.length, mapping.originalToTransformed(raw.length))
            assertEquals(raw.length, mapping.transformedToOriginal(result.text.length))
        }
    }

    @Test fun pastedGroupingAndCommaPreserveTheSelectionAndFraction() {
        val proposed = "1 234,56"
        val result = normalizeMoneyInput(TextFieldValue(proposed, TextRange(proposed.length)))
        assertEquals("1234.56", result.text)
        assertEquals(TextRange(7), result.selection)
        assertEquals("1 234.56", MoneyAmountVisualTransformation.filter(AnnotatedString(result.text)).text.text)
    }

    @Test fun normalizationKeepsMiddleSelectionCompositionAndEmptyInput() {
        val selected = normalizeMoneyInput(TextFieldValue("12 34", TextRange(4, 1), TextRange(3, 5)))
        assertEquals("1234", selected.text)
        assertEquals(TextRange(3, 1), selected.selection)
        assertEquals(TextRange(2, 4), selected.composition)
        assertEquals("", normalizeMoneyInput(TextFieldValue("")).text)
        assertEquals(TextRange(2), normalizeMoneyInput(TextFieldValue(",", TextRange(1))).selection)
        assertEquals("1234567890123.45", normalizeMoneyInput(TextFieldValue("12345678901234.456")).text)
    }
}
