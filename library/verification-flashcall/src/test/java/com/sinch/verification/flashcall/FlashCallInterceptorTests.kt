package com.sinch.verification.flashcall

import android.os.Build
import android.os.Looper
import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.verification.interceptor.CodeInterceptionListener
import com.sinch.verification.core.verification.interceptor.CodeInterceptionTimeoutException
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.CliTemplates.correctNumber1
import com.sinch.verification.flashcall.verification.interceptor.CodeInterceptionState
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptor
import com.sinch.verification.flashcall.verification.matcher.FlashCallPatternMatcher
import com.sinch.verification.utils.MAX_TIMEOUT
import io.mockk.MockKAnnotations
import io.mockk.impl.annotations.MockK
import io.mockk.verify
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class FlashCallInterceptorTests {

    @MockK(relaxed = true)
    lateinit var mockedInterceptionListener: CodeInterceptionListener

    private val retrieverStrategy = FakeInterceptionStrategy(VerificationSourceType.INTERCEPTION)
    private val callLogStrategy = FakeInterceptionStrategy(VerificationSourceType.LOG)

    @Before
    fun setUp() {
        MockKAnnotations.init(this)
    }

    @Test
    fun testAllStrategiesStartedTogether() {
        createInterceptor().start()
        assertEquals(1, retrieverStrategy.startCount)
        assertEquals(1, callLogStrategy.startCount)
    }

    @Test
    fun testListenerNotifiedAboutCorrectNumberWithStrategySource() {
        val interceptor = createInterceptor().apply { start() }
        callLogStrategy.deliverIncomingCall(correctNumber1)
        verify(exactly = 1) {
            mockedInterceptionListener.onCodeIntercepted(correctNumber1, VerificationSourceType.LOG)
        }
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionStopped() }
        assertEquals(CodeInterceptionState.NORMAL, interceptor.codeInterceptionState)
    }

    @Test
    fun testAllStrategiesStoppedAfterInterception() {
        createInterceptor().start()
        retrieverStrategy.deliverIncomingCall(correctNumber1)
        assertEquals(1, retrieverStrategy.stopCount)
        assertEquals(1, callLogStrategy.stopCount)
    }

    @Test
    fun testSecondStrategyNotStartedWhenFirstCapturesSynchronously() {
        val synchronousStrategy = object : FlashCallInterceptionStrategy {
            override fun start(callback: FlashCallInterceptionStrategy.Callback) =
                callback.onIncomingCall(correctNumber1, VerificationSourceType.LOG)

            override fun stop() = Unit
        }
        createInterceptor(strategies = listOf(synchronousStrategy, callLogStrategy)).start()
        verify(exactly = 1) { mockedInterceptionListener.onCodeIntercepted(correctNumber1, any()) }
        assertEquals(0, callLogStrategy.startCount)
    }

    @Test
    fun testListenerNotNotifiedAboutWrongNumber() {
        createInterceptor().start()
        retrieverStrategy.deliverIncomingCall("+48000")
        verify(exactly = 0) { mockedInterceptionListener.onCodeIntercepted(any(), any()) }
        verify(exactly = 0) { mockedInterceptionListener.onCodeInterceptionStopped() }
    }

    @Test
    fun testStrategyFailureDoesNotFailVerification() {
        createInterceptor().start()
        retrieverStrategy.fail(CodeInterceptionException("consent denied"))
        verify(exactly = 0) { mockedInterceptionListener.onCodeInterceptionError(any()) }
        verify(exactly = 0) { mockedInterceptionListener.onCodeInterceptionStopped() }
        callLogStrategy.deliverIncomingCall(correctNumber1)
        verify(exactly = 1) {
            mockedInterceptionListener.onCodeIntercepted(correctNumber1, VerificationSourceType.LOG)
        }
    }

    @Test
    fun testWasObservingCallsWhenStrategyActiveUntilStop() {
        val interceptor = createInterceptor().apply { start() }
        retrieverStrategy.fail()
        interceptor.stop()
        assertTrue(interceptor.wasObservingCalls)
    }

    @Test
    fun testNotObservingCallsWhenAllStrategiesFailed() {
        val interceptor = createInterceptor().apply { start() }
        retrieverStrategy.fail()
        callLogStrategy.fail()
        interceptor.stop()
        assertFalse(interceptor.wasObservingCalls)
        assertEquals(CodeInterceptionState.NONE, interceptor.codeInterceptionState)
    }

    @Test
    fun testNoStrategiesStillTimesOut() {
        val exampleTimeout = 1000L
        val interceptor = createInterceptor(
            strategies = emptyList(),
            interceptionTimeout = exampleTimeout,
            reportTimeout = exampleTimeout
        ).apply { start() }
        idleMainLooper(exampleTimeout + 10)
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionError(any<CodeInterceptionTimeoutException>()) }
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionStopped() }
        assertFalse(interceptor.wasObservingCalls)
    }

    @Test
    fun testListenerNotifiedAboutTimeout() {
        val exampleTimeout = 1000L
        createInterceptor(interceptionTimeout = exampleTimeout).start()
        idleMainLooper(exampleTimeout + 10)
        verify(exactly = 0) { mockedInterceptionListener.onCodeIntercepted(any(), any()) }
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionError(any<CodeInterceptionTimeoutException>()) }
    }

    @Test
    fun testLateCallIsRecordedButNotPassedToListener() {
        val exampleTimeout = 1000L
        val interceptor = createInterceptor(
            interceptionTimeout = exampleTimeout,
            reportTimeout = exampleTimeout * 2
        ).apply { start() }
        idleMainLooper(exampleTimeout + 10)
        verify(exactly = 0) { mockedInterceptionListener.onCodeInterceptionStopped() }
        callLogStrategy.deliverIncomingCall(correctNumber1)
        verify(exactly = 0) { mockedInterceptionListener.onCodeIntercepted(any(), any()) }
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionStopped() }
        assertEquals(CodeInterceptionState.LATE, interceptor.codeInterceptionState)
    }

    @Test
    fun testStoppedAfterReportTimeout() {
        val exampleTimeout = 1000L
        createInterceptor(
            interceptionTimeout = exampleTimeout,
            reportTimeout = exampleTimeout + 1000L
        ).start()
        idleMainLooper(exampleTimeout + 10)
        verify(exactly = 0) { mockedInterceptionListener.onCodeInterceptionStopped() }
        idleMainLooper(1000)
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionStopped() }
        assertEquals(1, callLogStrategy.stopCount)
    }

    @Test(expected = CodeInterceptionException::class)
    fun testExceptionThrownWhenWrongReportTimeout() {
        val exampleTimeout = 1000L
        createInterceptor(interceptionTimeout = exampleTimeout, reportTimeout = exampleTimeout - 5)
    }

    @Test
    fun testListenerNotNotifiedWhenStopped() {
        createInterceptor().apply {
            start()
            stop()
        }
        retrieverStrategy.deliverIncomingCall(correctNumber1)
        verify(exactly = 0) { mockedInterceptionListener.onCodeIntercepted(any(), any()) }
        verify(exactly = 1) { mockedInterceptionListener.onCodeInterceptionStopped() }
    }

    private fun idleMainLooper(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun createInterceptor(
        strategies: List<FlashCallInterceptionStrategy> = listOf(retrieverStrategy, callLogStrategy),
        template: String = CliTemplates.template1,
        interceptionTimeout: Long = Long.MAX_TIMEOUT,
        reportTimeout: Long = interceptionTimeout + 15000
    ): FlashCallInterceptor = FlashCallInterceptor(
        flashCallPatternMatcher = FlashCallPatternMatcher(template),
        strategies = strategies,
        interceptionTimeout = interceptionTimeout,
        reportTimeout = reportTimeout,
        interceptionListener = mockedInterceptionListener
    )
}
