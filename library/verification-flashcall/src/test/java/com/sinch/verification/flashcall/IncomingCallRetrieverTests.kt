package com.sinch.verification.flashcall

import android.os.Build
import android.os.Looper
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRange
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverPreparation
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverStrategy
import io.mockk.mockk
import io.mockk.verify
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class IncomingCallRetrieverTests {

    private val range = IncomingCallRange("48", "000", "123", "456")
    private val callback = mockk<FlashCallInterceptionStrategy.Callback>(relaxed = true)

    // Strategy

    @Test
    fun testStrategyStartsRetrieverWhenAvailable() {
        val gateway = FakeIncomingCallRetrieverGateway()
        IncomingCallRetrieverStrategy(gateway, range).start(callback)
        assertEquals(listOf("checkAvailability", "startRetriever"), gateway.events)
        assertEquals(range, gateway.startedRange)
    }

    @Test
    fun testStrategyDeliversNumberAsInterception() {
        val gateway = FakeIncomingCallRetrieverGateway()
        IncomingCallRetrieverStrategy(gateway, range).start(callback)
        gateway.deliverIncomingCall(CliTemplates.correctNumber1)
        verify(exactly = 1) {
            callback.onIncomingCall(CliTemplates.correctNumber1, VerificationSourceType.INTERCEPTION)
        }
    }

    @Test
    fun testStrategyFailsWhenApiUnavailable() {
        val gateway = FakeIncomingCallRetrieverGateway(available = false)
        IncomingCallRetrieverStrategy(gateway, range).start(callback)
        verify(exactly = 1) { callback.onStrategyFailed(any()) }
        assertEquals(listOf("checkAvailability"), gateway.events)
        assertTrue(gateway.stopped)
    }

    @Test
    fun testStrategyFailsWhenRetrieverFails() {
        val gateway = FakeIncomingCallRetrieverGateway()
        IncomingCallRetrieverStrategy(gateway, range).start(callback)
        gateway.deliverFailure(RuntimeException("USER_CONSENT_DENIED"))
        verify(exactly = 1) { callback.onStrategyFailed(any()) }
        assertTrue(gateway.stopped)
    }

    @Test
    fun testStrategyStopStopsGateway() {
        val gateway = FakeIncomingCallRetrieverGateway()
        IncomingCallRetrieverStrategy(gateway, range).apply {
            start(callback)
            stop()
        }
        gateway.deliverIncomingCall(CliTemplates.correctNumber1)
        assertTrue(gateway.stopped)
        verify(exactly = 0) { callback.onIncomingCall(any(), any()) }
    }

    // Preparation

    @Test
    fun testPreparationReadyWhenAvailableAndConsentGranted() {
        val gateway = FakeIncomingCallRetrieverGateway()
        var result: Boolean? = null
        IncomingCallRetrieverPreparation(gateway).run { result = it }
        assertEquals(true, result)
        assertEquals(listOf("checkAvailability", "requestConsent"), gateway.events)
    }

    @Test
    fun testPreparationNotReadyWhenConsentDenied() {
        val gateway = FakeIncomingCallRetrieverGateway(consentGranted = false)
        var result: Boolean? = null
        IncomingCallRetrieverPreparation(gateway).run { result = it }
        assertEquals(false, result)
    }

    @Test
    fun testPreparationDoesNotAskForConsentWhenUnavailable() {
        val gateway = FakeIncomingCallRetrieverGateway(available = false)
        var result: Boolean? = null
        IncomingCallRetrieverPreparation(gateway).run { result = it }
        assertEquals(false, result)
        assertEquals(listOf("checkAvailability"), gateway.events)
    }

    @Test
    fun testPreparationTimesOutWhenAvailabilityCheckHangs() {
        val gateway = FakeIncomingCallRetrieverGateway(available = null)
        var result: Boolean? = null
        IncomingCallRetrieverPreparation(gateway, availabilityTimeout = 2000).run { result = it }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1999))
        assertNull(result)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2))
        assertEquals(false, result)
        // A late availability result is ignored and does not trigger the consent screen.
        gateway.pendingAvailabilityCallback?.invoke(true)
        assertEquals(listOf("checkAvailability"), gateway.events)
    }

    @Test
    fun testCancelledPreparationDoesNotCallBack() {
        val gateway = FakeIncomingCallRetrieverGateway(available = null)
        var result: Boolean? = null
        IncomingCallRetrieverPreparation(gateway).apply {
            run { result = it }
            cancel()
        }
        gateway.pendingAvailabilityCallback?.invoke(true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertNull(result)
    }
}
