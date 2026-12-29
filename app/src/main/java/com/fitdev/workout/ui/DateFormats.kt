package com.fitdev.workout.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Переиспользуемые форматтеры дат для графиков и списков. DateTimeFormatter
 * thread-safe и создаётся один раз — в отличие от SimpleDateFormat,
 * который инлайновые вызовы пересоздавали при каждой рекомпозиции.
 */
internal object DateFormats {
    /** Полный день: 29.12.2026 (локаль устройства). */
    val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** Короткий день для осей графиков: 29.12.26. */
    val DAY_SHORT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.yy", Locale("ru"))

    /** День и время: 29.12.2026 14:35 (локаль устройства). */
    val DAY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    /** Короткое название месяца: дек. */
    val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM", Locale("ru"))

    /** Месяц и год: дек. 26. */
    val MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yy", Locale("ru"))

    /** День из epoch-миллисекунд в системной зоне: «29.12.2026 14:35». */
    fun dayTime(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DAY_TIME)

    /** День из LocalDate для подписей периода: «29.12.2026». */
    fun day(date: LocalDate): String = date.format(DAY)
}