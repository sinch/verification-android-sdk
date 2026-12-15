package com.sinch.verificationcore

import android.app.Activity
import android.os.Build
import com.sinch.verification.core.internal.utils.ActivityTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class ActivityTrackerTests {

    private val controller = Robolectric.buildActivity(Activity::class.java).setup()

    @Test
    fun testFollowsRecreatedActivity() {
        val tracker = ActivityTracker(controller.get()).apply { start() }
        controller.recreate()
        assertSame(controller.get(), tracker.activity)
        controller.recreate()
        assertSame(controller.get(), tracker.activity)
    }

    @Test
    fun testNotifiesListenersAboutReplacement() {
        val tracker = ActivityTracker(controller.get()).apply { start() }
        val replacements = mutableListOf<Activity>()
        tracker.addReplacementListener { replacements += it }
        controller.recreate()
        assertEquals(listOf(controller.get()), replacements)
    }

    @Test
    fun testDoesNotFollowFinishedActivity() {
        val tracker = ActivityTracker(controller.get()).apply { start() }
        controller.pause().stop().destroy()
        Robolectric.buildActivity(Activity::class.java).setup()
        assertNull(tracker.activity)
    }

    @Test
    fun testDoesNotFollowWhenNotStarted() {
        val tracker = ActivityTracker(controller.get())
        controller.recreate()
        assertNull(tracker.activity)
    }

    @Test
    fun testStopRemovesListeners() {
        val tracker = ActivityTracker(controller.get()).apply { start() }
        var notified = false
        tracker.addReplacementListener { notified = true }
        tracker.stop()
        controller.recreate()
        assertTrue(!notified)
        assertNull(tracker.activity)
    }
}
