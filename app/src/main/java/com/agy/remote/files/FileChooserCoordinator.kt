package com.agy.remote.files

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Pure-Kotlin generation-isolated callback tracker for file picker requests (CR-07 & EC-05).
 * Ensures every registered callback is resolved at most once and stale async results never
 * resolve a newer request.
 */
class FileChooserRequestTracker<T> {

    private var activeGeneration: Long = 0L
    private var activeCallback: ((T?) -> Unit)? = null

    fun beginRequest(onResolve: (T?) -> Unit): Long {
        cancelActive()
        activeGeneration++
        activeCallback = onResolve
        return activeGeneration
    }

    fun currentGeneration(): Long = activeGeneration

    fun hasPending(): Boolean = activeCallback != null

    fun resolve(generation: Long, value: T?): Boolean {
        if (generation != activeGeneration) {
            return false
        }
        val callback = activeCallback ?: return false
        activeCallback = null
        callback.invoke(value)
        return true
    }

    fun cancelActive(): Boolean {
        activeGeneration++
        val callback = activeCallback ?: return false
        activeCallback = null
        callback.invoke(null)
        return true
    }
}

/**
 * Pure-Kotlin single-flight gate for Activity Result launcher correlation (CR-07).
 *
 * - Only one picker launch may be outstanding at a time; the generation is captured at
 *   launch time, not when the result arrives.
 * - Cancelling the WebView callback does NOT release the gate: the late launcher result must
 *   still be consumed and discarded before another picker can start.
 * - A result is only applied when its launch generation still matches the active pending callback.
 */
class FileChooserLaunchGate {

    private var launchInFlight: Boolean = false
    private var launchedGeneration: Long = 0L

    fun canLaunchNewPicker(): Boolean = !launchInFlight

    fun onLaunchStarted(generation: Long) {
        launchedGeneration = generation
        launchInFlight = true
    }

    fun onLaunchFailed() {
        launchInFlight = false
    }

    /** Returns the generation captured at launch time, or null when no launch is in flight. */
    fun onResultReceived(): Long? {
        if (!launchInFlight) return null
        launchInFlight = false
        return launchedGeneration
    }

    fun isResultForActiveRequest(
        launchedGeneration: Long,
        activeGeneration: Long,
        hasPendingCallback: Boolean
    ): Boolean = hasPendingCallback && launchedGeneration == activeGeneration
}

/**
 * Production pure-Kotlin orchestration helper used directly by [FileChooserCoordinator] (CR-07).
 *
 * Encapsulates single-flight launch ordering (`onLaunchStarted` strictly BEFORE `dispatchPicker`),
 * synchronous/asynchronous result delivery correlation, validation completion, and cancellation
 * so JVM regression tests exercise the exact production state-machine path.
 */
class FileChooserFlowOrchestrator<T, P>(
    private val requestTracker: FileChooserRequestTracker<T> = FileChooserRequestTracker(),
    private val launchGate: FileChooserLaunchGate = FileChooserLaunchGate()
) {

    fun canLaunchNewPicker(): Boolean = launchGate.canLaunchNewPicker()

    fun hasPendingCallback(): Boolean = requestTracker.hasPending()

    fun startPicker(
        payload: P,
        onResolve: (T?) -> Unit,
        cancelPreviousValidation: () -> Unit = {},
        dispatchPicker: (P) -> Unit,
        onLaunchError: () -> Unit = {}
    ): Boolean {
        // CR-07: Reject overlapping picker requests with null without disturbing the in-flight picker.
        if (!launchGate.canLaunchNewPicker()) {
            onResolve(null)
            return true
        }

        cancelPreviousValidation()
        requestTracker.cancelActive()
        val generation = requestTracker.beginRequest(onResolve)

        return try {
            // CR-07: Mark the launch gate BEFORE dispatching the intent so both synchronous
            // re-entrant requests AND synchronous result delivery inside dispatchPicker()
            // observe the busy gate and exact launch-time generation.
            launchGate.onLaunchStarted(generation)
            dispatchPicker(payload)
            true
        } catch (_: RuntimeException) {
            launchGate.onLaunchFailed()
            requestTracker.resolve(generation, null)
            onLaunchError()
            true
        }
    }

    fun onActivityResultDelivered(
        resultOk: Boolean,
        hasRawSelection: Boolean,
        onValidateAsync: (generation: Long) -> Unit
    ): Long? {
        val expectedGeneration = launchGate.onResultReceived() ?: return null
        if (!launchGate.isResultForActiveRequest(
                launchedGeneration = expectedGeneration,
                activeGeneration = requestTracker.currentGeneration(),
                hasPendingCallback = requestTracker.hasPending()
            )
        ) {
            return null
        }

        if (!resultOk || !hasRawSelection) {
            requestTracker.resolve(expectedGeneration, null)
            return expectedGeneration
        }

        onValidateAsync(expectedGeneration)
        return expectedGeneration
    }

    fun completeValidation(
        generation: Long,
        activityAlive: Boolean,
        validatedSelection: T?,
        onInvalidSelectionResolved: () -> Unit = {}
    ): Boolean {
        if (!activityAlive) {
            return requestTracker.resolve(generation, null)
        }
        if (validatedSelection == null) {
            val resolved = requestTracker.resolve(generation, null)
            if (resolved) {
                onInvalidSelectionResolved()
            }
            return resolved
        }
        return requestTracker.resolve(generation, validatedSelection)
    }

    /**
     * Cancels the WebView callback and any in-flight validation, while deliberately keeping the
     * launch gate busy until any outstanding Activity Result is received and discarded.
     */
    fun cancelPending(cancelValidation: () -> Unit = {}) {
        cancelValidation()
        requestTracker.cancelActive()
    }
}

/**
 * Coordinates scoped Storage Access Framework file uploads for WebView (ADR-004 §5, EC-05, CR-07).
 *
 * Guarantees:
 * - Delegates all launch-gate, generation correlation, and single-callback invariants to
 *   [FileChooserFlowOrchestrator].
 * - URI readability checks run off the main thread on [ioDispatcher]; stale I/O results never
 *   resolve newer requests.
 * - No broad storage permissions; only readable content:// URIs outside app-private authorities.
 */
class FileChooserCoordinator(
    private val activity: ComponentActivity,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onUserMessage: (String) -> Unit
) {

    companion object {
        const val MAX_SELECTED_FILES: Int = 20
        private val SAFE_MIME_TYPE_REGEX = Regex("^[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_*-]+$")

        fun sanitizeAcceptTypes(acceptTypes: Array<String>?): Array<String> {
            if (acceptTypes == null) return emptyArray()
            val valid = LinkedHashSet<String>()
            for (raw in acceptTypes) {
                val trimmed = raw.trim().lowercase(Locale.ROOT)
                if (trimmed.isEmpty() || trimmed == "*/*") continue
                if (SAFE_MIME_TYPE_REGEX.matches(trimmed)) {
                    valid.add(trimmed)
                }
            }
            return valid.toTypedArray()
        }

        fun isAllowedPickerUriScheme(scheme: String?): Boolean {
            return scheme?.lowercase(Locale.ROOT) == "content"
        }

        fun isPrivateAppAuthority(authority: String?, appPackageName: String): Boolean {
            if (authority.isNullOrBlank() || appPackageName.isBlank()) return false
            val normalizedAuth = authority.lowercase(Locale.ROOT)
            val normalizedPkg = appPackageName.lowercase(Locale.ROOT)
            return normalizedAuth == normalizedPkg || normalizedAuth.startsWith("$normalizedPkg.")
        }
    }

    private val orchestrator = FileChooserFlowOrchestrator<Array<Uri>, Intent>()
    private var validationJob: Job? = null

    private val launcher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            handlePickerResult(result)
        }

    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams?
    ): Boolean {
        val allowMultiple =
            fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val acceptTypes = sanitizeAcceptTypes(fileChooserParams?.acceptTypes)

        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            if (acceptTypes.isNotEmpty()) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes)
            }
            if (allowMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        return orchestrator.startPicker(
            payload = intent,
            onResolve = { uris ->
                try {
                    if (uris == null) {
                        filePathCallback.onReceiveValue(null)
                    } else {
                        filePathCallback.onReceiveValue(uris)
                    }
                } catch (_: RuntimeException) {
                    // Avoid crashing if WebView has already been destroyed.
                }
            },
            cancelPreviousValidation = {
                validationJob?.cancel()
                validationJob = null
            },
            dispatchPicker = { pickerIntent ->
                try {
                    launcher.launch(pickerIntent)
                } catch (e: ActivityNotFoundException) {
                    throw e
                }
            },
            onLaunchError = {
                onUserMessage(activity.getString(com.agy.remote.R.string.upload_picker_unavailable))
            }
        )
    }

    fun cancelPending() {
        orchestrator.cancelPending {
            validationJob?.cancel()
            validationJob = null
        }
    }

    private fun handlePickerResult(result: ActivityResult) {
        val intentData = result.data
        val rawUris = if (result.resultCode == Activity.RESULT_OK && intentData != null) {
            extractRawUris(intentData)
        } else {
            emptyList()
        }

        orchestrator.onActivityResultDelivered(
            resultOk = result.resultCode == Activity.RESULT_OK && intentData != null,
            hasRawSelection = rawUris.isNotEmpty()
        ) { expectedGeneration ->
            val appContext = activity.applicationContext
            validationJob?.cancel()
            validationJob = activity.lifecycleScope.launch {
                val validated = withContext(ioDispatcher) {
                    validateReadableUris(appContext, rawUris)
                }
                val alive = !activity.isFinishing && !activity.isDestroyed
                orchestrator.completeValidation(
                    generation = expectedGeneration,
                    activityAlive = alive,
                    validatedSelection = validated.takeIf { it.isNotEmpty() }?.toTypedArray(),
                    onInvalidSelectionResolved = {
                        onUserMessage(
                            activity.getString(com.agy.remote.R.string.upload_invalid_selection)
                        )
                    }
                )
            }
        }
    }

    private fun extractRawUris(data: Intent): List<Uri> {
        val result = ArrayList<Uri>()
        val clipData = data.clipData
        if (clipData != null && clipData.itemCount > 0) {
            val count = minOf(clipData.itemCount, MAX_SELECTED_FILES)
            for (i in 0 until count) {
                clipData.getItemAt(i)?.uri?.let { result.add(it) }
            }
        } else {
            data.data?.let { result.add(it) }
        }
        return result
    }

    private fun validateReadableUris(context: Context, uris: List<Uri>): List<Uri> {
        val appPkg = context.packageName
        val valid = ArrayList<Uri>(uris.size)
        for (uri in uris) {
            if (!isAllowedPickerUriScheme(uri.scheme)) continue
            if (isPrivateAppAuthority(uri.authority, appPkg)) continue
            if (!isUriReadable(context, uri)) continue
            valid.add(uri)
        }
        return valid
    }

    private fun isUriReadable(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: java.io.IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }
}
