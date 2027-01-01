package com.agy.remote.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM production-path regression tests for CR-07 (R3 §3.3 / Priority 3):
 * Exercises [FileChooserFlowOrchestrator] directly (the exact orchestration helper invoked by
 * [FileChooserCoordinator]) to prove launch ordering, synchronous re-entrancy rejection,
 * synchronous result delivery BEFORE dispatch returns, launch exceptions, late results,
 * unreadable selections, and Activity destruction.
 */
class FileChooserLaunchGateAndCorrelationTest {

    @Test
    fun productionOrchestratorRejectsReentrantPickerDuringSynchronousDispatch() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val firstResolved = ArrayList<List<String>?>()
        val secondResolved = ArrayList<List<String>?>()
        var dispatchCount = 0

        orchestrator.startPicker(
            payload = "picker-1",
            onResolve = { firstResolved.add(it) },
            dispatchPicker = {
                dispatchCount++
                // Re-entrant onShowFileChooser firing synchronously inside launcher.launch():
                // MUST be rejected immediately with null without starting a second picker.
                orchestrator.startPicker(
                    payload = "picker-2",
                    onResolve = { secondResolved.add(it) },
                    dispatchPicker = { dispatchCount++ }
                )
            }
        )

        assertEquals("Only one picker launch may be dispatched", 1, dispatchCount)
        assertEquals(listOf<List<String>?>(null), secondResolved)
        assertTrue("First callback must remain pending", orchestrator.hasPendingCallback())
        assertFalse("Gate must remain busy until result arrives", orchestrator.canLaunchNewPicker())

        // Async result for picker-1 arrives and resolves first callback exactly once.
        val deliveredGen = orchestrator.onActivityResultDelivered(
            resultOk = true,
            hasRawSelection = true
        ) { gen ->
            assertTrue(orchestrator.completeValidation(gen, activityAlive = true, validatedSelection = listOf("uri-1")))
        }
        assertTrue(deliveredGen != null)
        assertEquals(listOf<List<String>?>(listOf("uri-1")), firstResolved)
        assertTrue(orchestrator.canLaunchNewPicker())
    }

    /**
     * Production-path CR-07 proof: result delivered synchronously INSIDE `dispatchPicker()`
     * BEFORE `launcher.launch()` returns. If production code reverted to calling
     * `onLaunchStarted()` after `dispatchPicker()`, this test fails immediately.
     */
    @Test
    fun productionOrchestratorHandlesSynchronousResultDeliveryInsideLaunch() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val resolved = ArrayList<List<String>?>()
        var launchErrorCount = 0

        orchestrator.startPicker(
            payload = "sync-picker",
            onResolve = { resolved.add(it) },
            dispatchPicker = {
                // Simulate ActivityResultRegistry delivering result synchronously before launch returns.
                val gen = orchestrator.onActivityResultDelivered(
                    resultOk = true,
                    hasRawSelection = true
                ) { capturedGen ->
                    assertTrue(
                        orchestrator.completeValidation(
                            generation = capturedGen,
                            activityAlive = true,
                            validatedSelection = listOf("content://docs/file-1")
                        )
                    )
                }
                assertTrue("Result must correlate with launch-time generation", gen != null)
            },
            onLaunchError = { launchErrorCount++ }
        )

        assertEquals(0, launchErrorCount)
        assertEquals(listOf<List<String>?>(listOf("content://docs/file-1")), resolved)
        assertFalse(orchestrator.hasPendingCallback())
        assertTrue("Gate must reopen after synchronous delivery", orchestrator.canLaunchNewPicker())

        // Subsequent picker can launch cleanly.
        val nextResolved = ArrayList<List<String>?>()
        orchestrator.startPicker(
            payload = "next-picker",
            onResolve = { nextResolved.add(it) },
            dispatchPicker = {
                orchestrator.onActivityResultDelivered(resultOk = false, hasRawSelection = false) {}
            }
        )
        assertEquals(listOf<List<String>?>(null), nextResolved)
    }

    @Test
    fun productionOrchestratorDiscardsLateResultForCancelledRequestAndAllowsNextRequest() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val resolvedA = ArrayList<List<String>?>()
        val resolvedB = ArrayList<List<String>?>()
        var validationCancelled = 0

        orchestrator.startPicker(
            payload = "picker-A",
            onResolve = { resolvedA.add(it) },
            dispatchPicker = { /* async */ }
        )
        orchestrator.cancelPending { validationCancelled++ }

        assertEquals(1, validationCancelled)
        assertEquals(listOf<List<String>?>(null), resolvedA)
        assertFalse("Gate stays busy until late result for picker-A is consumed", orchestrator.canLaunchNewPicker())

        // While gate is busy, another request is rejected with null.
        val rejectedDuringBusy = ArrayList<List<String>?>()
        orchestrator.startPicker(
            payload = "picker-rejected",
            onResolve = { rejectedDuringBusy.add(it) },
            dispatchPicker = { throw AssertionError("Must not dispatch while previous result is unconsumed") }
        )
        assertEquals(listOf<List<String>?>(null), rejectedDuringBusy)

        // Late result A arrives: consumed to release gate, discarded without validation.
        var asyncValidationCalled = false
        val lateGen = orchestrator.onActivityResultDelivered(resultOk = true, hasRawSelection = true) {
            asyncValidationCalled = true
        }
        assertNull(lateGen)
        assertFalse(asyncValidationCalled)
        assertTrue(orchestrator.canLaunchNewPicker())

        // Request B now launches and succeeds.
        orchestrator.startPicker(
            payload = "picker-B",
            onResolve = { resolvedB.add(it) },
            dispatchPicker = {
                orchestrator.onActivityResultDelivered(resultOk = true, hasRawSelection = true) { genB ->
                    assertTrue(orchestrator.completeValidation(genB, activityAlive = true, validatedSelection = listOf("B")))
                }
            }
        )
        assertEquals(listOf<List<String>?>(listOf("B")), resolvedB)
    }

    @Test
    fun productionOrchestratorResolvesUnreadableSelectionOnceWithNullAndNotifiesUser() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val resolved = ArrayList<List<String>?>()
        var invalidNotifications = 0
        var capturedGen: Long? = null

        orchestrator.startPicker(
            payload = "picker",
            onResolve = { resolved.add(it) },
            dispatchPicker = { /* async */ }
        )
        orchestrator.onActivityResultDelivered(resultOk = true, hasRawSelection = true) { gen ->
            capturedGen = gen
        }

        assertTrue(
            orchestrator.completeValidation(
                generation = capturedGen!!,
                activityAlive = true,
                validatedSelection = null,
                onInvalidSelectionResolved = { invalidNotifications++ }
            )
        )
        // Duplicate completion ignored.
        assertFalse(
            orchestrator.completeValidation(
                generation = capturedGen!!,
                activityAlive = true,
                validatedSelection = null,
                onInvalidSelectionResolved = { invalidNotifications++ }
            )
        )
        assertEquals(1, invalidNotifications)
        assertEquals(listOf<List<String>?>(null), resolved)
    }

    @Test
    fun productionOrchestratorResolvesNullWhenActivityDestroyedDuringAsyncValidation() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val resolved = ArrayList<List<String>?>()
        var capturedGen: Long? = null

        orchestrator.startPicker(
            payload = "picker",
            onResolve = { resolved.add(it) },
            dispatchPicker = { /* async */ }
        )
        orchestrator.onActivityResultDelivered(resultOk = true, hasRawSelection = true) { gen ->
            capturedGen = gen
        }

        assertTrue(
            orchestrator.completeValidation(
                generation = capturedGen!!,
                activityAlive = false,
                validatedSelection = listOf("content://docs/should-not-deliver")
            )
        )
        assertEquals(listOf<List<String>?>(null), resolved)
        assertTrue(orchestrator.canLaunchNewPicker())
    }

    @Test
    fun productionOrchestratorHandlesLaunchExceptionReleasesGateAndResolvesOnce() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        val resolved = ArrayList<List<String>?>()
        var errorCallbacks = 0

        orchestrator.startPicker(
            payload = "missing-picker",
            onResolve = { resolved.add(it) },
            dispatchPicker = { throw IllegalStateException("No picker activity") },
            onLaunchError = { errorCallbacks++ }
        )

        assertEquals(1, errorCallbacks)
        assertEquals(listOf<List<String>?>(null), resolved)
        assertTrue(orchestrator.canLaunchNewPicker())
        assertFalse(orchestrator.hasPendingCallback())
    }

    @Test
    fun strayPickerResultWithoutLaunchIsIgnored() {
        val orchestrator = FileChooserFlowOrchestrator<List<String>, String>()
        var validationStarted = false
        assertNull(
            orchestrator.onActivityResultDelivered(resultOk = true, hasRawSelection = true) {
                validationStarted = true
            }
        )
        assertFalse(validationStarted)
    }
}
