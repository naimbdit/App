package com.example.util

import java.util.Locale

object CountryFlagHelper {
    fun toFlagEmoji(countryCode: String?): String {
        val code = countryCode?.trim()?.uppercase(Locale.US).orEmpty()
        if (code.length != 2 || !code.all { it in 'A'..'Z' }) {
            return "\uD83C\uDF10" // Globe emoji fallback
        }
        val first = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }
}
