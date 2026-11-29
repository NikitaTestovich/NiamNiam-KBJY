package com.niamniam.kbjy

import java.time.LocalDate

internal data class CaloriesPeriod(val start: LocalDate, val end: LocalDate) {
    fun isValid(today: LocalDate): Boolean = start <= end && end <= today && start >= end.minusMonths(6)

    fun dates(): List<LocalDate> = generateSequence(start) { it.plusDays(1) }
        .takeWhile { it <= end }.toList()

    companion object {
        fun lastWeek(today: LocalDate) = CaloriesPeriod(today.minusDays(6), today)
    }
}
