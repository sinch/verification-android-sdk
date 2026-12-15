package com.sinch.verification.flashcall.verification.interceptor.retriever

/**
 * Thin layer over the Google Play services Incoming Call Retriever API, so the flashcall logic does
 * not depend on Play services types directly. All callbacks are invoked on the main thread and are
 * not invoked anymore after [stop].
 */
internal interface IncomingCallRetrieverGateway {

    /**
     * Checks whether Play services can serve the Incoming Call Retriever API on this device.
     * @param onResult Invoked with true if the API is available.
     */
    fun checkAvailability(onResult: (available: Boolean) -> Unit)

    /**
     * Shows the user consent screen (unless consent was granted recently).
     * @param onResult Invoked with true if the user granted the consent.
     */
    fun requestConsent(onResult: (granted: Boolean) -> Unit)

    /**
     * Starts intercepting the first incoming call from [range]. Asks for user consent first if it
     * was not granted recently.
     * @param range Range of numbers the call is expected from.
     * @param listener Listener notified about the result.
     */
    fun startRetriever(range: IncomingCallRange, listener: RetrieverListener)

    /**
     * Cancels any pending operation and releases all resources.
     */
    fun stop()

    /**
     * Listener notified about the result of [startRetriever].
     */
    interface RetrieverListener {

        /**
         * Invoked when Play services intercepted (and rejected) the incoming call.
         * @param number Number of the intercepted call.
         */
        fun onIncomingCall(number: String)

        /**
         * Invoked when the retriever could not be started or did not intercept the call.
         * @param e Reason of the failure.
         */
        fun onFailure(e: Throwable)
    }
}
