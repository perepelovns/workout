package com.fitdev.workout.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for the metric max_exercise — record for a specific exercise:
 * progress must be taken from the record of the specified exercise, not from the overall best one
 * (best_max). Also protects the exercise keys of the built-in achievement list.
 */
class AchievementDefTest {

    private val stats = AchievementStats(
        workoutsCount = 3,
        streakDays = 2,
        adhocWorkoutsCount = 1,
        level = 4,
        bestMax = 30,
        exercisesWithMax = 2,
        maxes = mapOf("pull_ups" to 5, "push_ups" to 30),
    )

    @Test
    fun current_maxExercise_readsRecordOfSpecifiedExercise() {
        val def = AchievementDef("🦅", "Test", "Test", AchievementMetric.MAX_EXERCISE, 5, "pull_ups")
        assertEquals(5, def.current(stats))
    }

    @Test
    fun current_maxExercise_otherExerciseRecordDoesNotCount() {
        // The max for push_ups is 30, but the achievement is about pull-ups — an unknown exercise should not give progress
        val def = AchievementDef("🦅", "Test", "Test", AchievementMetric.MAX_EXERCISE, 5, "squat")
        assertEquals(0, def.current(stats))
    }

    @Test
    fun current_maxExercise_withoutKey_isZero() {
        val def = AchievementDef("🦅", "Test", "Test", AchievementMetric.MAX_EXERCISE, 5)
        assertEquals(0, def.current(stats))
    }

    @Test
    fun current_otherMetrics_notDependentOnMaxes() {
        assertEquals(3, AchievementDef("💪", "Test", "Test", AchievementMetric.WORKOUTS, 10).current(stats))
        assertEquals(2, AchievementDef("🔥", "Test", "Test", AchievementMetric.STREAK, 7).current(stats))
        assertEquals(30, AchievementDef("🏆", "Test", "Test", AchievementMetric.BEST_MAX, 10).current(stats))
        assertEquals(2, AchievementDef("🧠", "Test", "Test", AchievementMetric.MAX_EXERCISES, 3).current(stats))
    }

    @Test
    fun toAchievement_maxExercise_progressAndUnlock() {
        val def = AchievementDef("🦅", "Test", "Test", AchievementMetric.MAX_EXERCISE, 5, "pull_ups")
        val achievement = def.toAchievement(stats)
        assertEquals(5, achievement.current)
        assertEquals(1f, achievement.progress, 0.0001f)
        assertEquals(true, achievement.unlocked)
    }

    @Test
    fun defaultAchievements_exerciseMetricsHaveProgramKeys() {
        // Exercise-specific built-in achievements must only reference exercises from the default program
        val keys = DEFAULT_ACHIEVEMENTS
            .filter { it.metric == AchievementMetric.MAX_EXERCISE }
            .map { it.exerciseKey }
        assertEquals(setOf("pull_ups", "push_ups"), keys.toSet())
    }
}