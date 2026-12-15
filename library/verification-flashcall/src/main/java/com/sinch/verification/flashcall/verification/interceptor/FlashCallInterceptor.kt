package com.sinch.verification.flashcall.verification.interceptor

import com.sinch.verification.core.internal.VerificationMethodType
import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.internal.pattern.PatternMatcher
import com.sinch.verification.core.verification.interceptor.BasicCodeInterceptor
import com.sinch.verification.core.verification.interceptor.CodeInterceptionListener
import com.sinch.verification.core.verification.interceptor.CodeInterceptionTimeoutException
import com.sinch.verification.core.verification.interceptor.InterceptorState
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.core.verification.response.VerificationListener
import com.sinch.verification.flashcall.FlashCallVerificationMethod
import com.sinch.verification.flashcall.FlashCallVerificationService
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails

/**
 * Code interceptor used to handle automatic verification code interception for
 * [FlashCallVerificationMethod]. The incoming calls are captured by [strategies] (all of them run
 * at the same time, the first call matching [FlashCallInitializationDetails.cliFilter] wins). With
 * no strategies, or when all of them fail, the number can still be entered manually.
 * Use [FlashCallInterceptorFactory] to create instances.
 * @param flashCallPatternMatcher Matcher to be used to check if incoming call matches [FlashCallInitializationDetails.cliFilter].
 * @param strategies Strategies used to capture the incoming calls.
 * @param reportTimeout Timeout in milliseconds after which interceptor should stop and report it's work to the backend. (make [FlashCallVerificationService.reportVerification] request).
 * @param interceptionTimeout Maximum timeout in milliseconds after which [CodeInterceptionTimeoutException] is passed to the [VerificationListener]
 * @param interceptionListener Listener to be notified about the interception process results.
 */
class FlashCallInterceptor(
    private val flashCallPatternMatcher: PatternMatcher,
    private val strategies: List<FlashCallInterceptionStrategy>,
    private val reportTimeout: Long,
    interceptionTimeout: Long,
    interceptionListener: CodeInterceptionListener
) :
    BasicCodeInterceptor(
        interceptionTimeout,
        interceptionListener,
        VerificationMethodType.FLASHCALL
    ) {

    init {
        if (interceptionTimeout > reportTimeout) {
            throw (CodeInterceptionException("Interception timeout cannot be greater then report timeout"))
        }
    }

    private val activeStrategies = mutableSetOf<FlashCallInterceptionStrategy>()

    private val delayedStopRunnable = Runnable {
        stop()
    }

    override val shouldInterceptorStopWhenTimedOut: Boolean
        get() = false

    var codeInterceptionState: CodeInterceptionState = CodeInterceptionState.NONE
        private set

    /**
     * True if the interceptor was able to observe incoming calls for its whole lifetime (at least
     * one strategy kept running) or captured the call. When false, [codeInterceptionState] being
     * [CodeInterceptionState.NONE] does not mean that no call arrived.
     */
    var wasObservingCalls: Boolean = false
        private set

    override fun onInterceptorStarted() {
        if (strategies.isEmpty()) {
            logger.info("No automatic flashcall interception available, waiting for manual input")
        }
        strategies.forEach { strategy ->
            // A strategy may capture the call synchronously, which stops the interceptor.
            if (state == InterceptorState.DONE) return
            activeStrategies += strategy
            strategy.start(StrategyCallback(strategy))
        }
    }

    override fun onInterceptorStopped() {
        cancelHandler.removeCallbacks(delayedStopRunnable)
        wasObservingCalls = wasObservingCalls || activeStrategies.isNotEmpty()
        activeStrategies.clear()
        strategies.forEach { it.stop() }
    }

    override fun onInterceptorTimedOut() {
        val extraReportTimeout = reportTimeout - interceptionTimeout
        logger.info("onInterceptorTimedOut, still reporting calls for $extraReportTimeout ms")
        cancelHandler.postDelayed(delayedStopRunnable, extraReportTimeout)
    }

    private fun onIncomingCall(number: String, source: VerificationSourceType) {
        if (state == InterceptorState.DONE) return
        logger.info("Incoming call from $number captured from $source")
        if (flashCallPatternMatcher.matches(number)) {
            wasObservingCalls = true
            codeIntercepted(number, source)
        }
    }

    private fun onStrategyFailed(strategy: FlashCallInterceptionStrategy, e: Throwable) {
        logger.info("Flashcall interception strategy ${strategy::class.java.simpleName} failed", e)
        activeStrategies -= strategy
        if (activeStrategies.isEmpty() && state != InterceptorState.DONE) {
            logger.info("No automatic flashcall interception left, waiting for manual input")
        }
    }

    private fun codeIntercepted(number: String, sourceType: VerificationSourceType) {
        codeInterceptionState =
            if (isPastInterceptionTimeout) CodeInterceptionState.LATE else CodeInterceptionState.NORMAL
        logger.info("codeIntercepted isPastInterceptionTimeout?  $isPastInterceptionTimeout source is $sourceType")
        if (!isPastInterceptionTimeout) {
            interceptionListener.onCodeIntercepted(number, sourceType)
        }
        stop()
    }

    private inner class StrategyCallback(
        private val strategy: FlashCallInterceptionStrategy
    ) : FlashCallInterceptionStrategy.Callback {

        override fun onIncomingCall(number: String, source: VerificationSourceType) =
            this@FlashCallInterceptor.onIncomingCall(number, source)

        override fun onStrategyFailed(e: Throwable) =
            this@FlashCallInterceptor.onStrategyFailed(strategy, e)
    }

}
