package com.agy.remote.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Production-path JVM regression tests for CR-04 / ADR-005 §6:
 * - System reset failure must return FAILED, release the single-flight guard,
 *   and must never be reported as SYSTEM_APP_DATA_CLEARED.
 * - A concurrent reset request while one is in flight must be rejected.
 */
class SessionResetCoordinatorTest {

    @Test
    fun systemResetFailureReturnsFailedAndReleasesSingleFlight() {
        val coordinator = SessionResetCoordinator()

        val firstGeneration = coordinator.beginReset()
        assertNotNull("First reset must acquire the single-flight guard", firstGeneration)

        // Simulates OS rejecting clearApplicationUserData().
        val outcome = coordinator.completeSystemReset(
            generation = firstGeneration!!,
            clearedBySystem = false
        )

        assertEquals(ResetFinalOutcome.FAILED, outcome)

        // Data was not wiped by the OS: the coordinator must stay usable for a retry.
        val retryGeneration = coordinator.beginReset()
        assertNotNull("Retry must be allowed after a failed system reset", retryGeneration)
    }

    @Test
    fun systemResetSuccessReportsSystemAppDataCleared() {
        val coordinator = SessionResetCoordinator()

        val generation = coordinator.beginReset()
        assertNotNull(generation)

        val outcome = coordinator.completeSystemReset(
            generation = generation!!,
            clearedBySystem = true
        )

        assertEquals(ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED, outcome)
    }

    @Test
    fun concurrentBeginResetIsRejectedWhileResetInFlight() {
        val coordinator = SessionResetCoordinator()

        val first = coordinator.beginReset()
        assertNotNull(first)

        // Second caller while the first reset has not completed.
        val second = coordinator.beginReset()
        assertNull("Second reset must be ignored while one is in flight", second)

        val outcome = coordinator.completeSystemReset(
            generation = first!!,
            clearedBySystem = false
        )
        assertEquals(ResetFinalOutcome.FAILED, outcome)

        // After completion the guard is released and a new request can begin.
        assertNotNull(coordinator.beginReset())
    }
}