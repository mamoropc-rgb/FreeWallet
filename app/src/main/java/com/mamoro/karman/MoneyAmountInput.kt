package com.mamoro.karman

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*

/** Grouping belongs to presentation: spaces never enter the editable amount. */
internal object MoneyAmountVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val integerEnd = raw.indexOf('.').takeIf { it >= 0 } ?: raw.length
        val formatted = StringBuilder()
        val originalOffsets = IntArray(raw.length + 1)
        val transformedOffsets = mutableListOf(0)
        raw.forEachIndexed { index, char ->
            if (index > 0 && index < integerEnd && (integerEnd - index) % 3 == 0) {
                formatted.append(' ')
                transformedOffsets.add(index)
            }
            originalOffsets[index] = formatted.length
            formatted.append(char)
            transformedOffsets.add(index + 1)
            originalOffsets[index + 1] = formatted.length
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) =
                originalOffsets[offset.coerceIn(0, raw.length)]
            override fun transformedToOriginal(offset: Int) =
                transformedOffsets[offset.coerceIn(0, formatted.length)]
        }
        return TransformedText(AnnotatedString(formatted.toString()), mapping)
    }
}

/** Keep selection/composition aligned when a paste is cleaned or a comma becomes a dot. */
internal fun normalizeMoneyInput(value: TextFieldValue): TextFieldValue {
    val raw = StringBuilder()
    val offsets = IntArray(value.text.length + 1)
    var decimal = false
    var wholeDigits = 0
    var fractionDigits = 0
    value.text.forEachIndexed { index, char ->
        when {
            char.isDigit() && !decimal && wholeDigits < 13 -> {
                raw.append(char)
                wholeDigits++
            }
            char.isDigit() && decimal && fractionDigits < 2 -> {
                raw.append(char)
                fractionDigits++
            }
            (char == '.' || char == ',') && !decimal -> {
                if (wholeDigits == 0) { raw.append('0'); wholeDigits = 1 }
                raw.append('.')
                decimal = true
            }
        }
        offsets[index + 1] = raw.length
    }
    fun map(range: TextRange) = TextRange(
        offsets[range.start.coerceIn(0, value.text.length)],
        offsets[range.end.coerceIn(0, value.text.length)])
    return TextFieldValue(raw.toString(), map(value.selection), value.composition?.let(::map))
}

@Composable
fun AmountInput(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val current = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    SideEffect { if (field != current) field = current }
    OutlinedTextField(enabled = !LocalFormBusy.current, value = current, onValueChange = { proposed ->
        val normalized = normalizeMoneyInput(proposed)
        field = normalized
        if (normalized.text != value) onValue(normalized.text)
    }, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        visualTransformation = MoneyAmountVisualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
