package com.example.example.ui

import com.example.example.data.DayStat

/**
 * Прогноз пунктирной линии графика статистики. Основной источник — план программы:
 * [planned] сопоставляет календарные даты с плановыми повторениями по ключу
 * упражнения (TrackerRepository.plannedForecast). Дни без плана (отдых, упражнение
 * не в программе) переносят последнее известное значение — линия не проваливается
 * в ноль. Совсем без плана — запасной недельный цикл: день берёт значение своего
 * дня недели из последних записей.
 */
internal fun buildForecast(
    stats: List<DayStat>,
    keys: List<String>,
    planned: Map<java.time.LocalDate, Map<String, Int>>,
    forecastDays: Int,
): Map<String, List<Int>> = keys.associateWith { key ->
    if (planned.isNotEmpty()) {
        var carry = stats.last().values[key] ?: 0
        (1..forecastDays).map { k ->
            val v = planned[stats.last().date.plusDays(k.toLong())]?.get(key)
            if (v != null && v > 0) carry = v
            carry
        }
    } else {
        val lastByDow = java.util.EnumMap<java.time.DayOfWeek, Int>(java.time.DayOfWeek::class.java)
        stats.forEach { stat ->
            val v = stat.values[key] ?: 0
            if (v > 0) lastByDow[stat.date.dayOfWeek] = v
        }
        if (lastByDow.isEmpty()) return@associateWith emptyList()
        var carry = stats.last().values[key] ?: 0
        (1..forecastDays).map { k ->
            val d = stats.last().date.plusDays(k.toLong())
            val v = lastByDow[d.dayOfWeek] ?: carry
            carry = v
            v
        }
    }
}