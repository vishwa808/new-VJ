package com.example.util

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * API-24-compatible ISO-8601 timestamp parser.
 * Avoids `java.time.Instant` (which requires Android API 26+ or core library desugaring)
 * so timestamp comparisons remain safe on Android 7.0+ (`minSdk = 24`) devices.
 */
object IsoTimestampParser {

    private val isoMillisRegex = Regex("""(\.\d{3})\d+""")
    private val isoShortFractionRegex = Regex("""\.(\d{1,2})(?=[Z+-]|$)""")
    private val tzColonRegex = Regex("""([+-]\d{2}):(\d{2})$""")

    fun parseToEpochMillis(iso: String?, fallback: Long = 0L): Long {
        val raw = iso?.trim().orEmpty()
        if (raw.isEmpty()) return fallback

        raw.toLongOrNull()?.let { return it }

        val normalized = normalizeIsoString(raw)
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ss.SSSZ",
            "yyyy-MM-dd HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss"
        )

        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(normalized)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return fallback
    }

    private fun normalizeIsoString(input: String): String {
        var s = input.replace(' ', 'T')
        s = isoMillisRegex.replace(s) { match -> match.groupValues[1] }
        s = isoShortFractionRegex.replace(s) { match ->
            "." + match.groupValues[1].padEnd(3, '0')
        }
        if (s.endsWith("Z", ignoreCase = true)) {
            s = s.dropLast(1) + "+0000"
        } else {
            s = tzColonRegex.replace(s) { match -> match.groupValues[1] + match.groupValues[2] }
        }
        return s
    }
}
