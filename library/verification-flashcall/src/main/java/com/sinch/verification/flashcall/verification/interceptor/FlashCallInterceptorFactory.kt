package com.sinch.verification.flashcall.verification.interceptor

import android.content.Context
import com.sinch.logging.logger
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.core.verification.interceptor.CodeInterceptionListener
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.verification.callhistory.CallLogStrategy
import com.sinch.verification.flashcall.verification.callhistory.ContentProviderCallHistoryReader
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverGateway
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverStrategy
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverSupport
import com.sinch.verification.flashcall.verification.matcher.FlashCallPatternMatcher
import com.sinch.verification.utils.permission.Permission
import com.sinch.verification.utils.permission.PermissionUtils
import java.util.Date

/**
 * Creates [FlashCallInterceptor] instances together with the [FlashCallInterceptionStrategy]
 * list available for the given initiation response:
 * 1. Incoming Call Retriever, if the API returned a valid number range and the retriever can be
 *    used (see [IncomingCallRetrieverSupport]).
 * 2. Call log, if [Permission.READ_CALL_LOG] is granted.
 *
 * Both run at the same time; manual entry is always possible.
 */
class FlashCallInterceptorFactory internal constructor(
    private val context: Context,
    private val retrieverGatewayProvider: () -> IncomingCallRetrieverGateway?
) {

    /**
     * @param context Context reference.
     * @param activityTracker Tracker following the activity used to show the Incoming Call Retriever consent
     * screen, or null if there is none.
     * @param incomingCallRetrieverEnabled Whether the Incoming Call Retriever API may be used.
     */
    constructor(
        context: Context,
        activityTracker: ActivityTracker?,
        incomingCallRetrieverEnabled: Boolean
    ) : this(
        context = context,
        retrieverGatewayProvider = {
            IncomingCallRetrieverSupport.createGatewayIfSupported(
                context = context,
                activityTracker = activityTracker,
                enabled = incomingCallRetrieverEnabled
            )
        }
    )

    private val logger = logger()

    /**
     * Creates the interceptor.
     * @param details Details returned by the initiation API call.
     * @param callHistoryStartDate Date from which the call log is checked (start of the initiation).
     * @param interceptionListener Listener to be notified about the interception process results.
     */
    fun create(
        details: FlashCallInitializationDetails,
        callHistoryStartDate: Date,
        interceptionListener: CodeInterceptionListener
    ): FlashCallInterceptor = FlashCallInterceptor(
        flashCallPatternMatcher = FlashCallPatternMatcher(details.cliFilter),
        strategies = createStrategies(details, callHistoryStartDate),
        reportTimeout = details.reportTimeout,
        interceptionTimeout = details.interceptionTimeout,
        interceptionListener = interceptionListener
    )

    internal fun createStrategies(
        details: FlashCallInitializationDetails,
        callHistoryStartDate: Date
    ): List<FlashCallInterceptionStrategy> = buildList {
        val range = details.incomingCallRange
        if (range == null) {
            logger.info("No valid number range returned by the API, Incoming Call Retriever not used")
        } else {
            retrieverGatewayProvider()?.let { add(IncomingCallRetrieverStrategy(it, range)) }
        }
        if (PermissionUtils.isPermissionGranted(context, Permission.READ_CALL_LOG)) {
            add(
                CallLogStrategy(
                    context = context,
                    callHistoryReader = ContentProviderCallHistoryReader(context.contentResolver),
                    callHistoryStartDate = callHistoryStartDate
                )
            )
        } else {
            logger.info("${Permission.READ_CALL_LOG} not granted, call log not used")
        }
    }
}
