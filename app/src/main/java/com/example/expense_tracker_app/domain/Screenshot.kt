package com.example.expense_tracker_app.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** What could be read from a payment screenshot. Always shown to the user before anything is saved. */
data class ScreenshotRead(
    val amount: Long?,
    val payee: String,
    val time: Long?,
    val reference: String?,
    val last4: String?,
    val incoming: Boolean,
    val notFinished: Boolean,
)

object ScreenshotParser {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private const val NUM = """(\d[\d,]*(?:\.\d{1,2})?)"""
    private val money = rx("""(?:₹|\brs\.?|\binr)\s*$NUM""")
    // Text recognition often misses the rupee sign or reads it as another letter.
    private val bare = Regex("""^[^\d\s]{0,2}\s?(\d{1,3}(?:,\d{2,3})*(?:\.\d{2})?|\d{1,6}(?:\.\d{2})?)$""")
    private val unfinished = rx("""\bfailed\b|\bpending\b|\bdeclined\b|\bprocessing\b|unsuccessful""")
    private val incoming = rx("""^received from|^from:?\s|credited to|money received|payment received|received successfully""")
    private val inlineTo = rx("""^(?:paid to|paid successfully to|sent to|money sent to|to|received from|banking name)\s*:?\s+(.{2,50})$""")
    private val aloneTo = rx("""^(?:paid to|sent to|to|received from|from)\s*:?$""")
    private val ref12 = Regex("""(?<!\d)(\d{12})(?!\d)""")
    private val last4 = rx("""(?:[x*•.]{2,}\s?|bank\s*(?:-|account)?\s*|a/c\s*(?:no\.?)?\s*[x*]*\s*)(\d{4})(?!\d)""")
    private val date = rx("""(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?,?\s+(\d{4})""")
    private val clock = rx("""(\d{1,2})[:.](\d{2})\s*([ap])\.?\s?m""")
    private val dateFormat = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy").toFormatter(Locale.ENGLISH)

    fun parse(text: String): ScreenshotRead {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val amount = lines.firstNotNullOfOrNull { money.find(it)?.groupValues?.get(1) }
            ?: lines.firstNotNullOfOrNull { bare.find(it)?.groupValues?.get(1) }

        val isIncoming = lines.any { incoming.containsMatchIn(it) } && lines.none { rx("""^(?:paid to|to[: ])""").containsMatchIn(it) }
        val payee = lines.firstNotNullOfOrNull { inlineTo.find(it)?.groupValues?.get(1) }
            ?: lines.indexOfFirst { aloneTo.matches(it) }.takeIf { it >= 0 }?.let { lines.getOrNull(it + 1) }
            ?: ""

        val day = date.find(text)?.let { m ->
            runCatching { LocalDate.parse("${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}", dateFormat) }.getOrNull()
        }
        val time = clock.find(text)?.let { m ->
            val hour = m.groupValues[1].toInt() % 12 + if (m.groupValues[3].lowercase() == "p") 12 else 0
            runCatching { LocalTime.of(hour, m.groupValues[2].toInt()) }.getOrNull()
        }
        return ScreenshotRead(
            amount = amount?.let(::parsePaise)?.takeIf { it > 0 },
            payee = displayName(payee.replace(Regex("""\S+@\S+"""), "").replace(Regex("""\s*(?:₹|\bRs\.?).*$"""), "").trim(' ', '.', ',')),
            time = if (day != null && time != null) day.atMillis(time) else null,
            reference = ref12.find(text)?.groupValues?.get(1),
            last4 = last4.find(text)?.groupValues?.get(1),
            incoming = isIncoming,
            notFinished = unfinished.containsMatchIn(text),
        )
    }
}
