package com.sinch.verification.all.auto.verification.interceptor

import android.content.Context
import com.sinch.verification.core.initiation.response.InitiationDetails
import com.sinch.verification.core.internal.VerificationMethodType
import com.sinch.verification.core.verification.interceptor.CodeInterceptor
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptorFactory
import com.sinch.verification.sms.initialization.SmsInitializationDetails
import com.sinch.verification.sms.verification.interceptor.SmsCodeInterceptor
import java.util.Date

/**
 * [SubCodeInterceptorFactory] that creates CodeInterceptors that passes interception results
 * together with [VerificationMethodType] connected with the process.
 * @param context Android context reference
 * @param subCodeInterceptionListener Listener to be notified about the code interception results.
 * @param flashCallInterceptorFactory Factory creating the flashcall interceptor with its capture strategies.
 * @param initiationStartDate Date the verification was initiated at (start of the call log check).
 */
class SinchSubCodeInterceptorFactory(
    private val context: Context,
    private val subCodeInterceptionListener: SubCodeInterceptionListener,
    private val flashCallInterceptorFactory: FlashCallInterceptorFactory = FlashCallInterceptorFactory(
        context = context,
        activityTracker = null,
        incomingCallRetrieverEnabled = false
    ),
    private val initiationStartDate: Date = Date()
) :
    SubCodeInterceptorFactory {

    override fun create(details: InitiationDetails): CodeInterceptor? {
        return details.run {
            when (this) {
                is SmsInitializationDetails -> SmsCodeInterceptor(
                    context = context,
                    interceptionListener = AutoVerificationMethodSubCodeInterceptionListener(
                        VerificationMethodType.SMS,
                        subCodeInterceptionListener
                    ),
                    interceptionTimeout = interceptionTimeout
                )

                is FlashCallInitializationDetails -> flashCallInterceptorFactory.create(
                    details = this,
                    callHistoryStartDate = initiationStartDate,
                    interceptionListener = AutoVerificationMethodSubCodeInterceptionListener(
                        VerificationMethodType.FLASHCALL,
                        subCodeInterceptionListener
                    )
                )

                else -> null
            }
        }
    }

}