package com.whitelight.bakery.shared

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Parse a PostgREST/PostgreSQL timestamptz string into epoch milliseconds.
 *
 * PostgREST returns UTC timestamps such as `2026-12-13T15:00:00+00:00`.
 * Fractional seconds and the timezone suffix are ignored because all bakery
 * timestamps are stored and displayed in UTC. Keeping this helper in the shared
 * module avoids `java.time` on Android API levels below 26.
 */
fun parseIsoTimestampMillis(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    return try {
        val normalized = value.trim()
            .replace(' ', 'T')
            .substringBefore('.')
            .take(19)
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        formatter.isLenient = false
        formatter.parse(normalized)?.time
    } catch (_: Exception) {
        null
    }
}

/** True once a grant's strict 5-60 minute window has elapsed. */
fun RecordEditGrant.isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
    expiresAt?.let { value ->
        parseIsoTimestampMillis(value)?.let { expiry -> nowMillis >= expiry } ?: false
    } ?: false

/** True when the owner revoked the grant; usable even before expiry. */
fun RecordEditGrant.isRevoked(): Boolean = revokedAt != null

/**
 * Single status label for grant rows, used by both Android and desktop so a
 * revoked or expired grant is shown immediately instead of as "active".
 */
fun RecordEditGrant.statusLabel(nowMillis: Long = System.currentTimeMillis()): String = when {
    isRevoked() -> "revoked"
    !isActive -> if (consumedAt != null) "used" else "locked"
    consumedAt != null -> "used"
    isExpired(nowMillis) -> "expired"
    else -> "active"
}
