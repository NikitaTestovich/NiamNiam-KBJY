package com.niamniam.kbjy

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun formatDecimal(value: Double, english: Boolean = true): String {
    val locale = if (english) Locale.US else Locale.forLanguageTag("ru")
    val formatted = String.format(locale, "%.2f", value)
    return formatted.trimEnd('0').trimEnd('.', ',').let { if (it == "-0") "0" else it }
}

internal fun formatDiaryDate(date: LocalDate, english: Boolean): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(if (english) Locale.US else Locale.forLanguageTag("ru")))
