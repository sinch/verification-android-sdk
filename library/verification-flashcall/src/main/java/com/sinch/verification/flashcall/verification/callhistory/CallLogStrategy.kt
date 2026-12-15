package com.sinch.verification.flashcall.verification.callhistory

import android.content.Context
import com.sinch.logging.logger
import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy
import com.sinch.verification.utils.permission.Permission
import com.sinch.verification.utils.permission.PermissionUtils
import java.util.Date

/**
 * [FlashCallInterceptionStrategy] that reads the incoming calls from the call log. It checks the
 * log once when started (to catch a call that arrived before the interceptor was started) and then
 * every time the call log changes. Requires [Permission.READ_CALL_LOG].
 * @param context Context reference.
 * @param callHistoryReader Reader used to query the call log.
 * @param callHistoryStartDate Date from which the call log is checked.
 */
class CallLogStrategy(
    private val context: Context,
    private val callHistoryReader: CallHistoryReader,
    private var callHistoryStartDate: Date
) : FlashCallInterceptionStrategy, CallHistoryChangeListener {

    private val logger = logger()
    private val callHistoryContentObserver by lazy { SinchCallHistoryChangeObserver(this) }

    private var callback: FlashCallInterceptionStrategy.Callback? = null

    override fun start(callback: FlashCallInterceptionStrategy.Callback) {
        if (!PermissionUtils.isPermissionGranted(context, Permission.READ_CALL_LOG)) {
            callback.onStrategyFailed(CodeInterceptionException("Missing ${Permission.READ_CALL_LOG}"))
            return
        }
        this.callback = callback
        callHistoryContentObserver.registerOn(context.contentResolver)
        checkCallLog()
    }

    override fun stop() {
        if (callback == null) return
        callback = null
        callHistoryContentObserver.unregisterFrom(context.contentResolver)
    }

    override fun onCallHistoryChanged() {
        checkCallLog()
    }

    private fun checkCallLog() {
        val currentCallback = callback ?: return
        val sinceEpoch = callHistoryStartDate.time
        logger.info("Checking call history since $callHistoryStartDate")
        callHistoryStartDate = Date()
        val incomingCalls = try {
            callHistoryReader.readIncomingCalls(sinceEpoch)
        } catch (e: Exception) {
            logger.warn("Reading the call log failed", e)
            stop()
            currentCallback.onStrategyFailed(
                CodeInterceptionException("Reading the call log failed: ${e.message}")
            )
            return
        }
        incomingCalls.forEach { number ->
            // The callback may stop this strategy once a matching number is found.
            if (callback == null) return
            currentCallback.onIncomingCall(number, VerificationSourceType.LOG)
        }
    }
}
