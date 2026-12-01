package com.whitelight.bakery.shared

/** Pure cursor-safe decimal text rules shared by Android and Desktop form fields. */
object DecimalInput {
    /** Allow digits and a single decimal point, preserving leading zeroes. */
    fun sanitize(raw: String): String {
        val filtered = raw.filter { it.isDigit() || it == '.' }
        val dot = filtered.indexOf('.')
        return if (dot < 0) {
            filtered
        } else {
            filtered.substring(0, dot + 1) + filtered.substring(dot + 1).filter { it.isDigit() }
        }
    }

    /** Map a cursor offset in [raw] to the equivalent offset after [sanitize]. */
    fun cursorAfter(raw: String, position: Int): Int {
        val safe = position.coerceIn(0, raw.length)
        return sanitize(raw.substring(0, safe)).length
    }
}
