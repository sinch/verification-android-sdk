package com.sinch.verification.flashcall

import android.app.Application
import android.os.Build
import android.os.Looper
import android.provider.CallLog
import androidx.test.core.app.ApplicationProvider
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.verification.callhistory.CallHistoryReader
import com.sinch.verification.flashcall.verification.callhistory.CallLogStrategy
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy
import com.sinch.verification.utils.permission.Permission
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.Date
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class CallLogStrategyTests {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val contentResolverShadow = shadowOf(context.contentResolver)
    private val reader = mockk<CallHistoryReader>()
    private val callback = mockk<FlashCallInterceptionStrategy.Callback>(relaxed = true)

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Permission.READ_CALL_LOG.androidValue)
        every { reader.readIncomingCalls(any()) } returns emptyList()
    }

    @Test
    fun testFailsWithoutPermissionAndDoesNotReadCallLog() {
        shadowOf(context).denyPermissions(Permission.READ_CALL_LOG.androidValue)
        createStrategy().start(callback)
        verify(exactly = 1) { callback.onStrategyFailed(any()) }
        verify(exactly = 0) { reader.readIncomingCalls(any()) }
        assertTrue(contentResolverShadow.getContentObservers(CallLog.Calls.CONTENT_URI).isEmpty())
    }

    @Test
    fun testChecksCallLogOnStartFromStartDate() {
        val startDate = Date(1234L)
        every { reader.readIncomingCalls(1234L) } returns listOf(CallHistory.historyNum2)
        createStrategy(startDate).start(callback)
        verify(exactly = 1) {
            callback.onIncomingCall(CallHistory.historyNum2, VerificationSourceType.LOG)
        }
    }

    @Test
    fun testChecksCallLogAgainWhenItChanges() {
        createStrategy().start(callback)
        every { reader.readIncomingCalls(any()) } returns listOf(CallHistory.historyNum3)
        context.contentResolver.notifyChange(CallLog.Calls.CONTENT_URI, null)
        shadowOf(Looper.getMainLooper()).idle()
        verify(exactly = 1) {
            callback.onIncomingCall(CallHistory.historyNum3, VerificationSourceType.LOG)
        }
    }

    @Test
    fun testObserverRegisteredAndUnregistered() {
        val strategy = createStrategy().apply { start(callback) }
        assertTrue(contentResolverShadow.getContentObservers(CallLog.Calls.CONTENT_URI).isNotEmpty())
        strategy.stop()
        assertTrue(contentResolverShadow.getContentObservers(CallLog.Calls.CONTENT_URI).isEmpty())
    }

    @Test
    fun testSecurityExceptionFailsStrategyInsteadOfThrowing() {
        every { reader.readIncomingCalls(any()) } throws SecurityException("revoked")
        createStrategy().start(callback)
        verify(exactly = 1) { callback.onStrategyFailed(any()) }
        assertTrue(contentResolverShadow.getContentObservers(CallLog.Calls.CONTENT_URI).isEmpty())
    }

    @Test
    fun testAnyReaderExceptionFailsStrategyInsteadOfThrowing() {
        listOf<Exception>(
            IllegalArgumentException("bad column"),
            IllegalStateException("closed cursor"),
            android.database.sqlite.SQLiteException("db")
        ).forEach { error ->
            val failingCallback = mockk<FlashCallInterceptionStrategy.Callback>(relaxed = true)
            every { reader.readIncomingCalls(any()) } throws error
            createStrategy().start(failingCallback)
            verify(exactly = 1) { failingCallback.onStrategyFailed(any()) }
        }
        assertTrue(contentResolverShadow.getContentObservers(CallLog.Calls.CONTENT_URI).isEmpty())
    }

    @Test
    fun testStopsDeliveringNumbersOnceStoppedByCallback() {
        lateinit var strategy: CallLogStrategy
        every { reader.readIncomingCalls(any()) } returns
            listOf(CallHistory.historyNum2, CallHistory.historyNum3)
        every { callback.onIncomingCall(CallHistory.historyNum2, any()) } answers { strategy.stop() }
        strategy = createStrategy()
        strategy.start(callback)
        verify(exactly = 0) { callback.onIncomingCall(CallHistory.historyNum3, any()) }
    }

    private fun createStrategy(startDate: Date = Date()) = CallLogStrategy(
        context = context,
        callHistoryReader = reader,
        callHistoryStartDate = startDate
    )
}
