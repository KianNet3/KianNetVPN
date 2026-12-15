package com.v2ray.ang.handler

import java.util.Locale

/**
 * Builds a stable label for a verified KianNet free profile.
 * A flag is shown only when the source remark explicitly identifies a country;
 * unknown countries are deliberately left without a guessed flag.
 */
fun formatKianNetFreeLabel(sourceRemark: String, serial: Int): String {
    val flag = extractCountryFlag(sourceRemark)
    val number = serial.coerceAtLeast(1).toString().padStart(3, '0')
    return if (flag.isNullOrBlank()) "KianNet $number" else "$flag KianNet $number"
}

private fun extractCountryFlag(source: String): String? {
    val points = source.codePoints().toArray()
    for (i in 0 until points.size - 1) {
        val first = points[i]
        val second = points[i + 1]
        if (first in 0x1F1E6..0x1F1FF && second in 0x1F1E6..0x1F1FF) {
            return String(Character.toChars(first)) + String(Character.toChars(second))
        }
    }

    val normalized = source.trim()
    val isoMatch = Regex("(?<![A-Za-z])([A-Za-z]{2})(?![A-Za-z])")
        .find(normalized)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
    val countries = Locale.getISOCountries().toSet()
    val countryCode = when {
        isoMatch != null && isoMatch in countries -> isoMatch
        else -> countries.firstOrNull { code ->
            val countryName = Locale("", code).getDisplayCountry(Locale.ENGLISH)
            countryName.isNotBlank() && Regex(
                "(?<![\\p{L}])" + Regex.escape(countryName) + "(?![\\p{L}])",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(normalized)
        }
    } ?: return null

    val base = 0x1F1E6
    val upper = countryCode.uppercase(Locale.ROOT)
    return String(Character.toChars(base + upper[0].code - 'A'.code)) +
        String(Character.toChars(base + upper[1].code - 'A'.code))
}
