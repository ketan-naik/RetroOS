package com.retroos.launcher

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.math.BigDecimal
import java.math.RoundingMode

/** Pure, local logic; no Android services, network or persistent identifiers. */
internal object OfflineCore {
    const val ALL_DAYS = 127
    const val WEEKDAYS = 31
    // ISO weekday 1=Monday, 7=Sunday. Overnight intervals belong to their start day.
    fun scheduled(now: LocalDateTime, start: Int, end: Int, days: Int): Boolean {
        if (start !in 0..1439 || end !in 0..1439 || start == end || days !in 1..127) return false
        val minute = now.hour * 60 + now.minute
        val day = now.dayOfWeek.value - 1
        val owner = if (start > end && minute < end) (day + 6) % 7 else day
        val within = if (start < end) minute in start until end else minute >= start || minute < end
        return within && (days and (1 shl owner)) != 0
    }
    fun scheduleMessage(active: Boolean, allowOnly: Boolean, allowed: Boolean, distracting: Boolean): String? =
        if (active && !allowed && (allowOnly || distracting)) "Blocked by scheduled detox." else null
    fun minuteLabel(minute: Int) = String.format(java.util.Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
    fun sharedLimitReached(count: Int, limit: Int): Boolean = limit > 0 && count >= limit
    fun sumMinutes(values: Collection<Long>): Long = values.fold(0L) { sum, value ->
        val n = value.coerceAtLeast(0L); if (Long.MAX_VALUE - sum < n) Long.MAX_VALUE else sum + n
    }
    // Refresh on minute boundaries unless the visible focus countdown needs seconds.
    fun clockRefreshDelay(wallTimeMs: Long, focusRemainingMs: Long): Long =
        if (focusRemainingMs > 0L) minOf(1000L, focusRemainingMs) else 60_000L - Math.floorMod(wallTimeMs, 60_000L)
    fun remaining(end: Long, now: Long): Long = if (end > now && now >= 0L) end - now else 0L
    fun stopwatch(accumulated: Long, started: Long?, now: Long): Long =
        accumulated.coerceAtLeast(0) + (started?.let { (now - it).coerceAtLeast(0) } ?: 0L)
    fun monthDays(month: YearMonth): List<LocalDate> = (1..month.lengthOfMonth()).map { month.atDay(it) }
    fun amountCents(raw: String): Long? = try {
        if (raw.length > 18) null else BigDecimal(raw.trim()).setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact().takeIf { it in 1..100000000L }
    } catch (_: Exception) { null }
    fun money(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    fun winner(board: List<String>): String? {
        if (board.size != 9) return null
        val lines = listOf(listOf(0,1,2),listOf(3,4,5),listOf(6,7,8),listOf(0,3,6),listOf(1,4,7),listOf(2,5,8),listOf(0,4,8),listOf(2,4,6))
        return lines.firstOrNull { line -> board[line[0]] in listOf("X","O") && line.all { board[it] == board[line[0]] } }?.let { board[it[0]] }
    }
    fun parseClock(raw: String): Int? {
        val match = Regex("([0-9]{1,2}):([0-9]{2})").matchEntire(raw.trim()) ?: return null
        val h = match.groupValues[1].toInt(); val m = match.groupValues[2].toInt()
        return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }
}
