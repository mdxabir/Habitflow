package com.habitflow.app.util

data class TimeFieldUpdate(
    val displayText: String,
    val parsedValue: Int,
    val shouldDismissKeyboard: Boolean
)

/**
 * Validates hour (0..23) and minute (0..59) text inputs and signals when a complete,
 * unambiguous valid value has been entered so the soft keyboard can auto-dismiss
 * without interrupting incomplete input.
 */
object TimeInputHelper {

    fun formatTwoDigits(value: Int): String = value.coerceAtLeast(0).toString().padStart(2, '0')

    fun processHourInput(
        previousText: String,
        newRawInput: String,
        fallbackHour: Int
    ): TimeFieldUpdate = processTimeField(
        previousText = previousText,
        newRawInput = newRawInput,
        fallbackValue = fallbackHour.coerceIn(0, 23),
        maxValue = 23,
        maxLeadingDigitForTwoDigits = 2
    )

    fun processMinuteInput(
        previousText: String,
        newRawInput: String,
        fallbackMinute: Int
    ): TimeFieldUpdate = processTimeField(
        previousText = previousText,
        newRawInput = newRawInput,
        fallbackValue = fallbackMinute.coerceIn(0, 59),
        maxValue = 59,
        maxLeadingDigitForTwoDigits = 5
    )

    private fun processTimeField(
        previousText: String,
        newRawInput: String,
        fallbackValue: Int,
        maxValue: Int,
        maxLeadingDigitForTwoDigits: Int
    ): TimeFieldUpdate {
        val prevDigits = previousText.filter(Char::isDigit)
        val rawDigits = newRawInput.filter(Char::isDigit)

        // User cleared the field — incomplete, keep keyboard open.
        if (rawDigits.isEmpty()) {
            return TimeFieldUpdate(
                displayText = "",
                parsedValue = fallbackValue,
                shouldDismissKeyboard = false
            )
        }

        // If typing directly into an already 2-digit field (e.g. "09" -> "091" or "109"),
        // start a fresh entry from the newly typed digit(s).
        val normalized = if (rawDigits.length > 2) {
            when {
                prevDigits.length == 2 && rawDigits.startsWith(prevDigits) ->
                    rawDigits.substring(2).take(2)
                prevDigits.length == 2 && rawDigits.endsWith(prevDigits) ->
                    rawDigits.substring(0, rawDigits.length - 2).take(2)
                else -> rawDigits.takeLast(2)
            }
        } else {
            rawDigits
        }

        if (normalized.isEmpty()) {
            return TimeFieldUpdate(
                displayText = "",
                parsedValue = fallbackValue,
                shouldDismissKeyboard = false
            )
        }

        if (normalized.length == 1) {
            val digit = normalized.toInt()
            val isDeleting = rawDigits.length < prevDigits.length
            // 3..9 for hour or 6..9 for minute cannot be extended to a valid 2-digit value.
            val isCompleteSingleDigit = !isDeleting && digit > maxLeadingDigitForTwoDigits
            return TimeFieldUpdate(
                displayText = normalized,
                parsedValue = digit.coerceIn(0, maxValue),
                shouldDismissKeyboard = isCompleteSingleDigit
            )
        }

        val twoDigitVal = normalized.toInt()
        if (twoDigitVal in 0..maxValue) {
            return TimeFieldUpdate(
                displayText = normalized,
                parsedValue = twoDigitVal,
                shouldDismissKeyboard = true
            )
        }

        // Typing onto a single unambiguous digit (e.g. "9" -> "91") starts fresh with the new digit.
        if (prevDigits.length == 1 && prevDigits.toInt() > maxLeadingDigitForTwoDigits) {
            val freshChar = when {
                normalized.startsWith(prevDigits) -> normalized.last().toString()
                normalized.endsWith(prevDigits) -> normalized.first().toString()
                else -> normalized.last().toString()
            }
            val freshDigit = freshChar.toInt()
            return TimeFieldUpdate(
                displayText = freshChar,
                parsedValue = freshDigit.coerceIn(0, maxValue),
                shouldDismissKeyboard = freshDigit > maxLeadingDigitForTwoDigits
            )
        }

        // Invalid second digit (e.g. "25" for hour): keep previous valid prefix and keep keyboard open.
        return TimeFieldUpdate(
            displayText = prevDigits.take(2),
            parsedValue = prevDigits.toIntOrNull()?.coerceIn(0, maxValue) ?: fallbackValue,
            shouldDismissKeyboard = false
        )
    }
}
