package com.sinch.verification.flashcall

import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptionStrategy
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRange
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverGateway

/**
 * [IncomingCallRetrieverGateway] recording the calls made to it. [events] is shared so tests can
 * check the order of gateway and API calls.
 */
internal class FakeIncomingCallRetrieverGateway(
    var available: Boolean? = true,
    var consentGranted: Boolean = true,
    val events: MutableList<String> = mutableListOf()
) : IncomingCallRetrieverGateway {

    var startedRange: IncomingCallRange? = null
        private set
    var stopped = false
        private set
    private var retrieverListener: IncomingCallRetrieverGateway.RetrieverListener? = null

    /** Availability callback kept when [available] is null (the check never completes by itself). */
    var pendingAvailabilityCallback: ((Boolean) -> Unit)? = null
        private set

    override fun checkAvailability(onResult: (available: Boolean) -> Unit) {
        events += "checkAvailability"
        val result = available
        if (result == null) pendingAvailabilityCallback = onResult else onResult(result)
    }

    override fun requestConsent(onResult: (granted: Boolean) -> Unit) {
        events += "requestConsent"
        onResult(consentGranted)
    }

    override fun startRetriever(
        range: IncomingCallRange,
        listener: IncomingCallRetrieverGateway.RetrieverListener
    ) {
        events += "startRetriever"
        startedRange = range
        retrieverListener = listener
    }

    override fun stop() {
        stopped = true
        retrieverListener = null
    }

    fun deliverIncomingCall(number: String) {
        retrieverListener?.onIncomingCall(number)
    }

    fun deliverFailure(e: Throwable) {
        retrieverListener?.onFailure(e)
    }
}

/**
 * [FlashCallInterceptionStrategy] driven manually by tests.
 */
internal class FakeInterceptionStrategy(
    private val source: VerificationSourceType = VerificationSourceType.INTERCEPTION
) : FlashCallInterceptionStrategy {

    var callback: FlashCallInterceptionStrategy.Callback? = null
        private set
    var startCount = 0
        private set
    var stopCount = 0
        private set

    override fun start(callback: FlashCallInterceptionStrategy.Callback) {
        startCount++
        this.callback = callback
    }

    override fun stop() {
        stopCount++
        callback = null
    }

    fun deliverIncomingCall(number: String) {
        callback?.onIncomingCall(number, source)
    }

    fun fail(e: Throwable = RuntimeException("failed")) {
        val current = callback ?: return
        callback = null
        current.onStrategyFailed(e)
    }
}
