package com.sinch.verification.flashcall

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.verification.callhistory.CallLogStrategy
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptorFactory
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverStrategy
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverSupport
import com.sinch.verification.utils.permission.Permission
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class FlashCallInterceptorFactoryTests {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val gateway = FakeIncomingCallRetrieverGateway()

    private val detailsWithRange = FlashCallInitializationDetails(
        cliFilter = CliTemplates.template1,
        interceptionTimeoutApi = 10,
        reportTimeoutApi = 10,
        denyCallAfter = 0,
        countryCode = "48",
        prefix = "000",
        startRange = "000",
        endRange = "999"
    )

    @Before
    fun setUp() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
    }

    @Test
    fun testRetrieverAndCallLogUsedTogether() {
        shadowOf(context).grantPermissions(Permission.READ_CALL_LOG.androidValue)
        val strategies = FlashCallInterceptorFactory(context) { gateway }
            .createStrategies(detailsWithRange, Date())
        assertEquals(2, strategies.size)
        assertTrue(strategies[0] is IncomingCallRetrieverStrategy)
        assertTrue(strategies[1] is CallLogStrategy)
    }

    @Test
    fun testCallLogNotUsedWithoutPermission() {
        shadowOf(context).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        val strategies = FlashCallInterceptorFactory(context) { gateway }
            .createStrategies(detailsWithRange, Date())
        assertEquals(1, strategies.size)
        assertTrue(strategies[0] is IncomingCallRetrieverStrategy)
    }

    @Test
    fun testRetrieverNotUsedWithoutRangeAndGatewayNotCreated() {
        shadowOf(context).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        var gatewayRequested = false
        val strategies = FlashCallInterceptorFactory(context) { gatewayRequested = true; gateway }
            .createStrategies(detailsWithRange.copy(startRange = null), Date())
        assertTrue(strategies.isEmpty())
        assertTrue(!gatewayRequested)
    }

    @Test
    fun testRetrieverNotUsedWithoutGateway() {
        shadowOf(context).grantPermissions(Permission.READ_CALL_LOG.androidValue)
        val strategies = FlashCallInterceptorFactory(context) { null }
            .createStrategies(detailsWithRange, Date())
        assertEquals(1, strategies.size)
        assertTrue(strategies[0] is CallLogStrategy)
    }

    @Test
    fun testSupportRequiresEnabledFlag() {
        assertNull(createGateway(componentActivity(), enabled = false))
    }

    @Test
    fun testSupportRequiresActivity() {
        assertNull(createGateway(null))
    }

    @Test
    fun testSupportRequiresComponentActivity() {
        val plainActivity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertNull(createGateway(plainActivity))
    }

    @Test
    fun testSupportRequiresTelephony() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, false)
        assertNull(createGateway(componentActivity()))
    }

    @Test
    fun testSupportRejectsFinishingActivity() {
        val activity = componentActivity().apply { finish() }
        assertNull(createGateway(activity))
    }

    @Test
    fun testSupportCreatesGatewayForComponentActivity() {
        assertNotNull(createGateway(componentActivity()))
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.O_MR1])
    fun testSupportRequiresAndroid10() {
        assertNull(createGateway(componentActivity()))
    }

    private fun componentActivity() =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    private fun createGateway(activity: Activity?, enabled: Boolean = true) =
        IncomingCallRetrieverSupport.createGatewayIfSupported(
            context = context,
            activityTracker = activity?.let { ActivityTracker(it) },
            enabled = enabled,
            gatewayFactory = { gateway }
        )
}
