package com.sinch.verification.flashcall.config

import androidx.activity.ComponentActivity
import com.sinch.metadata.AndroidMetadataFactory
import com.sinch.verification.core.BaseVerificationMethodConfigBuilder
import com.sinch.verification.core.config.GlobalConfigSetter
import com.sinch.verification.core.config.InitialSetter
import com.sinch.verification.core.config.general.GlobalConfig
import com.sinch.verification.core.config.method.VerificationMethodConfig
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.core.verification.VerificationLanguage
import com.sinch.verification.flashcall.FlashCallVerificationMethod
import com.sinch.verification.flashcall.FlashCallVerificationService
import com.sinch.verification.flashcall.verification.interceptor.retriever.GmsIncomingCallRetrieverGateway
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverGateway
import com.sinch.verificationcore.BuildConfig
import java.lang.ref.WeakReference

/**
 * Configuration used by [FlashCallVerificationMethod] to handle flashcall verification.
 * @param globalConfig Global SDK configuration reference.
 * @param number Phone number that needs be verified.
 * @property honourEarlyReject Flag indicating if the verification process should honour early rejection rules.
 * @property custom Custom string that is passed with the initiation request.
 * @param reference Reference string that is passed with the initiation request for tracking purposes.
 * @param activity Activity used to show the Google Play services Incoming Call Retriever consent screen. Held
 * weakly, so it can be garbage collected after it is destroyed. Without it the retriever is not used.
 * @property incomingCallRetrieverEnabled Whether the Google Play services Incoming Call Retriever API may be used
 * (true by default). It is only used when an [activity] is set, the device and the app are supported by the API
 * and the backend returned a number range. Set to false to never show the retriever consent screen.
 * @param incomingCallRetrieverGatewayFactory Creates the gateway to the Incoming Call Retriever API for the given
 * activity. Internal; replaced by a fake in tests.
 */
class FlashCallVerificationConfig internal constructor(
    globalConfig: GlobalConfig,
    number: String,
    honourEarlyReject: Boolean = true,
    custom: String? = null,
    reference: String? = null,
    activity: ComponentActivity? = null,
    val incomingCallRetrieverEnabled: Boolean = true,
    internal val incomingCallRetrieverGatewayFactory: (ActivityTracker) -> IncomingCallRetrieverGateway =
        ::GmsIncomingCallRetrieverGateway
) : VerificationMethodConfig<FlashCallVerificationService>(
    globalConfig = globalConfig,
    number = number,
    honourEarlyReject = honourEarlyReject,
    custom = custom,
    reference = reference,
    apiService = globalConfig.retrofit.create(FlashCallVerificationService::class.java),
    acceptedLanguages = emptyList(),
    metadataFactory = AndroidMetadataFactory(
        globalConfig.context,
        BuildConfig.SINCH_SDK_VERSION_NAME,
        BuildConfig.FLAVOR
    )
) {

    private val activityRef: WeakReference<ComponentActivity>? = activity?.let { WeakReference(it) }

    /** Returns the activity for the Incoming Call Retriever consent screen, or null if not set or already collected. */
    internal val activityContext: ComponentActivity? get() = activityRef?.get()

    /**
     * Builder implementing fluent builder pattern to create [FlashCallVerificationConfig] objects.
     */
    class Builder private constructor() :
        BaseVerificationMethodConfigBuilder<FlashCallVerificationConfigCreator>(),
        FlashCallVerificationConfigCreator {

        companion object {

            /**
             * Instance of builder that should be used to create [FlashCallVerificationConfig] object.
             */
            @JvmStatic
            val instance: GlobalConfigSetter<FlashCallVerificationConfigCreator>
                get() = Builder()

            operator fun invoke() = instance

        }

        private lateinit var globalConfig: GlobalConfig
        private var activity: ComponentActivity? = null
        private var incomingCallRetrieverEnabled: Boolean = true

        /**
         * Builds [FlashCallVerificationConfig] instance.
         * @return [FlashCallVerificationConfig] instance with previously defined parameters.
         */
        override fun build(): FlashCallVerificationConfig =
            FlashCallVerificationConfig(
                globalConfig = globalConfig,
                number = number.orEmpty(),
                honourEarlyReject = honourEarlyReject,
                custom = custom,
                reference = reference,
                activity = activity,
                incomingCallRetrieverEnabled = incomingCallRetrieverEnabled
            )

        /**
         * Assigns honourEarlyReject flag to the builder.
         * @param honourEarlyReject Flag indicating if the verification process should honour early rejection rules.
         * @return Instance of builder with assigned flag.
         */
        override fun honourEarlyReject(honourEarlyReject: Boolean) = apply {
            this.honourEarlyReject = honourEarlyReject
        }

        /**
         * Assigns custom string to the builder.
         * @param custom Custom string that is passed with the initiation request.
         * @return Instance of builder with assigned custom field.
         */
        override fun custom(custom: String?) = apply {
            this.custom = custom
        }

        /**
         * Assigns reference string to the builder.
         * @param reference Reference string that is passed with the initiation request for tracking purposes.
         * @return Instance of builder with assigned reference field.
         */
        override fun reference(reference: String?) = apply {
            this.reference = reference
        }

        /**
         * Assigns globalConfig value to the builder.
         * @param globalConfig Global SDK configuration reference.
         * @return Instance of builder with assigned globalConfig field.
         */
        override fun globalConfig(globalConfig: GlobalConfig): InitialSetter<FlashCallVerificationConfigCreator> =
            apply {
                this.globalConfig = globalConfig
            }

        /**
         * Assigns number value to the builder.
         * @param number Phone number that needs be verified.
         * @return Instance of builder with assigned number field.
         */
        override fun number(number: String): FlashCallVerificationConfigCreator = apply {
            this.number = number
        }

        /**
         * Assigns the activity used to show the Google Play services Incoming Call Retriever consent screen.
         * It needs to be an [ComponentActivity] (for example `AppCompatActivity`) and it is held weakly.
         * Without it the retriever is not used.
         * @param activity Activity hosting the verification UI.
         * @return Instance of builder with assigned activity.
         */
        override fun activity(activity: ComponentActivity): FlashCallVerificationConfigCreator = apply {
            this.activity = activity
        }

        /**
         * Enables or disables the Google Play services Incoming Call Retriever API (enabled by default).
         * @param enabled False to never use the API, so no consent screen is shown.
         * @return Instance of builder with assigned flag.
         */
        override fun incomingCallRetrieverEnabled(enabled: Boolean): FlashCallVerificationConfigCreator =
            apply {
                this.incomingCallRetrieverEnabled = enabled
            }

        /**
         * Not supported for flashcall verification.
         * @throws UnsupportedOperationException Always.
         */
        override fun skipLocalInitialization(): FlashCallVerificationConfigCreator {
            throw UnsupportedOperationException(
                "Skipping local initialization is not yet supported for Flashcall " +
                    "verification"
            )
        }

        /**
         * Accepted languages are ignored, flashcall verification does not support them.
         * @param acceptedLanguages Ignored.
         * @return Instance of the builder.
         */
        override fun acceptedLanguages(acceptedLanguages: List<VerificationLanguage>) =
            this.also {
                logger.debug("This verification method currently does not support accepted languages")
            }

    }

}
