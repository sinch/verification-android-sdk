package com.sinch.verification.all

import androidx.activity.ComponentActivity
import com.sinch.logging.logger
import com.sinch.verification.all.auto.AutoVerificationMethod
import com.sinch.verification.all.auto.config.AutoVerificationConfig
import com.sinch.verification.callout.CalloutVerificationMethod
import com.sinch.verification.callout.config.CalloutVerificationConfig
import com.sinch.verification.core.internal.Verification
import com.sinch.verification.core.internal.VerificationMethodType
import com.sinch.verification.flashcall.FlashCallVerificationMethod
import com.sinch.verification.flashcall.config.FlashCallVerificationConfig
import com.sinch.verification.seamless.SeamlessVerificationMethod
import com.sinch.verification.seamless.config.SeamlessVerificationConfig
import com.sinch.verification.sms.SmsVerificationMethod
import com.sinch.verification.sms.config.SmsVerificationConfig

/**
 * Helper object creating any type of [Verification] based on [CommonVerificationInitializationParameters].
 */
object BasicVerificationMethodBuilder {

    /**
     * Creates a [Verification] instance.
     * @param commonVerificationInitializationParameters Properties of Verification that are used by each verification method builder.
     */
    @Suppress("DEPRECATION")
    @JvmStatic
    fun createVerification(
        commonVerificationInitializationParameters: CommonVerificationInitializationParameters
    ) =
        createVerification(commonVerificationInitializationParameters, null)

    /**
     * Creates a [Verification] instance.
     * @param commonVerificationInitializationParameters Properties of Verification that are used by each verification method builder.
     * @param appHash Optional application hash needed by [SmsVerificationMethod].
     */
    @Deprecated(
        "For security purposes configure your application hash directly on the Sinch web portal.",
        ReplaceWith("createVerification(commonVerificationInitializationParameters)")
    )
    @JvmStatic
    fun createVerification(
        commonVerificationInitializationParameters: CommonVerificationInitializationParameters,
        appHash: String?
    ) = when (commonVerificationInitializationParameters.verificationInitData.usedMethod) {
        VerificationMethodType.SMS -> commonVerificationInitializationParameters.asSmsVerification(
            appHash = appHash
        )

        VerificationMethodType.FLASHCALL -> commonVerificationInitializationParameters.asFlashcallVerification()
        VerificationMethodType.CALLOUT -> commonVerificationInitializationParameters.asCalloutVerification()
        VerificationMethodType.SEAMLESS -> commonVerificationInitializationParameters.asSeamlessVerification()
        VerificationMethodType.AUTO -> commonVerificationInitializationParameters.asAutoVerification(
            appHash = appHash
        )
    }
}

private fun CommonVerificationInitializationParameters.asSmsVerification(appHash: String?) =
    SmsVerificationMethod.Builder().config(
        SmsVerificationConfig.Builder()
            .globalConfig(globalConfig)
            .withVerificationProperties(verificationInitData)
            .appHash(appHash)
            .build()
    )
        .initializationListener(initiationListener)
        .verificationListener(verificationListener)
        .build()

private fun CommonVerificationInitializationParameters.asFlashcallVerification(): Verification {
    val configBuilder = FlashCallVerificationConfig.Builder()
        .globalConfig(globalConfig)
        .withVerificationProperties(verificationInitData)
        .incomingCallRetrieverEnabled(incomingCallRetrieverEnabled)
    when (val usedActivity = activity) {
        null -> Unit
        is ComponentActivity -> configBuilder.activity(usedActivity)
        else -> logger().warn(
            "Flashcall Incoming Call Retriever needs a ComponentActivity (for example AppCompatActivity), " +
                "got ${usedActivity::class.java.name}. The API will not be used."
        )
    }
    return FlashCallVerificationMethod.Builder().config(configBuilder.build())
        .initializationListener(initiationListener)
        .verificationListener(verificationListener)
        .build()
}

private fun CommonVerificationInitializationParameters.asCalloutVerification() =
    CalloutVerificationMethod.Builder().config(
        CalloutVerificationConfig.Builder()
            .globalConfig(globalConfig)
            .withVerificationProperties(verificationInitData)
            .build()
    )
        .initializationListener(initiationListener)
        .verificationListener(verificationListener)
        .build()

private fun CommonVerificationInitializationParameters.asSeamlessVerification(): Verification {
    val configBuilder = SeamlessVerificationConfig.Builder()
        .globalConfig(globalConfig)
        .withVerificationProperties(verificationInitData)
    activity?.let { configBuilder.activity(it) }
    return SeamlessVerificationMethod.Builder().config(configBuilder.build())
        .initializationListener(initiationListener)
        .verificationListener(verificationListener)
        .build()
}

@Suppress("DEPRECATION")
private fun CommonVerificationInitializationParameters.asAutoVerification(appHash: String? = null): Verification {
    val configBuilder = AutoVerificationConfig.Builder()
        .globalConfig(globalConfig)
        .withVerificationProperties(verificationInitData)
        .appHash(appHash)
        .incomingCallRetrieverEnabled(incomingCallRetrieverEnabled)
    activity?.let { configBuilder.activity(it) }
    return AutoVerificationMethod.Builder().config(configBuilder.build())
        .initializationListener(initiationListener)
        .verificationListener(verificationListener)
        .build()
}