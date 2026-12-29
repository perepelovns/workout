package com.fitdev.workout.data

/**
 * Pure calendar sync logic — extracted from TrackerRepository.syncWithCalendar().
 * These functions have no Android dependencies and can be unit-tested on JVM.
 */

/** Result of calendar sync: which days to advance, which rests to ack, which workouts are pending. */
data class CalendarSyncResult(
    val newCurrentDay: Int,
    val newAnchorEpochDay: Long,
    val autoAckedRests: List<Int>,
    val missedWorkouts: List<Int>,
)

/**
 * Compute calendar sync without side effects.
 *
 * @param currentDay current program day number (1-based)
 * @param anchorEpochDay epoch day of current program day
 * @param todayEpochDay today's epoch day
 * @param dayFor function to get ProgramDay for a given day number
 * @param repsForDay function to get workout reps for a day (empty = not done)
 * @param skipped set of manually skipped days
 * @return CalendarSyncResult with computed changes
 */
fun computeCalendarSync(
    currentDay: Int,
    anchorEpochDay: Long,
    todayEpochDay: Long,
    dayFor: (Int) -> ProgramDay,
    repsForDay: (Int) -> Map<String, Int>,
    skipped: Set<Int>,
): CalendarSyncResult {
    var day = currentDay
    var anchor = anchorEpochDay
    val autoAckedRests = mutableListOf<Int>()
    val missedWorkouts = mutableListOf<Int>()

    while (anchor < todayEpochDay) {
        val programDay = dayFor(day)
        when {
            programDay is ProgramDay.Rest -> autoAckedRests += day
            programDay is ProgramDay.Workout && day !in skipped && repsForDay(day).isEmpty() ->
                missedWorkouts += day
        }
        day++
        anchor++
    }

    return CalendarSyncResult(
        newCurrentDay = day,
        newAnchorEpochDay = anchor,
        autoAckedRests = autoAckedRests,
        missedWorkouts = missedWorkouts,
    )
}

/**
 * Compute streak from history — pure logic without Android dependencies.
 *
 * @param currentDay current program day number
 * @param lastWorkoutEpochDay epoch day of last workout (-1 if none)
 * @param todayEpochDay today's epoch day
 * @param dayFor function to get ProgramDay for a given day number
 * @param repsForDay function to get workout reps for a day
 * @return computed streak count
 */
fun computeStreak(
    currentDay: Int,
    lastWorkoutEpochDay: Long,
    todayEpochDay: Long,
    dayFor: (Int) -> ProgramDay,
    repsForDay: (Int) -> Map<String, Int>,
): Int {
    var streak = if (lastWorkoutEpochDay == todayEpochDay) 1 else 0
    var day = currentDay - 1

    while (day >= 1) {
        val d = dayFor(day)
        val counted = d is ProgramDay.Rest ||
            (d is ProgramDay.Workout && repsForDay(day).isNotEmpty())
        if (!counted) break
        streak++
        day--
    }

    return streak
}