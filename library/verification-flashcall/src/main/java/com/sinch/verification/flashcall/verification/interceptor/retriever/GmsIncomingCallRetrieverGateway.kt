package com.sinch.verification.flashcall.verification.interceptor.retriever

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.google.android.gms.auth.api.phone.IncomingCallRetriever
import com.google.android.gms.auth.api.phone.IncomingCallRetrieverClient
import com.google.android.gms.auth.api.phone.IncomingCallRetrieverRequest
import com.google.android.gms.auth.api.phone.IncomingCallRetrieverResponse
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.tasks.Task
import com.sinch.logging.logger
import com.sinch.verification.core.internal.error.CodeInterceptionException
import com.sinch.verification.core.internal.utils.ActivityTracker

/**
 * [IncomingCallRetrieverGateway] backed by Google Play services. The consent screens are launched
 * by [ConsentLauncher], which holds the activity weakly and follows it across a configuration
 * change (for example rotation) while a screen is shown, as long as the recreated activity (same
 * class, same task) appears within a few seconds. In any other case, such as the activity being
 * finished, consent is treated as not granted.
 * @param activityTracker Tracker following the activity used to show the consent screens.
 */
internal class GmsIncomingCallRetrieverGateway(activityTracker: ActivityTracker) :
    IncomingCallRetrieverGateway {

    private val logger = logger()
    private val consentLauncher = ConsentLauncher(activityTracker)
    private val appContext: Context = activityTracker.application

    private var stopped = false
    private var statusReceiver: BroadcastReceiver? = null

    override fun checkAvailability(onResult: (available: Boolean) -> Unit) {
        val client = clientOrNull() ?: return onResult(false)
        try {
            GoogleApiAvailability.getInstance().checkApiAvailability(client)
                .addOnSuccessListener { if (!stopped) onResult(true) }
                .addOnFailureListener { e ->
                    logger.info("Incoming Call Retriever API is not available", e)
                    if (!stopped) onResult(false)
                }
        } catch (e: Exception) {
            logger.warn("Checking Incoming Call Retriever API availability failed", e)
            onResult(false)
        }
    }

    override fun requestConsent(onResult: (granted: Boolean) -> Unit) {
        val client = clientOrNull() ?: return onResult(false)
        runTask(
            task = { client.startUserConsent() },
            onFailure = { e ->
                logger.info("Starting Incoming Call Retriever consent failed", e)
                onResult(false)
            },
            onSuccess = { pendingIntent ->
                launchForResult(pendingIntent) { result -> onResult(result.isConsentGranted()) }
            }
        )
    }

    override fun startRetriever(
        range: IncomingCallRange,
        listener: IncomingCallRetrieverGateway.RetrieverListener
    ) {
        val client = clientOrNull()
            ?: return listener.onFailure(CodeInterceptionException("Activity no longer available"))
        val request = IncomingCallRetrieverRequest(
            range.countryCode,
            range.prefix,
            range.startRange,
            range.endRange
        )
        registerStatusReceiver(listener)
        runTask(
            task = { client.startIncomingCallRetriever(request) },
            onFailure = { e -> failRetriever(listener, e) },
            onSuccess = { pendingIntent ->
                launchForResult(pendingIntent) { result ->
                    if (result.isConsentGranted()) {
                        logger.info("Incoming Call Retriever started for range $range")
                    } else {
                        failRetriever(
                            listener,
                            CodeInterceptionException("Incoming Call Retriever consent not granted")
                        )
                    }
                }
            }
        )
    }

    override fun stop() {
        stopped = true
        consentLauncher.cancel()
        unregisterStatusReceiver()
    }

    private fun clientOrNull(): IncomingCallRetrieverClient? {
        val activity = consentLauncher.activity
        if (stopped || activity == null) return null
        return IncomingCallRetriever.getClient(activity)
    }

    private fun <T> runTask(
        task: () -> Task<T>,
        onFailure: (Exception) -> Unit,
        onSuccess: (T) -> Unit
    ) {
        try {
            task()
                .addOnSuccessListener { if (!stopped) onSuccess(it) }
                .addOnFailureListener { if (!stopped) onFailure(it) }
        } catch (e: Exception) {
            onFailure(e)
        }
    }

    private fun failRetriever(
        listener: IncomingCallRetrieverGateway.RetrieverListener,
        e: Throwable
    ) {
        unregisterStatusReceiver()
        if (!stopped) listener.onFailure(e)
    }

    private fun registerStatusReceiver(listener: IncomingCallRetrieverGateway.RetrieverListener) {
        unregisterStatusReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != IncomingCallRetriever.PHONE_VERIFICATION_STATUS_INTENT_ACTION) return
                unregisterStatusReceiver()
                if (stopped) return
                val response = IntentCompat.getParcelableExtra(
                    intent,
                    IncomingCallRetriever.PHONE_VERIFICATION_STATUS_INTENT_EXTRA,
                    IncomingCallRetrieverResponse::class.java
                )
                val number = response?.phoneNumber
                logger.debug(
                    "Incoming Call Retriever status ${response?.incomingCallVerificationStatusCode}, " +
                        "details: ${response?.errorDetails}"
                )
                // Play services sets the phone number only for a successful interception.
                if (!number.isNullOrEmpty()) {
                    listener.onIncomingCall(number)
                } else {
                    listener.onFailure(
                        CodeInterceptionException(
                            "Incoming Call Retriever failed with status " +
                                "${response?.incomingCallVerificationStatusCode}: ${response?.errorDetails}"
                        )
                    )
                }
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(IncomingCallRetriever.PHONE_VERIFICATION_STATUS_INTENT_ACTION),
            IncomingCallRetriever.SEND_PERMISSION,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        statusReceiver = receiver
    }

    private fun unregisterStatusReceiver() {
        val receiver = statusReceiver ?: return
        statusReceiver = null
        try {
            appContext.unregisterReceiver(receiver)
        } catch (e: IllegalArgumentException) {
            logger.debug("Status receiver was not registered", e)
        }
    }

    private fun launchForResult(pendingIntent: PendingIntent, onResult: (ActivityResult?) -> Unit) {
        if (stopped) {
            onResult(null)
            return
        }
        consentLauncher.launch(pendingIntent) { result -> if (!stopped) onResult(result) }
    }

    private fun ActivityResult?.isConsentGranted(): Boolean {
        if (this == null || resultCode != Activity.RESULT_OK) return false
        @Suppress("DEPRECATION")
        val status = data?.extras?.get(IncomingCallRetriever.ACTIVITY_RESULT_INTENT_EXTRA_STATUS_CODE)
        return when (status) {
            null -> true
            is Int -> status == CommonStatusCodes.SUCCESS || status == CommonStatusCodes.SUCCESS_CACHE
            else -> status.toString() in SUCCESS_STATUS_NAMES
        }
    }

    private companion object {
        val SUCCESS_STATUS_NAMES = setOf(
            CommonStatusCodes.SUCCESS.toString(),
            CommonStatusCodes.SUCCESS_CACHE.toString(),
            CommonStatusCodes.getStatusCodeString(CommonStatusCodes.SUCCESS),
            CommonStatusCodes.getStatusCodeString(CommonStatusCodes.SUCCESS_CACHE)
        )
    }
}
