package com.sinch.verification.flashcall

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.test.core.app.ApplicationProvider
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.flashcall.verification.interceptor.retriever.ConsentLauncher
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class ConsentLauncherTests {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val controller: ActivityController<ComponentActivity> =
        Robolectric.buildActivity(ComponentActivity::class.java).setup()

    private val pendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, ComponentActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE
    )

    private var resultCalls = 0
    private var result: ActivityResult? = null
    private val onResult: (ActivityResult?) -> Unit = {
        resultCalls++
        result = it
    }

    @Test
    fun testResultDelivered() {
        val launcher = ConsentLauncher(startedTracker())
        launcher.launch(pendingIntent, onResult)
        val requestCode = launchedRequestCode(controller.get())
        shadowOf(controller.get()).callOnActivityResult(requestCode, Activity.RESULT_OK, Intent())
        assertEquals(1, resultCalls)
        assertEquals(Activity.RESULT_OK, result?.resultCode)
    }

    @Test
    fun testResultDeliveredAfterRecreation() {
        val launcher = ConsentLauncher(startedTracker())
        val oldActivity = controller.get()
        launcher.launch(pendingIntent, onResult)
        val requestCode = launchedRequestCode(oldActivity)

        controller.recreate()
        val newActivity = controller.get()
        assertNotSame(oldActivity, newActivity)
        assertEquals(0, resultCalls)
        assertSame(newActivity, launcher.activity)

        shadowOf(newActivity).callOnActivityResult(requestCode, Activity.RESULT_OK, Intent())
        assertEquals(1, resultCalls)
        assertEquals(Activity.RESULT_OK, result?.resultCode)
    }

    @Test
    fun testDeniedConsentDeliveredAfterRecreation() {
        val launcher = ConsentLauncher(startedTracker())
        launcher.launch(pendingIntent, onResult)
        val requestCode = launchedRequestCode(controller.get())
        controller.recreate()
        assertNotNull(launcher.activity)
        shadowOf(controller.get()).callOnActivityResult(requestCode, Activity.RESULT_CANCELED, null)
        assertEquals(1, resultCalls)
        assertEquals(Activity.RESULT_CANCELED, result?.resultCode)
    }

    @Test
    fun testFinishedActivityReportsNoResult() {
        val launcher = ConsentLauncher(startedTracker())
        launcher.launch(pendingIntent, onResult)
        controller.pause().stop().destroy()
        assertEquals(1, resultCalls)
        assertNull(result)
        assertNull(launcher.activity)
    }

    @Test
    fun testCancelledLaunchDoesNotCallBack() {
        val launcher = ConsentLauncher(startedTracker())
        launcher.launch(pendingIntent, onResult)
        val requestCode = launchedRequestCode(controller.get())
        launcher.cancel()
        shadowOf(controller.get()).callOnActivityResult(requestCode, Activity.RESULT_OK, Intent())
        assertEquals(0, resultCalls)
    }

    @Test
    fun testCancelWhileAwaitingRecreationDoesNotCallBack() {
        val launcher = ConsentLauncher(startedTracker(), recreationTimeout = 1000)
        launcher.launch(pendingIntent, onResult)
        controller.recreate()
        launcher.cancel()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(0, resultCalls)
    }

    @Test
    fun testGoneActivityReportsNoResultImmediately() {
        val launcher = ConsentLauncher(startedTracker())
        controller.pause().stop().destroy()
        launcher.launch(pendingIntent, onResult)
        assertEquals(1, resultCalls)
        assertNull(result)
        assertFalse(controller.get().isChangingConfigurations)
        assertTrue(controller.get().isDestroyed)
    }

    @Test
    fun testRecreatedActivityFollowedWithoutPendingLaunch() {
        // Rotation between the consent screen and starting the retriever (no launch pending).
        val launcher = ConsentLauncher(startedTracker())
        controller.recreate()
        assertSame(controller.get(), launcher.activity)
    }

    @Test
    fun testRecreatedActivityNotFollowedWhenTrackerStopped() {
        val tracker = startedTracker()
        val launcher = ConsentLauncher(tracker)
        tracker.stop()
        controller.recreate()
        assertNull(launcher.activity)
    }

    private fun startedTracker() = ActivityTracker(controller.get()).apply { start() }

    private fun launchedRequestCode(activity: Activity): Int {
        val started = shadowOf(activity).nextStartedActivityForResult
        assertNotNull("Consent screen was not launched", started)
        return started.requestCode
    }
}
