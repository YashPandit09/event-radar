package com.yashpandit.eventradar.ui.components

import com.yashpandit.eventradar.data.RadarLogic
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DISPLAY_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val DISPLAY_DATE_WITH_DAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)
private val ISO_DATE_IN_TEXT = Regex("\\b\\d{4}-\\d{2}-\\d{2}\\b")

/** Display-only date formatter: "2027-03-05" -> "5 Mar 2027". Leaves underlying models untouched. */
fun formatDisplayDate(date: LocalDate): String = date.format(DISPLAY_DATE_FMT)

fun formatDisplayDateWithDay(date: LocalDate): String = date.format(DISPLAY_DATE_WITH_DAY_FMT)

fun formatDisplayDate(raw: String, fallback: String = "Unconfirmed"): String {
    val clean = raw.trim()
    if (clean.isBlank() || clean.equals("Unconfirmed", true)) return fallback
    return RadarLogic.parseLocalDate(clean)?.let(::formatDisplayDate) ?: clean
}

/** Replaces any inline YYYY-MM-DD substrings with "5 Mar 2027" for display only. */
fun formatDatesInText(raw: String): String =
    ISO_DATE_IN_TEXT.replace(raw) { match ->
        RadarLogic.parseLocalDate(match.value)?.let(::formatDisplayDate) ?: match.value
    }
