package com.sinch.verification.flashcall.verification.interceptor.retriever

import android.app.Activity
import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.sinch.logging.logger
import com.sinch.verification.core.internal.utils.ActivityTracker
import java.util.UUID

/**
 * Launches the Incoming Call Retriever consent screens through the
 * [ComponentActivity.activityResultRegistry] of the activity followed by [activityTracker], and
 * survives the activity being recreated (for example on rotation) while a screen is shown.
 *
 * When the activity is destroyed for a configuration change, its registry saves the pending launch
 * and the recreated activity keeps the result until a callback is registered for the same key. Once
 * the tracker reports the recreated activity, the same key is registered on it and the result is
 * received. If no new instance appears within [recreationTimeout], or the activity is destroyed for
 * good, the result is reported as null (consent not granted).
 * @param activityTracker Tracker following the activity hosting the verification UI.
 * @param recreationTimeout Maximum time in milliseconds to wait for the recreated activity.
 */
internal class ConsentLauncher(
    private val activityTracker: ActivityTracker,
    private val recreationTimeout: Long = DEFAULT_RECREATION_TIMEOUT
) {

    companion object {
        const val DEFAULT_RECREATION_TIMEOUT = 5000L
        private const val KEY_PREFIX = "com.sinch.verification.flashcall.retriever.consent."
    }

    private val logger = logger()
    private val handler = Handler(Looper.getMainLooper())
    private var pendingLaunch: PendingLaunch? = null

    /**
     * Current activity (the recreated instance after a configuration change), or null if it is gone
     * or not a [ComponentActivity].
     */
    val activity: ComponentActivity?
        get() = activityTracker.activity as? ComponentActivity

    /**
     * Launches the consent screen. A previous pending launch is cancelled.
     * @param pendingIntent Pending intent returned by the Incoming Call Retriever API.
     * @param onResult Invoked once with the result, or null if the activity is gone or the launch failed.
     */
    fun launch(pendingIntent: PendingIntent, onResult: (ActivityResult?) -> Unit) {
        val currentActivity = activity
        if (currentActivity == null) {
            onResult(null)
            return
        }
        pendingLaunch?.cancel()
        pendingLaunch = PendingLaunch(onResult).also {
            it.start(currentActivity, IntentSenderRequest.Builder(pendingIntent).build())
        }
    }

    /**
     * Cancels the pending launch; its callback is not invoked anymore.
     */
    fun cancel() {
        pendingLaunch?.cancel()
        pendingLaunch = null
    }

    private inner class PendingLaunch(
        private val onResult: (ActivityResult?) -> Unit
    ) : LifecycleEventObserver {

        private val key = KEY_PREFIX + UUID.randomUUID()
        private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
        private var ownerLifecycle: Lifecycle? = null
        private var awaitingRecreation = false
        private var finished = false

        private val recreationTimeoutRunnable = Runnable {
            logger.info("Activity was not recreated in time, consent result lost")
            finish(null)
        }

        private val replacementListener: (Activity) -> Unit = { newActivity ->
            if (newActivity is ComponentActivity) {
                logger.info("Activity recreated, reattaching the consent result callback")
                stopAwaitingRecreation()
                attach(newActivity)
            }
        }

        fun start(activity: ComponentActivity, request: IntentSenderRequest) {
            attach(activity)
            try {
                launcher?.launch(request)
            } catch (e: Exception) {
                logger.warn("Launching Incoming Call Retriever consent screen failed", e)
                finish(null)
            }
        }

        fun cancel() {
            finished = true
            release()
        }

        override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
            if (event != Lifecycle.Event.ON_DESTROY) return
            val destroyedActivity = source as? Activity
            // The registry already saved the pending launch for the recreated activity, so the old
            // launcher is dropped without unregistering it.
            ownerLifecycle?.removeObserver(this)
            ownerLifecycle = null
            launcher = null
            if (destroyedActivity != null && destroyedActivity.isChangingConfigurations) {
                logger.info("Activity destroyed for a configuration change while consent was shown")
                awaitRecreation()
            } else {
                logger.info("Activity destroyed while Incoming Call Retriever consent was shown")
                finish(null)
            }
        }

        private fun attach(activity: ComponentActivity) {
            ownerLifecycle = activity.lifecycle.also { it.addObserver(this) }
            // Registering delivers a result the recreated activity already holds for this key.
            val registered = activity.activityResultRegistry.register(
                key,
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result -> finish(result) }
            if (finished) registered.unregister() else launcher = registered
        }

        private fun awaitRecreation() {
            awaitingRecreation = true
            activityTracker.addReplacementListener(replacementListener)
            handler.postDelayed(recreationTimeoutRunnable, recreationTimeout)
        }

        private fun stopAwaitingRecreation() {
            if (!awaitingRecreation) return
            awaitingRecreation = false
            activityTracker.removeReplacementListener(replacementListener)
            handler.removeCallbacks(recreationTimeoutRunnable)
        }

        private fun finish(result: ActivityResult?) {
            if (finished) return
            finished = true
            release()
            if (pendingLaunch === this) pendingLaunch = null
            onResult(result)
        }

        private fun release() {
            launcher?.unregister()
            launcher = null
            ownerLifecycle?.removeObserver(this)
            ownerLifecycle = null
            stopAwaitingRecreation()
        }
    }
}
