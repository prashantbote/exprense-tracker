package com.example.expense_tracker_app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

val zone: ZoneId get() = ZoneId.systemDefault()
fun Long.toDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
fun LocalDate.startMillis(): Long = atStartOfDay(zone).toInstant().toEpochMilli()
fun LocalDate.atMillis(time: LocalTime): Long = atTime(time).atZone(zone).toInstant().toEpochMilli()
fun LocalDate.format(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

/** The given day in this month, or the month's last day when it is shorter. */
fun YearMonth.day(day: Int): LocalDate = atDay(day.coerceIn(1, lengthOfMonth()))

/** Digits with Indian grouping, such as 1,20,500. Paise are shown only when there are some. */
fun digits(paise: Long): String {
    val rupees = (abs(paise) / 100).toString()
    val grouped = if (rupees.length <= 3) rupees else {
        val head = rupees.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        "$head,${rupees.takeLast(3)}"
    }
    val rest = abs(paise) % 100
    return if (rest == 0L) grouped else "$grouped.${rest.toString().padStart(2, '0')}"
}

fun rupees(paise: Long): String = (if (paise < 0) "−₹" else "₹") + digits(paise)

/** Whole rupees, for big headline numbers. Rounds down so the app never promises too much. */
fun roundRupees(paise: Long): String = rupees(Math.floorDiv(paise, 100L) * 100)

/** Reads "1,360.50" as paise. Returns null for anything that is not a plain positive amount. */
fun parsePaise(text: String): Long? {
    val value = text.replace(",", "").replace("₹", "").trim().trimEnd('.').toBigDecimalOrNull() ?: return null
    if (value < BigDecimal.ZERO || value > BigDecimal("99999999999") || value.stripTrailingZeros().scale() > 2) return null
    return value.movePointRight(2).toLong()
}

fun paiseToInput(paise: Long): String =
    if (paise % 100 == 0L) (paise / 100).toString() else BigDecimal(paise).movePointLeft(2).toPlainString()
