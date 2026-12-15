package com.sinch.verification.flashcall.verification.interceptor.retriever

import android.os.Handler
import android.os.Looper
import com.sinch.logging.logger

/**
 * Prepares the Incoming Call Retriever before the flashcall verification is initiated: checks the
 * API availability (bounded by [availabilityTimeout]) and asks the user for consent. Doing it before
 * initiation makes sure the consent screen is gone before the flashcall arrives.
 * @param gateway Gateway to the Incoming Call Retriever API.
 * @param availabilityTimeout Maximum time in milliseconds to wait for the availability check.
 */
internal class IncomingCallRetrieverPreparation(
    private val gateway: IncomingCallRetrieverGateway,
    private val availabilityTimeout: Long = DEFAULT_AVAILABILITY_TIMEOUT
) {

    companion object {
        const val DEFAULT_AVAILABILITY_TIMEOUT = 2000L
    }

    private val logger = logger()
    private val handler = Handler(Looper.getMainLooper())
    private var onDone: ((Boolean) -> Unit)? = null

    private val availabilityTimeoutRunnable = Runnable {
        logger.info("Incoming Call Retriever availability check timed out")
        finish(false)
    }

    /**
     * Runs the preparation.
     * @param onDone Invoked once with true if the retriever is available and the user granted consent.
     */
    fun run(onDone: (ready: Boolean) -> Unit) {
        this.onDone = onDone
        handler.postDelayed(availabilityTimeoutRunnable, availabilityTimeout)
        gateway.checkAvailability { available ->
            if (this.onDone == null) return@checkAvailability
            handler.removeCallbacks(availabilityTimeoutRunnable)
            if (available) {
                gateway.requestConsent { granted ->
                    logger.info("Incoming Call Retriever consent granted: $granted")
                    finish(granted)
                }
            } else {
                finish(false)
            }
        }
    }

    /**
     * Cancels the preparation; the callback passed to [run] is not invoked anymore.
     */
    fun cancel() {
        onDone = null
        handler.removeCallbacks(availabilityTimeoutRunnable)
    }

    private fun finish(ready: Boolean) {
        val callback = onDone ?: return
        cancel()
        callback(ready)
    }
}
