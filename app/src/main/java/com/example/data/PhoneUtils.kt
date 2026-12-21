package com.example.data

import java.security.MessageDigest

data class CountryCodeOption(
    val code: String,
    val label: String,
)

object PhoneUtils {

    val COMMON_COUNTRY_CODES = listOf(
        CountryCodeOption("966", "السعودية +966"),
        CountryCodeOption("20", "مصر +20"),
        CountryCodeOption("971", "الإمارات +971"),
        CountryCodeOption("965", "الكويت +965"),
        CountryCodeOption("974", "قطر +974"),
        CountryCodeOption("973", "البحرين +973"),
        CountryCodeOption("968", "عُمان +968"),
        CountryCodeOption("962", "الأردن +962"),
        CountryCodeOption("964", "العراق +964"),
        CountryCodeOption("963", "سوريا +963"),
        CountryCodeOption("961", "لبنان +961"),
        CountryCodeOption("970", "فلسطين +970"),
        CountryCodeOption("967", "اليمن +967"),
        CountryCodeOption("249", "السودان +249"),
        CountryCodeOption("212", "المغرب +212"),
        CountryCodeOption("213", "الجزائر +213"),
        CountryCodeOption("216", "تونس +216"),
        CountryCodeOption("218", "ليبيا +218"),
        CountryCodeOption("90", "تركيا +90"),
        CountryCodeOption("1", "أمريكا/كندا +1"),
        CountryCodeOption("44", "بريطانيا +44"),
    )

    private const val HASH_SALT = "wasl:phone:v1:"

    /** Converts Arabic-Indic and Eastern Arabic-Indic digits to ASCII digits. */
    fun toAsciiDigits(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0' + (ch - '٠')))
                in '۰'..'۹' -> sb.append(('0' + (ch - '۰')))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes a raw phone number into E.164 digits without '+'.
     * Returns empty string if the input is not a plausible phone number (8..15 digits).
     */
    fun normalizePhoneDigits(raw: String, defaultCountryCode: String = "966"): String {
        val ascii = toAsciiDigits(raw).trim()
        if (ascii.isEmpty()) return ""
        val hasPlus = ascii.startsWith("+")
        val digitsOnly = ascii.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return ""

        val cleanedDefault = toAsciiDigits(defaultCountryCode).filter { it.isDigit() }.ifEmpty { "966" }

        val fullDigits = when {
            hasPlus -> digitsOnly
            digitsOnly.startsWith("00") && digitsOnly.length > 4 -> digitsOnly.removePrefix("00")
            digitsOnly.startsWith("0") -> cleanedDefault + digitsOnly.trimStart('0')
            digitsOnly.startsWith(cleanedDefault) && digitsOnly.length >= cleanedDefault.length + 7 -> digitsOnly
            digitsOnly.length in 7..10 -> cleanedDefault + digitsOnly
            else -> digitsOnly
        }
        return if (fullDigits.length in 8..15) fullDigits else ""
    }

    fun formatE164(raw: String, defaultCountryCode: String = "966"): String {
        val digits = normalizePhoneDigits(raw, defaultCountryCode)
        return if (digits.isNotEmpty()) "+$digits" else ""
    }

    fun looksLikePhoneQuery(raw: String): Boolean {
        val ascii = toAsciiDigits(raw).trim()
        if (ascii.isEmpty() || ascii.startsWith("@")) return false
        if (ascii.any { it.isLetter() }) return false
        val digitCount = ascii.count { it.isDigit() }
        return digitCount >= 7
    }

    fun detectCountryCode(storedE164: String, fallback: String = "966"): String {
        val digits = toAsciiDigits(storedE164).filter { it.isDigit() }
        if (digits.isEmpty()) return fallback
        val sortedCodes = COMMON_COUNTRY_CODES.map { it.code }.sortedByDescending { it.length }
        return sortedCodes.firstOrNull { digits.startsWith(it) } ?: fallback
    }

    fun stripCountryCode(storedE164: String, countryCode: String): String {
        val digits = toAsciiDigits(storedE164).filter { it.isDigit() }
        val cleanCode = toAsciiDigits(countryCode).filter { it.isDigit() }
        return if (digits.startsWith(cleanCode) && digits.length > cleanCode.length) {
            digits.removePrefix(cleanCode)
        } else {
            digits
        }
    }

    /** Returns lowercase 64-char SHA-256 hex key shared identically across Android and Wasl Web. */
    fun hashPhoneKey(normalizedDigits: String): String {
        if (normalizedDigits.isBlank()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((HASH_SALT + normalizedDigits).toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            hex.append(Character.forDigit(v ushr 4, 16))
            hex.append(Character.forDigit(v and 0x0F, 16))
        }
        return hex.toString()
    }
}
