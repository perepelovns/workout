package com.fitdev.workout.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for pure calendar sync logic — runs on JVM without Android dependencies.
 */
class CalendarSyncTest {

    private fun workoutDay(dayNumber: Int, exerciseKey: String = "test"): ProgramDay.Workout =
        ProgramDay.Workout(dayNumber, ExerciseDef(exerciseKey, "Test"), listOf(5, 5, 5))

    private fun restDay(dayNumber: Int): ProgramDay.Rest = ProgramDay.Rest(dayNumber)

    @Test
    fun computeCalendarSync_noAdvance_whenAnchorEqualsToday() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 100L,
            dayFor = { day -> restDay(day) },
            repsForDay = { emptyMap() },
            skipped = emptySet(),
        )
        assertEquals(1, result.newCurrentDay)
        assertEquals(100L, result.newAnchorEpochDay)
        assertTrue(result.autoAckedRests.isEmpty())
        assertTrue(result.missedWorkouts.isEmpty())
    }

    @Test
    fun computeCalendarSync_advancesByOneDay() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 101L,
            dayFor = { day -> restDay(day) },
            repsForDay = { emptyMap() },
            skipped = emptySet(),
        )
        assertEquals(2, result.newCurrentDay)
        assertEquals(101L, result.newAnchorEpochDay)
        assertEquals(listOf(1), result.autoAckedRests)
    }

    @Test
    fun computeCalendarSync_collectsMissedWorkouts() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 103L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { emptyMap() },
            skipped = emptySet(),
        )
        assertEquals(4, result.newCurrentDay)
        assertEquals(listOf(1, 2, 3), result.missedWorkouts)
    }

    @Test
    fun computeCalendarSync_skipsWorkoutsWithReps() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 102L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { day -> if (day == 1) mapOf("test" to 10) else emptyMap() },
            skipped = emptySet(),
        )
        assertEquals(3, result.newCurrentDay)
        assertEquals(listOf(2), result.missedWorkouts) // day 1 has reps, not missed
    }

    @Test
    fun computeCalendarSync_respectsSkippedDays() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 103L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { emptyMap() },
            skipped = setOf(2),
        )
        assertEquals(4, result.newCurrentDay)
        assertEquals(listOf(1, 3), result.missedWorkouts) // day 2 skipped
    }

    @Test
    fun computeCalendarSync_mixedRestAndWorkout() {
        val result = computeCalendarSync(
            currentDay = 1,
            anchorEpochDay = 100L,
            todayEpochDay = 104L,
            dayFor = { day -> if (day % 2 == 0) restDay(day) else workoutDay(day) },
            repsForDay = { emptyMap() },
            skipped = emptySet(),
        )
        assertEquals(5, result.newCurrentDay)
        assertEquals(listOf(2, 4), result.autoAckedRests)
        assertEquals(listOf(1, 3), result.missedWorkouts)
    }

    @Test
    fun computeStreak_countsConsecutiveWorkoutDays() {
        val streak = computeStreak(
            currentDay = 5,
            lastWorkoutEpochDay = 100L, // today's workout counted
            todayEpochDay = 100L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { day -> if (day in 1..4) mapOf("test" to 10) else emptyMap() },
        )
        assertEquals(5, streak) // today (1) + days 4, 3, 2, 1 all have reps
    }

    @Test
    fun computeStreak_restDaysDoNotBreakStreak() {
        val streak = computeStreak(
            currentDay = 5,
            lastWorkoutEpochDay = -1L,
            todayEpochDay = 100L,
            dayFor = { day -> if (day == 3) restDay(day) else workoutDay(day) },
            repsForDay = { day -> if (day != 3) mapOf("test" to 10) else emptyMap() },
        )
        assertEquals(4, streak) // days 4, 2, 1 have reps, day 3 is rest (doesn't break)
    }

    @Test
    fun computeStreak_todayWorkoutCountsAsOne() {
        val streak = computeStreak(
            currentDay = 3,
            lastWorkoutEpochDay = 100L, // today
            todayEpochDay = 100L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { day -> if (day == 2) mapOf("test" to 10) else emptyMap() },
        )
        assertEquals(2, streak) // today (1) + yesterday (1)
    }

    @Test
    fun computeStreak_noWorkoutToday_startsFromZero() {
        val streak = computeStreak(
            currentDay = 3,
            lastWorkoutEpochDay = 99L, // yesterday
            todayEpochDay = 100L,
            dayFor = { day -> workoutDay(day) },
            repsForDay = { day -> if (day == 2) mapOf("test" to 10) else emptyMap() },
        )
        assertEquals(1, streak) // only yesterday counts
    }
}