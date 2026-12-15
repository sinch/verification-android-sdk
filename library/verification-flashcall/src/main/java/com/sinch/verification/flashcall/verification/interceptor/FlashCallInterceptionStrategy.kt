package com.sinch.verification.flashcall.verification.interceptor

import com.sinch.verification.core.verification.model.VerificationSourceType

/**
 * Strategy encapsulating one way of capturing the number of the incoming flashcall. Strategies
 * only deliver candidate numbers; matching them against the `cliFilter`, timeouts and reporting
 * stay in [FlashCallInterceptor]. Available implementations:
 * - [com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverStrategy]
 *   uses the Google Play services Incoming Call Retriever API (no permissions, user consent).
 * - [com.sinch.verification.flashcall.verification.callhistory.CallLogStrategy] reads the call
 *   log (requires READ_CALL_LOG).
 *
 * Manual entry of the number is always possible regardless of the strategies used.
 */
interface FlashCallInterceptionStrategy {

    /**
     * Starts capturing incoming calls.
     * @param callback Callback notified about incoming calls and strategy failures.
     */
    fun start(callback: Callback)

    /**
     * Stops capturing incoming calls and releases all resources. Calling it more than once or
     * before [start] is allowed.
     */
    fun stop()

    /**
     * Callback used by [FlashCallInterceptionStrategy] implementations.
     */
    interface Callback {

        /**
         * Invoked when an incoming call has been detected.
         * @param number Number of the incoming call.
         * @param source Source the number was captured from.
         */
        fun onIncomingCall(number: String, source: VerificationSourceType)

        /**
         * Invoked when the strategy can no longer capture incoming calls. The strategy is stopped
         * afterwards; other strategies and manual entry are not affected.
         * @param e Reason of the failure.
         */
        fun onStrategyFailed(e: Throwable)
    }
}
