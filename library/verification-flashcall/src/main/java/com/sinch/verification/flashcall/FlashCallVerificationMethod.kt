package com.sinch.verification.flashcall

import com.sinch.logging.logger
import com.sinch.verification.core.config.method.AutoInterceptedVerificationMethod
import com.sinch.verification.core.config.method.VerificationMethodCreator
import com.sinch.verification.core.initiation.InitiationApiCallback
import com.sinch.verification.core.initiation.VerificationIdentity
import com.sinch.verification.core.initiation.response.EmptyInitializationListener
import com.sinch.verification.core.internal.Verification
import com.sinch.verification.core.internal.VerificationMethodType
import com.sinch.verification.core.internal.VerificationState
import com.sinch.verification.core.internal.utils.ActivityTracker
import com.sinch.verification.core.internal.utils.enqueue
import com.sinch.verification.core.verification.IgnoredUnitApiCallback
import com.sinch.verification.core.verification.VerificationApiCallback
import com.sinch.verification.core.verification.model.VerificationSourceType
import com.sinch.verification.core.verification.model.flashcall.FlashCallVerificationDetails
import com.sinch.verification.core.verification.response.EmptyVerificationListener
import com.sinch.verification.core.verification.response.VerificationListener
import com.sinch.verification.flashcall.config.FlashCallVerificationConfig
import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.initialization.FlashCallInitializationListener
import com.sinch.verification.flashcall.initialization.FlashCallInitializationResponseData
import com.sinch.verification.flashcall.initialization.FlashCallVerificationInitializationData
import com.sinch.verification.flashcall.report.FlashCallReportData
import com.sinch.verification.flashcall.report.FlashCallReportDetails
import com.sinch.verification.flashcall.verification.FlashCallVerificationData
import com.sinch.verification.flashcall.verification.interceptor.CodeInterceptionState
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptor
import com.sinch.verification.flashcall.verification.interceptor.FlashCallInterceptorFactory
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverGateway
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverPreparation
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRetrieverSupport
import com.sinch.verification.utils.permission.Permission
import com.sinch.verification.utils.permission.PermissionUtils
import java.util.Date

typealias EmptyFlashCallInitializationListener = EmptyInitializationListener<FlashCallInitializationResponseData>
typealias SimpleInitializationFlashCallApiCallback = InitiationApiCallback<FlashCallInitializationResponseData>

/**
 * [Verification] that uses flashcalls to verify user's phone number. After initiated this method waits for an incoming phone call
 * that matches [FlashCallInitializationDetails.cliFilter] regex. The number is captured automatically by [FlashCallInterceptor]
 * when possible, and it can always be typed manually by the user and passed to [verify].
 *
 * Automatic capture uses every strategy available on the device at the same time:
 * 1. Google Play services Incoming Call Retriever API (no permissions needed). Used when the config has a
 *    `ComponentActivity` set (see [FlashCallVerificationConfig.Builder.activity]), the device runs Android 10+
 *    with Play services supporting the API and [FlashCallVerificationConfig.incomingCallRetrieverEnabled] is true.
 *    Google states that access to the API is restricted to approved apps and has to be requested per app (with the
 *    form linked from the Google API reference); it may work without approval during development, but this is not
 *    guaranteed for production. The user consent screen is shown before the initiation request is sent, so the
 *    initiation waits for the user.
 * 2. Call log, if the app declares and was granted `android.permission.READ_CALL_LOG`. The SDK does not
 *    declare this permission (it is restricted on Google Play); add it to your manifest to use this fallback.
 *
 * Use [FlashCallVerificationMethod.Builder] to create an instance of the verification.
 * @param config Reference to flashcall configuration object.
 * @param initializationListener Listener to be notified about verification initiation result.
 * @param verificationListener Listener to be notified about the verification process result.
 */
class FlashCallVerificationMethod private constructor(
    private val config: FlashCallVerificationConfig,
    private val initializationListener: FlashCallInitializationListener = EmptyFlashCallInitializationListener(),
    verificationListener: VerificationListener = EmptyVerificationListener()
) : AutoInterceptedVerificationMethod<FlashCallVerificationService, FlashCallInterceptor>(
    config,
    verificationListener
) {

    private val requestData: FlashCallVerificationInitializationData
        get() =
            FlashCallVerificationInitializationData(
                identity = VerificationIdentity(config.number.orEmpty()),
                honourEarlyReject = config.honourEarlyReject,
                custom = config.custom,
                reference = config.reference,
                metadata = config.metadataFactory.create()
            )

    override var codeInterceptor: FlashCallInterceptor? = null
    private var initiationStartDate = Date()

    /** Follows the config activity across configuration changes while the verification runs. */
    private var activityTracker: ActivityTracker? = null

    /** Pending Incoming Call Retriever preparation (availability check and consent) before initiation. */
    private var retrieverPreparation: IncomingCallRetrieverPreparation? = null

    /**
     * Gateway of the Incoming Call Retriever, kept from its creation so [stop] can release it (and close a
     * consent screen) at any point. It is only passed on to the interceptor if the user granted consent.
     */
    private var retrieverGateway: IncomingCallRetrieverGateway? = null
    private var isRetrieverPrepared = false

    override fun onPreInitiate(): Boolean {
        if (!PermissionUtils.isPermissionGranted(globalConfig.context, Permission.READ_CALL_LOG)) {
            logger.info("${Permission.READ_CALL_LOG} not granted, the call log will not be used to capture the flashcall")
        }
        initiationStartDate = Date()
        return true
    }

    override fun onInitiate() {
        activityTracker?.stop()
        activityTracker = config.activityContext?.let { ActivityTracker(it).apply { start() } }
        val gateway = IncomingCallRetrieverSupport.createGatewayIfSupported(
            context = globalConfig.context,
            activityTracker = activityTracker,
            enabled = config.incomingCallRetrieverEnabled,
            gatewayFactory = config.incomingCallRetrieverGatewayFactory
        )
        if (gateway == null) {
            sendInitiationRequest()
            return
        }
        retrieverGateway = gateway
        retrieverPreparation = IncomingCallRetrieverPreparation(gateway).also { preparation ->
            preparation.run { ready ->
                retrieverPreparation = null
                isRetrieverPrepared = ready
                if (!ready) gateway.stop()
                sendInitiationRequest()
            }
        }
    }

    private fun sendInitiationRequest() {
        logger.info("onInitiate called with requestData: $requestData")
        verificationService.initializeVerification(requestData).enqueue(
            retrofit = retrofit,
            apiCallback = SimpleInitializationFlashCallApiCallback(
                listener = initializationListener,
                statusListener = this,
                successCallback = { initializeInterceptor(it) })
        )
    }

    override fun onVerify(
        verificationCode: String,
        sourceType: VerificationSourceType,
        method: VerificationMethodType?
    ) {
        val id = id ?: return
        verificationService.verifyById(
            verificationId = id,
            data = FlashCallVerificationData(
                sourceType,
                FlashCallVerificationDetails(verificationCode)
            )
        ).enqueue(retrofit, VerificationApiCallback(verificationListener, this))
    }

    override fun stop() {
        retrieverPreparation?.cancel()
        retrieverPreparation = null
        retrieverGateway?.stop()
        super.stop()
        stopActivityTracking()
    }

    override fun update(newState: VerificationState) {
        super.update(newState)
        if (newState.isVerificationProcessFinished) stopActivityTracking()
    }

    private fun stopActivityTracking() {
        activityTracker?.stop()
        activityTracker = null
    }

    override fun report() {
        super.report()
        codeInterceptor?.let {
            if (it.codeInterceptionState == CodeInterceptionState.NONE && !it.wasObservingCalls) {
                logger.debug("Incoming calls were not observed, flashCall verification status not reported")
                return
            }
            verificationService.reportVerification(
                config.number.orEmpty(), FlashCallReportData(
                    FlashCallReportDetails(
                        isLateCall = it.codeInterceptionState == CodeInterceptionState.LATE,
                        isNoCall = it.codeInterceptionState == CodeInterceptionState.NONE
                    )
                ).also {
                    logger.debug("Reporting flashCall verification status. Data: $it")
                }
            ).enqueue(retrofit, IgnoredUnitApiCallback())
        }
    }

    private fun initializeInterceptor(data: FlashCallInitializationResponseData) {
        logger.info("Trying to initialize interceptor for flashcall")
        try {
            val preparedGateway = retrieverGateway.takeIf { isRetrieverPrepared }
            codeInterceptor = FlashCallInterceptorFactory(
                context = globalConfig.context,
                retrieverGatewayProvider = { preparedGateway }
            ).create(
                details = data.details,
                callHistoryStartDate = initiationStartDate,
                interceptionListener = this
            )
            codeInterceptor?.start()
        } catch (e: Exception) {
            verificationListener.onVerificationFailed(e)
        }
    }

    override fun onCodeIntercepted(code: String, source: VerificationSourceType) {
        verify(code, source)
    }

    override fun onCodeInterceptionError(e: Throwable) {
        verificationListener.onVerificationFailed(e)
    }

    /**
     * Builder implementing fluent builder pattern to create [FlashCallVerificationMethod] objects.
     */
    class Builder private constructor() :
        VerificationMethodCreator<FlashCallInitializationListener>,
        FlashCallVerificationConfigSetter {

        private val logger = logger()

        companion object {

            /**
             * Instance of builder that should be used to create [FlashCallVerificationMethod] object.
             */
            @JvmStatic
            val instance: FlashCallVerificationConfigSetter
                get() = Builder()

            operator fun invoke() = instance

        }

        private var initializationListener: FlashCallInitializationListener =
            EmptyFlashCallInitializationListener()
        private var verificationListener: VerificationListener = EmptyVerificationListener()

        private lateinit var config: FlashCallVerificationConfig

        /**
         * Assigns config to the builder.
         * @param config Reference to flashcall configuration object.
         * @return Instance of builder with assigned config.
         */
        override fun config(config: FlashCallVerificationConfig): VerificationMethodCreator<FlashCallInitializationListener> =
            apply {
                this.config = config
            }

        /**
         * Assigns verification listener to the builder.
         * @param verificationListener Listener to be notified about the verification process result.
         * @return Instance of builder with assigned verification listener.
         */
        override fun verificationListener(verificationListener: VerificationListener): VerificationMethodCreator<FlashCallInitializationListener> =
            apply {
                this.verificationListener = verificationListener
            }

        /**
         * Assigns initialization listener to the builder.
         * @param initializationListener Listener to be notified about verification initiation result.
         * @return Instance of builder with assigned initialization listener.
         */
        override fun initializationListener(initializationListener: FlashCallInitializationListener): VerificationMethodCreator<FlashCallInitializationListener> =
            apply {
                this.initializationListener = initializationListener
            }

        /**
         * Builds [FlashCallVerificationMethod] instance.
         * @return [Verification] instance with previously defined parameters.
         */
        override fun build(): Verification {
            return FlashCallVerificationMethod(
                config = config,
                initializationListener = initializationListener,
                verificationListener = verificationListener
            ).also {
                logger.debug("Created FlashCallVerificationMethod with config: $config")
            }
        }

    }

}