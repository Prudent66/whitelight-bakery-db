package com.whitelight.bakery.shared

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Aggregated In / Out / Net totals for one period (week or month) of stock
 * ledger movements.
 *
 * Classification follows the existing append-only ledger logic: the sign of
 * `quantityChange` decides the side (positive = In, negative = Out) and every
 * ledger row counts exactly once. Corrections and reversals are posted as new
 * adjustment movements, so summing each row once can never double-count — a
 * reversal simply appears on the opposite side and the net stays consistent.
 */
data class LedgerPeriodSummary(
    /** e.g. `Week of 28 Dec 2026 - 03 Jan 2027` or `January 2027`. */
    val periodLabel: String,
    /** Number of ledger movements inside the period. */
    val transactionCount: Int,
    val totalInQty: Double,
    val totalInAmount: Double,
    val totalOutQty: Double,
    val totalOutAmount: Double,
) {
    val netQty: Double get() = totalInQty - totalOutQty
    val netAmount: Double get() = totalInAmount - totalOutAmount
}

private val LEDGER_DATE_FORMAT: SimpleDateFormat by lazy {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }
}

private fun utcCalendar(): Calendar =
    Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)

private fun ledgerEntryMillis(entry: StockLedgerEntry): Long? =
    entry.createdAt?.take(10)?.let { day ->
        try {
            LEDGER_DATE_FORMAT.parse(day)?.time
        } catch (_: Exception) {
            null
        }
    }

/** Movement value consistent with the ledger card "Total cost" figure. */
private fun ledgerMovementAmount(entry: StockLedgerEntry): Double =
    kotlin.math.abs(entry.quantityChange) * entry.unitCost

private fun accumulate(
    entry: StockLedgerEntry,
    update: (inQty: Double, inAmount: Double, outQty: Double, outAmount: Double) -> Unit,
) {
    val amount = ledgerMovementAmount(entry)
    when {
        entry.quantityChange > 0.0 -> update(entry.quantityChange, amount, 0.0, 0.0)
        entry.quantityChange < 0.0 -> update(0.0, 0.0, -entry.quantityChange, amount)
        else -> update(0.0, 0.0, 0.0, 0.0)
    }
}

/** Start of the ISO-8601 week (Monday 00:00 UTC) containing [dayMillis]. */
private fun isoWeekStartMillis(dayMillis: Long): Long {
    val cal = utcCalendar()
    cal.firstDayOfWeek = Calendar.MONDAY
    cal.minimalDaysInFirstWeek = 4
    cal.time = Date(dayMillis)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val back = ((cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY) + 7) % 7
    cal.add(Calendar.DAY_OF_MONTH, -back)
    return cal.timeInMillis
}

private val WEEK_LABEL_FORMAT: SimpleDateFormat by lazy {
    SimpleDateFormat("d MMM yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
}

private val MONTH_LABEL_FORMAT: SimpleDateFormat by lazy {
    SimpleDateFormat("MMMM yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
}

private fun weekLabel(startMillis: Long): String {
    val endMillis = startMillis + 6L * 24L * 60L * 60L * 1000L
    return "Week of ${WEEK_LABEL_FORMAT.format(Date(startMillis))} - ${WEEK_LABEL_FORMAT.format(Date(endMillis))}"
}

/**
 * Groups ledger entries into weekly summaries (ISO weeks, Mon - Sun), newest
 * week first. Entries whose timestamp is missing or unparseable are grouped
 * under an `Undated` bucket so totals always cover the full visible list.
 */
fun weeklyLedgerSummaries(entries: List<StockLedgerEntry>): List<LedgerPeriodSummary> {
    return periodLedgerSummaries(
        entries,
        periodKey = { millis ->
            if (millis == null) UNDATED_KEY else isoWeekStartMillis(millis)
        },
        periodLabel = { key ->
            if (key == UNDATED_KEY) "Undated" else weekLabel(key)
        },
    )
}

/**
 * Groups ledger entries into monthly summaries (calendar months, newest first).
 * Undated entries are grouped under an `Undated` bucket like the weekly view.
 */
fun monthlyLedgerSummaries(entries: List<StockLedgerEntry>): List<LedgerPeriodSummary> {
    return periodLedgerSummaries(
        entries,
        periodKey = { millis ->
            if (millis == null) {
                UNDATED_KEY
            } else {
                val cal = utcCalendar()
                cal.time = Date(millis)
                val year = cal.get(Calendar.YEAR)
                val month = cal.get(Calendar.MONTH)
                // Stable sortable key: year * 12 + monthIndex.
                year * 12L + month
            }
        },
        periodLabel = { key ->
            when (key) {
                UNDATED_KEY -> "Undated"
                else -> {
                    val year = (key / 12).toInt()
                    val monthIndex = (key % 12).toInt()
                    val cal = utcCalendar()
                    cal.clear()
                    cal.set(year, monthIndex, 1, 0, 0, 0)
                    MONTH_LABEL_FORMAT.format(cal.time)
                }
            }
        },
    )
}

/** Bucket key for entries whose timestamp is missing or unparseable. */
private const val UNDATED_KEY = Long.MIN_VALUE

private fun periodLedgerSummaries(
    entries: List<StockLedgerEntry>,
    periodKey: (Long?) -> Long,
    periodLabel: (Long) -> String,
): List<LedgerPeriodSummary> {
    data class Accumulator(
        var count: Int = 0,
        var inQty: Double = 0.0,
        var inAmount: Double = 0.0,
        var outQty: Double = 0.0,
        var outAmount: Double = 0.0,
    )

    val buckets = LinkedHashMap<Long, Accumulator>()
    entries.forEach { entry ->
        val key = periodKey(ledgerEntryMillis(entry))
        val bucket = buckets.getOrPut(key) { Accumulator() }
        bucket.count += 1
        accumulate(entry) { inQty, inAmount, outQty, outAmount ->
            bucket.inQty += inQty
            bucket.inAmount += inAmount
            bucket.outQty += outQty
            bucket.outAmount += outAmount
        }
    }

    return buckets.entries
        .sortedByDescending { it.key }
        .map { (key, bucket) ->
            LedgerPeriodSummary(
                periodLabel = periodLabel(key),
                transactionCount = bucket.count,
                totalInQty = bucket.inQty,
                totalInAmount = bucket.inAmount,
                totalOutQty = bucket.outQty,
                totalOutAmount = bucket.outAmount,
            )
        }
}
