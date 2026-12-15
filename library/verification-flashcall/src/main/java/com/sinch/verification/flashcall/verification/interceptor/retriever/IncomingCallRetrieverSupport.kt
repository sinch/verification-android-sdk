package com.sinch.verification.flashcall.verification.interceptor.retriever

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import com.sinch.logging.logger
import com.sinch.verification.core.internal.utils.ActivityTracker

/**
 * Synchronous checks deciding whether the Incoming Call Retriever API can be used at all. The
 * Play services availability of the API itself is checked asynchronously by
 * [IncomingCallRetrieverGateway.checkAvailability].
 */
internal object IncomingCallRetrieverSupport {

    private val logger = logger()

    /**
     * Creates a gateway if the Incoming Call Retriever API can be used.
     * @param context Context reference.
     * @param activityTracker Tracker following the activity provided by the integrator, used for the
     * consent screens.
     * @param enabled Value of the `incomingCallRetrieverEnabled` config flag.
     * @param gatewayFactory Creates the gateway for a tracker of an eligible activity.
     * @return The gateway or null if the API cannot be used.
     */
    fun createGatewayIfSupported(
        context: Context,
        activityTracker: ActivityTracker?,
        enabled: Boolean,
        gatewayFactory: (ActivityTracker) -> IncomingCallRetrieverGateway = ::GmsIncomingCallRetrieverGateway
    ): IncomingCallRetrieverGateway? {
        val activity = activityTracker?.activity
        val reason = when {
            !enabled -> "it is disabled in the config"
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> "it requires Android 10+"
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ->
                "the device has no telephony"

            activityTracker == null -> "no activity was provided in the config"
            activity == null -> "the provided activity is gone or finishing"
            activity !is ComponentActivity -> "the provided activity is not a ComponentActivity"
            else -> null
        }
        if (reason != null) {
            logger.info("Incoming Call Retriever not used because $reason")
            return null
        }
        return gatewayFactory(activityTracker!!)
    }
}
