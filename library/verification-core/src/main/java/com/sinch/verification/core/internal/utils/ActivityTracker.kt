package com.sinch.verification.core.internal.utils

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import com.sinch.logging.logger
import java.lang.ref.WeakReference

/**
 * Keeps track of the activity hosting a verification across configuration changes (for example
 * rotation). When the tracked activity is destroyed for a configuration change, the next activity of
 * the same class created in the same task becomes the tracked one and the listeners are notified.
 * The activity is held weakly. Tracking works only between [start] and [stop].
 * @param activity Activity hosting the verification UI.
 */
class ActivityTracker(activity: Activity) {

    private val logger = logger()
    /** Application of the tracked activity. */
    val application: Application = activity.application
    private val trackedClass: Class<out Activity> = activity.javaClass
    private val trackedTaskId: Int = activity.taskId
    private var activityRef = WeakReference(activity)
    private var awaitingRecreation = false
    private var started = false
    private val replacementListeners = mutableListOf<(Activity) -> Unit>()

    /**
     * The tracked activity, or null if it was destroyed and not (yet) recreated or is finishing.
     */
    val activity: Activity?
        get() = activityRef.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    private val callbacks = object : Application.ActivityLifecycleCallbacks {

        override fun onActivityDestroyed(activity: Activity) {
            if (activity === activityRef.get()) {
                awaitingRecreation = activity.isChangingConfigurations
            }
        }

        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) =
            onNewActivity(activity)

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            // Before Android 10 there is no post-created callback.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) onNewActivity(activity)
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }

    /**
     * Starts following the activity across configuration changes.
     */
    fun start() {
        if (started) return
        started = true
        application.registerActivityLifecycleCallbacks(callbacks)
    }

    /**
     * Stops following the activity and removes all listeners.
     */
    fun stop() {
        if (!started) return
        started = false
        application.unregisterActivityLifecycleCallbacks(callbacks)
        replacementListeners.clear()
        awaitingRecreation = false
    }

    /**
     * Adds a listener invoked with the new activity when the tracked one is recreated.
     */
    fun addReplacementListener(listener: (Activity) -> Unit) {
        replacementListeners += listener
    }

    /**
     * Removes a listener added with [addReplacementListener].
     */
    fun removeReplacementListener(listener: (Activity) -> Unit) {
        replacementListeners -= listener
    }

    private fun onNewActivity(activity: Activity) {
        if (!awaitingRecreation ||
            activity.javaClass != trackedClass ||
            activity.taskId != trackedTaskId
        ) {
            return
        }
        logger.debug("Tracked activity recreated after a configuration change")
        awaitingRecreation = false
        activityRef = WeakReference(activity)
        replacementListeners.toList().forEach { it(activity) }
    }
}
