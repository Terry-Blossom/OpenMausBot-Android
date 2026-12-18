package com.openmausbot.companion.ui

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Timestamps the way a messaging app writes them — the port of
 * `RelativeStamp` in `ios/App/ChatListView.swift`.
 *
 * Every function takes "now" rather than reading the clock, so the branching —
 * which is the actual spec — is unit-testable without a fake clock.
 */
object RelativeStamp {

    /** Roster: time today, "Yesterday", weekday within the week, date beyond that. */
    fun list(
        atMillis: Double,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        isJa: Boolean = false,
    ): String {
        if (atMillis <= 0) return ""
        val effectiveLocale = if (isJa) Locale.JAPAN else locale
        val at = zoned(atMillis, zone)
        val now = zoned(nowMillis.toDouble(), zone)
        return when {
            at.toLocalDate() == now.toLocalDate() -> time(atMillis, zone, effectiveLocale)
            at.toLocalDate() == now.toLocalDate().minusDays(1) -> if (isJa) "昨日" else "Yesterday"
            at.isAfter(now.minusDays(6)) -> weekdayFormatter(effectiveLocale).format(at)
            else -> dateFormatter(effectiveLocale).format(at)
        }
    }

    /** In a transcript: enough to place a gap in the conversation. */
    fun separator(
        atMillis: Double,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        isJa: Boolean = false,
    ): String {
        val effectiveLocale = if (isJa) Locale.JAPAN else locale
        val at = zoned(atMillis, zone)
        val now = zoned(nowMillis.toDouble(), zone)
        val clock = time(atMillis, zone, effectiveLocale)
        return when {
            at.toLocalDate() == now.toLocalDate() -> if (isJa) "今日 $clock" else "Today $clock"
            at.toLocalDate() == now.toLocalDate().minusDays(1) -> if (isJa) "昨日 $clock" else "Yesterday $clock"
            else -> "${dateFormatter(effectiveLocale).format(at)} $clock"
        }
    }

    /** Thread row: short date and short time. The default zone is the OS zone. */
    fun updated(
        atMillis: Double,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        if (atMillis <= 0.0 || !atMillis.isFinite()) return ""
        return shortDateTimeFormatter(locale).format(zoned(atMillis, zone))
    }

    fun time(
        atMillis: Double,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = shortTimeFormatter(locale).format(zoned(atMillis, zone))

    /**
     * A schedule's instant, spelled out — Swift's
     * `.formatted(date: .abbreviated, time: .shortened)`, which is a medium
     * date beside a short time in the reader's locale.
     */
    fun dateAndTime(
        atMillis: Double,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = mediumDateTimeFormatter(locale).format(zoned(atMillis, zone))

    private fun zoned(millis: Double, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis.toLong()), zone)

    // A roster or transcript row formats its stamp while it composes, and a
    // scroll composes many of them. Building a formatter per call is pure
    // allocation per row; the locale is what it actually depends on.
    private val weekdayFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()
    private val dateFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()
    private val timeFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()
    private val shortDateTimes = ConcurrentHashMap<Locale, DateTimeFormatter>()
    private val mediumDateTimes = ConcurrentHashMap<Locale, DateTimeFormatter>()

    private fun weekdayFormatter(locale: Locale): DateTimeFormatter =
        weekdayFormatters.getOrPut(locale) { DateTimeFormatter.ofPattern("EEEE", locale) }

    private fun dateFormatter(locale: Locale): DateTimeFormatter =
        dateFormatters.getOrPut(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }

    private fun shortTimeFormatter(locale: Locale): DateTimeFormatter =
        timeFormatters.getOrPut(locale) {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        }

    private fun shortDateTimeFormatter(locale: Locale): DateTimeFormatter =
        shortDateTimes.getOrPut(locale) {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.SHORT).withLocale(locale)
        }

    private fun mediumDateTimeFormatter(locale: Locale): DateTimeFormatter =
        mediumDateTimes.getOrPut(locale) {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        }
}
