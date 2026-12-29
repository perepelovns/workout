package com.fitdev.workout.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation tests for calendar logic in TrackerRepository.
 * These tests run on device/emulator where Android APIs are available.
 */
@RunWith(AndroidJUnit4::class)
class TrackerRepositoryCalendarTest {

    private lateinit var repo: TrackerRepository
    private lateinit var context: android.content.Context
    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        prefs = context.getSharedPreferences("push_pull_tracker", android.content.Context.MODE_PRIVATE)
        // Clear prefs before each test
        prefs.edit().clear().commit()
        repo = TrackerRepository(context)
    }

    @After
    fun tearDown() {
        // Clean up after each test
        prefs.edit().clear().commit()
    }

    @Test
    fun syncWithCalendar_doesNotCrash_onFirstLaunch_withEmptyPrefs() {
        // This was the original NPE bug — should not crash
        repo.syncWithCalendar()
        assertEquals(1, repo.currentDayNumber)
    }

    @Test
    fun syncWithCalendar_advancesDay_whenAnchorIsBehindToday() {
        // Simulate: anchor was 3 days ago, current day was 1
        val today = java.time.LocalDate.now().toEpochDay()
        val threeDaysAgo = today - 3
        
        prefs.edit()
            .putInt("current_day", 1)
            .putLong("program_anchor_epoch_day", threeDaysAgo)
            .commit()
        
        repo = TrackerRepository(context)
        repo.syncWithCalendar()
        
        // Should have advanced by at least 3 days
        assertTrue(repo.currentDayNumber >= 4)
    }

    @Test
    fun repsForDay_returnsEmptyMap_forDayWithNoWorkouts() {
        // This was the NPE bug — null prefs should return empty map, not crash
        val reps = repo.repsForDay(999)
        assertTrue(reps.isEmpty())
    }

    @Test
    fun logWorkout_andRepsForDay_roundTripCorrectly() {
        val dayNumber = 1
        val exercise = ExerciseDef("test_ex", "Test Exercise")
        val reps = 10
        
        repo.logWorkout(dayNumber, exercise, reps)
        val stored = repo.repsForDay(dayNumber)
        
        assertEquals(reps, stored["test_ex"])
    }

    @Test
    fun pendingWorkoutDays_collectsMissedWorkoutDays_afterSync() {
        // Simulate: anchor 5 days behind, so sync should collect missed days
        val today = java.time.LocalDate.now().toEpochDay()
        prefs.edit()
            .putInt("current_day", 1)
            .putLong("program_anchor_epoch_day", today - 5)
            .commit()
        
        repo = TrackerRepository(context)
        repo.syncWithCalendar()
        
        val pending = repo.pendingWorkoutDays()
        // Should have collected missed workout days (depends on program template)
        assertTrue(pending.isNotEmpty())
    }

    @Test
    fun skipWorkoutDay_marksDayAsSkipped_andExcludesFromPending() {
        val dayNumber = 1
        repo.skipWorkoutDay(dayNumber)
        
        assertTrue(repo.isDaySkipped(dayNumber))
        
        // After sync, skipped day should not appear in pending
        repo.syncWithCalendar()
        assertFalse(repo.pendingWorkoutDays().contains(dayNumber))
    }

    @Test
    fun resolvePendingWorkout_withTrainedFalse_marksDaySkipped() {
        // First, create a pending day via sync
        val today = java.time.LocalDate.now().toEpochDay()
        prefs.edit()
            .putInt("current_day", 1)
            .putLong("program_anchor_epoch_day", today - 3)
            .commit()
        
        repo = TrackerRepository(context)
        repo.syncWithCalendar()
        
        val pending = repo.pendingWorkoutDays()
        assertTrue(pending.isNotEmpty())
        
        val dayToResolve = pending.first()
        repo.resolvePendingWorkout(dayToResolve, trained = false)
        
        // Day should no longer be pending
        assertFalse(repo.pendingWorkoutDays().contains(dayToResolve))
        // Day should be marked skipped
        assertTrue(repo.isDaySkipped(dayToResolve))
    }

    @Test
    fun resolvePendingWorkout_withTrainedTrue_logsWorkout() {
        // First, create a pending day via sync
        val today = java.time.LocalDate.now().toEpochDay()
        prefs.edit()
            .putInt("current_day", 1)
            .putLong("program_anchor_epoch_day", today - 3)
            .commit()
        
        repo = TrackerRepository(context)
        repo.syncWithCalendar()
        
        val pending = repo.pendingWorkoutDays()
        assertTrue(pending.isNotEmpty())
        
        val dayToResolve = pending.first()
        repo.resolvePendingWorkout(dayToResolve, trained = true)
        
        // Day should no longer be pending
        assertFalse(repo.pendingWorkoutDays().contains(dayToResolve))
        // Workout should be logged
        val reps = repo.repsForDay(dayToResolve)
        assertTrue(reps.isNotEmpty())
    }

    @Test
    fun streak_increasesOnWorkoutDay() {
        assertEquals(0, repo.streakDays)
        
        repo.completeWorkout()
        assertEquals(1, repo.streakDays)
    }

    @Test
    fun completeWorkout_doesNotIncreaseStreak_twiceOnSameDay() {
        repo.completeWorkout()
        val firstStreak = repo.streakDays
        
        repo.completeWorkout()
        assertEquals(firstStreak, repo.streakDays)
    }

    @Test
    fun completeWorkout_doesNotCrash_withEmptyPrefs() {
        // Should not throw
        repo.completeWorkout()
        assertTrue(repo.streakDays >= 0)
    }

    @Test
    fun repsForDay_handlesLegacyPackedInt_format() {
        // Legacy format: packed int in prefs
        val dayNumber = 1
        val packedInt = 10 * 1000 + 5  // push_ups=10, pull_ups=5 (assuming LOG_PACK=1000)
        prefs.edit().putInt("log_day_$dayNumber", packedInt).commit()
        
        repo = TrackerRepository(context)
        val reps = repo.repsForDay(dayNumber)
        
        // Should migrate to map format
        assertTrue(reps.isNotEmpty())
    }
}