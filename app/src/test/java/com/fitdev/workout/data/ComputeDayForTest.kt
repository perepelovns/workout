package com.fitdev.workout.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for computeDayFor — чистый расчёт дня программы (недельное
 * усложнение шаблона, разложение аддитивной прибавки, цикличность режима
 * готовых дней) без Android-зависимостей.
 */
class ComputeDayForTest {

    private val exercise = ExerciseDef("push_ups", "Отжимания")

    /** Недельный шаблон из 7 дней: заданный первый день + шесть выходов. */
    private fun week(firstDay: ProgramDay): List<ProgramDay> =
        listOf(firstDay) + (2..7).map { ProgramDay.Rest(it) }

    private fun workoutDay(sets: List<Int>): ProgramDay =
        ProgramDay.Workout(1, exercise, sets)

    private fun template(
        firstDay: ProgramDay,
        progression: Double,
        weeklyAdd: Int,
    ): TrainingProgram {
        val week = week(firstDay)
        return TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
    }

    @Test
    fun computeDayFor_firstWeekTemplate_setsUnchanged() {
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.0, weeklyAdd = 0)

        assertEquals(ProgramDay.Workout(1, exercise, listOf(8, 8, 6)), computeDayFor(program, 1))
        assertEquals(ProgramDay.Rest(2), computeDayFor(program, 2))
    }

    @Test
    fun computeDayFor_secondWeekTemplate_scalesSets() {
        // Неделя 2: scale = 1.1; round(8×1.1)=9, round(6×1.1)=7
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.1, weeklyAdd = 0)

        assertEquals(ProgramDay.Workout(8, exercise, listOf(9, 9, 7)), computeDayFor(program, 8))
    }

    @Test
    fun computeDayFor_thirdWeekTemplate_multiplicativeCompounds() {
        // Неделя 3: scale = 1.1² = 1.21; round(8×1.21)=10, round(6×1.21)=7
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.1, weeklyAdd = 0)

        assertEquals(ProgramDay.Workout(15, exercise, listOf(10, 10, 7)), computeDayFor(program, 15))
    }

    @Test
    fun computeDayFor_weeklyAdd_spreadsOverSets() {
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.0, weeklyAdd = 4)

        // Неделя 2: extra=4 → base=1, remainder=1 → +2, +1, +1
        assertEquals(ProgramDay.Workout(8, exercise, listOf(10, 9, 7)), computeDayFor(program, 8))
        // Неделя 3: extra=8 → base=2, remainder=2 → +3, +3, +2
        assertEquals(ProgramDay.Workout(15, exercise, listOf(11, 11, 8)), computeDayFor(program, 15))
    }

    @Test
    fun computeDayFor_scaledSetNeverBelowOne() {
        // Неделя 2: scale = 0.4; round(1×0.4)=0, round(2×0.4)=1 — минимум подтягивается до 1
        val program = template(workoutDay(listOf(1, 2)), progression = 0.4, weeklyAdd = 0)

        assertEquals(ProgramDay.Workout(8, exercise, listOf(1, 1)), computeDayFor(program, 8))
    }

    @Test
    fun computeDayFor_restDayGetsAbsoluteNumber() {
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.1, weeklyAdd = 0)

        // Выходной остаётся выходным и в масштабировании не участвует,
        // но получает абсолютный номер дня
        assertEquals(ProgramDay.Rest(2), computeDayFor(program, 2))
        assertEquals(ProgramDay.Rest(9), computeDayFor(program, 9))
    }

    @Test
    fun computeDayFor_daysMode_cyclesWithoutScaling() {
        val days = listOf(
            ProgramDay.Workout(1, exercise, listOf(5, 5)),
            ProgramDay.Rest(2),
            ProgramDay.Workout(3, exercise, listOf(3)),
        )
        // Усложнения шаблона в режиме готовых дней не применяются
        val program = TrainingProgram(TrainingProgram.Mode.DAYS, days, 9.9, 100, days)

        assertEquals(ProgramDay.Workout(4, exercise, listOf(5, 5)), computeDayFor(program, 4))
        assertEquals(ProgramDay.Rest(5), computeDayFor(program, 5))
        assertEquals(ProgramDay.Workout(6, exercise, listOf(3)), computeDayFor(program, 6))
    }

    @Test
    fun computeDayFor_progressionAndWeeklyAdd_combine() {
        // Оба усложнения сразу: масштаб применяется к подходу, прибавка распределяется поверх
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 1.1, weeklyAdd = 4)

        // Неделя 2: scale=1.1 → [9,9,7]; extra=4 → +2,+1,+1 → [11,10,8]
        assertEquals(ProgramDay.Workout(8, exercise, listOf(11, 10, 8)), computeDayFor(program, 8))
        // Неделя 3: scale=1.21 → [10,10,7]; extra=8 → +3,+3,+2 → [13,13,9]
        assertEquals(ProgramDay.Workout(15, exercise, listOf(13, 13, 9)), computeDayFor(program, 15))
    }

    @Test
    fun computeDayFor_scaleBelowOne_additiveCompensates() {
        // Затухание шаблона (progression < 1) вместе с аддитивной прибавкой:
        // прибавка начисляется уже к масштабированным подходам
        val program = template(workoutDay(listOf(8, 8, 6)), progression = 0.9, weeklyAdd = 2)

        // Неделя 2: scale=0.9 → round(7.2)=7, round(5.4)=5 → [7,7,5]; extra=2 → +1,+1,+0 → [8,8,5]
        assertEquals(ProgramDay.Workout(8, exercise, listOf(8, 8, 5)), computeDayFor(program, 8))
        // Неделя 3: scale=0.81 → round(6.48)=6, round(4.86)=5 → [6,6,5]; extra=4 → +2,+1,+1 → [8,7,6]
        assertEquals(ProgramDay.Workout(15, exercise, listOf(8, 7, 6)), computeDayFor(program, 15))
    }
}