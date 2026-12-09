package com.krishna.piko.hands

/** Strip formatting while keeping a leading country + when present. */
object PhoneNumbers {
    fun normalizeDialable(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        val wantsPlus = trimmed.firstOrNull { !it.isWhitespace() } == '+'
        return if (wantsPlus) "+$digits" else digits
    }
}