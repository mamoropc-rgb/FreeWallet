package com.mamoro.karman

import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class AmountCursorGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun typingPastFourAndSevenDigitsAlwaysAppendsAtTheEnd() {
        var amount by mutableStateOf("")
        compose.setContent { KarmanTheme("DARK", "FAST") { AmountInput("Сумма", amount, { amount = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        "1234567".forEachIndexed { index, char ->
            field.performTextInput(char.toString())
            compose.runOnIdle { assertEquals("1234567".take(index + 1), amount) }
        }
        field.performKeyInput { pressKey(Key.Backspace) }
        field.performTextInput("8")
        compose.runOnIdle { assertEquals("1234568", amount) }
    }

    @Test fun anAmountCanBeClearedAndEnteredWithADecimalComma() {
        var amount by mutableStateOf("1234")
        compose.setContent { KarmanTheme("LIGHT", "FAST") { AmountInput("Сумма", amount, { amount = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextClearance()
        compose.runOnIdle { assertEquals("", amount) }
        field.performTextInput("1 234,56")
        compose.runOnIdle { assertEquals("1234.56", amount) }
    }
}
