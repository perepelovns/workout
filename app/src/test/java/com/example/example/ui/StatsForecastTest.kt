package com.example.example.ui

import com.example.example.data.DayStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StatsForecastTest {

    private val last = LocalDate.of(2026, 12, 24) // четверг

    private fun stats(vararg pairs: Pair<LocalDate, Map<String, Int>>) =
        pairs.map { (date, values) -> DayStat(date, 1, values) }

    @Test
    fun `план программы берётся день в день`() {
        val s = stats(
            last.minusDays(1) to mapOf("push" to 30),
            last to mapOf("push" to 32),
        )
        val planned = mapOf(
            last.plusDays(1) to emptyMap(),              // завтра — отдых
            last.plusDays(2) to mapOf("push" to 35),     // послезавтра — план 35
            last.plusDays(3) to emptyMap(),
        )
        val f = buildForecast(s, listOf("push"), planned, forecastDays = 5)
        // день 1 — плана нет, carry 32; день 2 — план 35; дни 3–5 — carry 35
        assertEquals(listOf(32, 35, 35, 35, 35), f["push"])
    }

    @Test
    fun `прогноз по плану никогда не падает в ноль после значения`() {
        val s = stats(last to mapOf("push" to 40))
        val planned = mapOf(last.plusDays(1) to mapOf("push" to 0)) // нулевая запись игнорируется
        val f = buildForecast(s, listOf("push"), planned, forecastDays = 14)
        assertTrue(f["push"]!!.all { it > 0 })
        assertEquals(List(14) { 40 }, f["push"])
    }

    @Test
    fun `другое упражнение не затирает серию`() {
        val s = stats(last to mapOf("push" to 30))
        val planned = mapOf(
            last.plusDays(1) to mapOf("pull" to 15),
            last.plusDays(2) to mapOf("push" to 33),
        )
        val f = buildForecast(s, listOf("push", "pull"), planned, forecastDays = 3)
        assertEquals(listOf(30, 33, 33), f["push"])
        // у pull своей истории нет: старт с 0, день 1 — план 15, дальше carry-forward
        assertEquals(listOf(15, 15, 15), f["pull"])
    }

    @Test
    fun `без плана — недельный цикл по дням недели`() {
        // две недели пн/вт: 14.12=20, 15.12=30, 21.12=22, 22.12=33
        val s = stats(
            LocalDate.of(2026, 12, 14) to mapOf("push" to 20),
            LocalDate.of(2026, 12, 15) to mapOf("push" to 30),
            LocalDate.of(2026, 12, 21) to mapOf("push" to 22),
            LocalDate.of(2026, 12, 22) to mapOf("push" to 33),
        )
        val f = buildForecast(s, listOf("push"), emptyMap(), forecastDays = 8)
        // среда–воскресенье (k=1..5) — без записей: carry 33;
        // k=6 — понедельник 28.12: свежий понедельник 22; k=7 — вторник 29.12: 33;
        // k=8 — среда: carry 33
        assertEquals(listOf(33, 33, 33, 33, 33, 22, 33, 33), f["push"])
    }

    @Test
    fun `длинный горизонт — план продолжается до конца программы`() {
        val s = stats(last to mapOf("push" to 38))
        // план через день в течение 400 дней: 38, пропуск, 21, пропуск, 21...
        val planned = buildMap {
            for (d in 0 until 400) {
                if (d % 2 == 0) put(last.plusDays(d.toLong()), mapOf("push" to if (d == 0) 38 else 21))
            }
        }
        val f = buildForecast(s, listOf("push"), planned, forecastDays = 400)
        assertEquals(400, f["push"]!!.size)
        // день 1 (d=1, плана нет) — carry с фактических 38; день 2 (d=2) — план 21
        assertEquals(38, f["push"]!![0])
        assertEquals(21, f["push"]!![1])
        // хвост: дни с планом = 21, дни без плана = последнее значение (тоже 21)
        assertEquals(21, f["push"]!![398])
        assertEquals(21, f["push"]!![399])
        assertTrue(f["push"]!!.all { it >= 21 })
    }

    @Test
    fun `без плана и без истории серии — пустой список`() {
        val s = stats(last to mapOf("pull" to 10))
        val f = buildForecast(s, listOf("push"), emptyMap(), forecastDays = 5)
        assertTrue(f["push"]!!.isEmpty())
    }
}