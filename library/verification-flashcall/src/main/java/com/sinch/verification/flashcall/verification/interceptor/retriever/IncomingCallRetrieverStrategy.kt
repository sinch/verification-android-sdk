package com.sinch.verification.flashcall.verification.interceptor.retriever

import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy

/**
 * [FlashCallInterceptionStrategy] using the Google Play services Incoming Call Retriever API. It
 * requires no permissions; Play services asks the user for consent (unless it was granted
 * recently), rejects the first incoming call from [range] and returns its number.
 * @param gateway Gateway to the Incoming Call Retriever API.
 * @param range Range of numbers the flashcall is placed from.
 */
internal class IncomingCallRetrieverStrategy(
    private val gateway: IncomingCallRetrieverGateway,
    private val range: IncomingCallRange
) : FlashCallInterceptionStrategy {

    private var callback: FlashCallInterceptionStrategy.Callback? = null

    override fun start(callback: FlashCallInterceptionStrategy.Callback) {
        this.callback = callback
        gateway.checkAvailability { available ->
            if (this.callback == null) return@checkAvailability
            if (!available) {
                fail(CodeInterceptionException("Incoming Call Retriever API is not available"))
                return@checkAvailability
            }
            gateway.startRetriever(range, object : IncomingCallRetrieverGateway.RetrieverListener {
                override fun onIncomingCall(number: String) {
                    this@IncomingCallRetrieverStrategy.callback
                        ?.onIncomingCall(number, VerificationSourceType.INTERCEPTION)
                }

                override fun onFailure(e: Throwable) = fail(e)
            })
        }
    }

    override fun stop() {
        callback = null
        gateway.stop()
    }

    private fun fail(e: Throwable) {
        val currentCallback = callback ?: return
        stop()
        currentCallback.onStrategyFailed(e)
    }
}
