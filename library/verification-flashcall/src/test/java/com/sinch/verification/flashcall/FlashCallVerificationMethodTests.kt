package com.sinch.verification.flashcall

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.sinch.verification.core.config.general.GlobalConfig
import com.sinch.verification.core.internal.Verification
import com.sinch.verification.core.internal.VerificationStatus
import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.core.verification.response.VerificationListener
import com.sinch.verification.core.verification.response.VerificationResponseData
import com.sinch.verification.flashcall.config.FlashCallVerificationConfig
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.initialization.FlashCallInitializationListener
import com.sinch.verification.flashcall.initialization.FlashCallInitializationResponseData
import com.sinch.verification.flashcall.report.FlashCallReportData
import com.sinch.verification.flashcall.report.FlashCallReportDetails
import com.sinch.verification.utils.permission.Permission
import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboCursor
import retrofit2.mock.Calls

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class FlashCallVerificationMethodTests {

    private val appContext = ApplicationProvider.getApplicationContext<Application>()
    private val contentResolverShadow = shadowOf(appContext.contentResolver)

    private val mockedService = mockk<FlashCallVerificationService>(relaxed = true)

    private val mockedGlobalConfig = spyk<GlobalConfig> {
        every { context } returns (appContext)
        every { retrofit } returns mockk {
            every { create(FlashCallVerificationService::class.java) } returns mockedService
        }
    }

    @MockK
    lateinit var mockedInitListener: FlashCallInitializationListener

    @MockK
    lateinit var mockedVerificationListener: VerificationListener

    private val events = mutableListOf<String>()

    @Before
    fun setupUp() {
        MockKAnnotations.init(this, relaxed = true)
        shadowOf(appContext).grantPermissions(Permission.READ_CALL_LOG.androidValue)
        shadowOf(appContext.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
    }

    // Permissions and manual entry

    @Test
    fun testMissingPermissionDoesNotFailInitiation() {
        shadowOf(appContext).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        setupCorrectInitResponse()
        prepareVerification().initiate()
        verify(exactly = 0) { mockedInitListener.onInitializationFailed(any()) }
        verify(exactly = 1) { mockedInitListener.onInitiated(any()) }
        verify(exactly = 0) { mockedVerificationListener.onVerificationFailed(any()) }
    }

    @Test
    fun testManualEntryWorksWithoutAnyInterception() {
        shadowOf(appContext).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        setupCorrectInitResponse()
        setupDefaultVerificationResponse()
        prepareVerification().apply {
            initiate()
            verify(Constants.phoneMatchingTemplate1)
        }
        verify {
            mockedService.verifyById(Constants.testID, match {
                it.flashcallDetails?.cli == Constants.phoneMatchingTemplate1 &&
                    it.source == VerificationSourceType.MANUAL
            })
        }
        verify(exactly = 1) { mockedVerificationListener.onVerified() }
    }

    @Test
    fun testNoReportWhenCallsCouldNotBeObserved() {
        shadowOf(appContext).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        setupCorrectInitResponse()
        prepareVerification().initiate()
        idleMainLooper(Duration.ofSeconds(ApiTimeouts.reportTimeout + 1))
        verify { mockedVerificationListener.onVerificationFailed(any<CodeInterceptionException>()) }
        verify(exactly = 0) { mockedService.reportVerification(any(), any()) }
    }

    // Call log

    @Test
    fun testCallLogFlow() {
        setupCorrectInitResponse()
        setupDefaultVerificationResponse(CallHistory.historyNum2)
        ContentProviderCallHistoryTests.insertMockedHistory(
            contentResolverShadow,
            System.currentTimeMillis()
        )
        prepareVerification().initiate()
        verify {
            mockedService.verifyById(Constants.testID, match {
                it.flashcallDetails?.cli == CallHistory.historyNum2 &&
                    it.source == VerificationSourceType.LOG
            })
        }
        verify(exactly = 1) { mockedVerificationListener.onVerified() }
        testReportWasSent(isLateCall = false, isNoCall = false)
    }

    @Test
    fun testNoPhoneMatchingTemplateFlow() {
        setupCorrectInitResponse()
        prepareVerification().initiate()
        setCallLog(Constants.phoneNonMatchingTemplate1)
        idleMainLooper(Duration.ofSeconds(ApiTimeouts.interceptionTimeout + 1))
        verify(exactly = 0) { mockedService.verifyById(any(), any()) }
        verify(exactly = 0) { mockedService.reportVerification(any(), any()) }
        verify { mockedVerificationListener.onVerificationFailed(any<CodeInterceptionException>()) }

        idleMainLooper(Duration.ofSeconds(ApiTimeouts.reportTimeout - ApiTimeouts.interceptionTimeout))
        testReportWasSent(isLateCall = false, isNoCall = true)
    }

    @Test
    fun testLateCallFlow() {
        setupCorrectInitResponse()
        prepareVerification().initiate()
        idleMainLooper(Duration.ofSeconds(ApiTimeouts.interceptionTimeout + 1))
        verify { mockedVerificationListener.onVerificationFailed(any<CodeInterceptionException>()) }

        setCallLog(Constants.phoneMatchingTemplate1)

        verify(exactly = 0) { mockedVerificationListener.onVerified() }
        testReportWasSent(isLateCall = true, isNoCall = false)
    }

    @Test
    fun testNoReportSentAfterStopped() {
        setupCorrectInitResponse()
        setupDefaultVerificationResponse()
        prepareVerification().apply {
            initiate()
            stop()
        }
        setCallLog(Constants.phoneMatchingTemplate1)
        verify(exactly = 0) { mockedVerificationListener.onVerified() }
        verify(exactly = 0) { mockedService.reportVerification(any(), any()) }
    }

    // Incoming Call Retriever

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testConsentIsRequestedBeforeInitiation() {
        val gateway = FakeIncomingCallRetrieverGateway(events = events)
        setupCorrectInitResponse(withRange = true)
        prepareVerification(activity = componentActivity(), gateway = gateway).initiate()
        assertEquals(
            listOf("checkAvailability", "requestConsent", "initiate", "checkAvailability", "startRetriever"),
            events
        )
        assertEquals("48", gateway.startedRange?.countryCode)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testRetrieverFlow() {
        val gateway = FakeIncomingCallRetrieverGateway(events = events)
        setupCorrectInitResponse(withRange = true)
        setupDefaultVerificationResponse()
        prepareVerification(activity = componentActivity(), gateway = gateway).initiate()
        gateway.deliverIncomingCall(Constants.phoneMatchingTemplate1)
        verify {
            mockedService.verifyById(Constants.testID, match {
                it.flashcallDetails?.cli == Constants.phoneMatchingTemplate1 &&
                    it.source == VerificationSourceType.INTERCEPTION
            })
        }
        verify(exactly = 1) { mockedVerificationListener.onVerified() }
        assertTrue(gateway.stopped)
        testReportWasSent(isLateCall = false, isNoCall = false)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testConsentDeniedStillInitiatesWithoutRetriever() {
        val gateway = FakeIncomingCallRetrieverGateway(consentGranted = false, events = events)
        setupCorrectInitResponse(withRange = true)
        prepareVerification(activity = componentActivity(), gateway = gateway).initiate()
        assertEquals(listOf("checkAvailability", "requestConsent", "initiate"), events)
        assertTrue(gateway.stopped)
        verify(exactly = 1) { mockedInitListener.onInitiated(any()) }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testDisabledRetrieverIsNeverUsed() {
        val gateway = FakeIncomingCallRetrieverGateway(events = events)
        setupCorrectInitResponse(withRange = true)
        prepareVerification(
            activity = componentActivity(),
            gateway = gateway,
            retrieverEnabled = false
        ).initiate()
        assertEquals(listOf("initiate"), events)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testAvailabilityTimeoutInitiatesWithoutRetriever() {
        val gateway = FakeIncomingCallRetrieverGateway(available = null, events = events)
        setupCorrectInitResponse(withRange = true)
        prepareVerification(activity = componentActivity(), gateway = gateway).initiate()
        assertEquals(listOf("checkAvailability"), events)
        idleMainLooper(Duration.ofMillis(2001))
        assertEquals(listOf("checkAvailability", "initiate"), events)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testStopDuringConsentDoesNotInitiate() {
        val gateway = FakeIncomingCallRetrieverGateway(available = null, events = events)
        setupCorrectInitResponse(withRange = true)
        prepareVerification(activity = componentActivity(), gateway = gateway).apply {
            initiate()
            stop()
        }
        gateway.pendingAvailabilityCallback?.invoke(true)
        idleMainLooper(Duration.ofSeconds(5))
        assertEquals(listOf("checkAvailability"), events)
        assertTrue(gateway.stopped)
        verify(exactly = 0) { mockedInitListener.onInitiated(any()) }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testActivityFollowedAcrossRecreationWhileVerificationRuns() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var tracker: ActivityTracker? = null
        setupCorrectInitResponse(withRange = true)
        createVerification(controller.get()) { tracker = it }.initiate()
        controller.recreate()
        assertSame(controller.get(), tracker?.activity)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
    fun testActivityNotFollowedAfterVerificationStopped() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var tracker: ActivityTracker? = null
        setupCorrectInitResponse(withRange = true)
        createVerification(controller.get()) { tracker = it }.apply {
            initiate()
            stop()
        }
        controller.recreate()
        assertNull(tracker?.activity)
    }

    private fun createVerification(
        activity: ComponentActivity,
        onGatewayCreated: (ActivityTracker) -> Unit
    ): Verification {
        val gateway = FakeIncomingCallRetrieverGateway(events = events)
        return FlashCallVerificationMethod.Builder.instance
            .config(
                FlashCallVerificationConfig(
                    globalConfig = mockedGlobalConfig,
                    number = Constants.phone,
                    activity = activity,
                    incomingCallRetrieverGatewayFactory = { tracker ->
                        onGatewayCreated(tracker)
                        gateway
                    }
                )
            )
            .initializationListener(mockedInitListener)
            .verificationListener(mockedVerificationListener)
            .build()
    }

    private fun componentActivity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    private fun idleMainLooper(duration: Duration) = shadowOf(Looper.getMainLooper()).idleFor(duration)

    private fun setCallLog(number: String) {
        RoboCursor().apply {
            setResults(arrayOf(arrayOf(System.currentTimeMillis(), number, CallLog.Calls.MISSED_TYPE)))
            setColumnNames(listOf(CallLog.Calls.DATE, CallLog.Calls.NUMBER, CallLog.Calls.TYPE))
        }.let { contentResolverShadow.setCursor(it) }
        appContext.contentResolver.notifyChange(CallLog.Calls.CONTENT_URI, null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun testReportWasSent(isLateCall: Boolean, isNoCall: Boolean) {
        verify {
            mockedService.reportVerification(
                Constants.phone, FlashCallReportData(
                    details = FlashCallReportDetails(
                        isLateCall = isLateCall,
                        isNoCall = isNoCall
                    )
                )
            )
        }
    }

    private fun setupCorrectInitResponse(
        interceptionTimeout: Long = ApiTimeouts.interceptionTimeout,
        reportTimeout: Long = ApiTimeouts.reportTimeout,
        withRange: Boolean = false
    ) {
        val mockedInitResponse = FlashCallInitializationResponseData(
            id = Constants.testID,
            details = FlashCallInitializationDetails(
                cliFilter = CliTemplates.template1,
                interceptionTimeoutApi = interceptionTimeout,
                reportTimeoutApi = reportTimeout,
                denyCallAfter = 0,
                countryCode = if (withRange) "48" else null,
                prefix = if (withRange) "000" else null,
                startRange = if (withRange) "000000" else null,
                endRange = if (withRange) "999999" else null
            )
        )
        every { mockedService.initializeVerification(any()) } answers {
            events += "initiate"
            Calls.response(mockedInitResponse)
        }
    }

    private fun setupDefaultVerificationResponse(usedCode: String = Constants.phoneMatchingTemplate1) {
        val verificationResponseData = mockk<VerificationResponseData>(relaxed = true) {
            every { status } returns VerificationStatus.SUCCESSFUL
        }

        every { mockedService.verifyById(any(), any()) }.returns(
            Calls.failure(mockk())
        )
        every {
            mockedService.verifyById(any(), match {
                it.flashcallDetails?.cli == usedCode
            })
        }.returns(
            Calls.response(verificationResponseData)
        )
    }

    private fun prepareVerification(
        activity: ComponentActivity? = null,
        gateway: FakeIncomingCallRetrieverGateway = FakeIncomingCallRetrieverGateway(events = events),
        retrieverEnabled: Boolean = true
    ): Verification =
        FlashCallVerificationMethod.Builder.instance
            .config(
                FlashCallVerificationConfig(
                    globalConfig = mockedGlobalConfig,
                    number = Constants.phone,
                    activity = activity,
                    incomingCallRetrieverEnabled = retrieverEnabled,
                    incomingCallRetrieverGatewayFactory = { gateway }
                )
            )
            .initializationListener(mockedInitListener)
            .verificationListener(mockedVerificationListener)
            .build()

}
