package com.bumbuhabang.kossaku.util

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import java.text.NumberFormat
import java.util.Locale

object CurrencyFormatter {
    private val localeId = Locale("id", "ID")

    private val formatter = NumberFormat.getCurrencyInstance(localeId).apply {
        maximumFractionDigits = 0
    }

    private val plainFormatter = NumberFormat.getIntegerInstance(localeId)

    fun format(amount: Double): String = formatter.format(amount)

    fun formatPlainNumber(amount: Double): String = plainFormatter.format(amount.toLong())

    fun parsePlainNumber(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val digits = text.replace(Regex("[^0-9]"), "")
        if (digits.isEmpty()) return null
        return digits.toDoubleOrNull()
    }

    fun attachThousandSeparator(
        editText: EditText,
        onValueChanged: ((Double?) -> Unit)? = null
    ) {
        editText.addTextChangedListener(object : TextWatcher {
            private var isFormatting = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {
                if (isFormatting) return
                val rawText = s?.toString().orEmpty()
                if (rawText.isEmpty()) {
                    onValueChanged?.invoke(null)
                    return
                }

                val digits = rawText.replace(Regex("[^0-9]"), "")
                if (digits.isEmpty()) {
                    isFormatting = true
                    editText.setText("")
                    isFormatting = false
                    onValueChanged?.invoke(null)
                    return
                }

                val parsedLong = digits.toLongOrNull() ?: return
                val formatted = plainFormatter.format(parsedLong)

                if (formatted != rawText) {
                    val cursorFromEnd = rawText.length - editText.selectionEnd.coerceAtLeast(0)
                    isFormatting = true
                    editText.setText(formatted)
                    val newCursor = (formatted.length - cursorFromEnd).coerceIn(0, formatted.length)
                    editText.setSelection(newCursor)
                    isFormatting = false
                }
                onValueChanged?.invoke(parsedLong.toDouble())
            }
        })
    }
}
