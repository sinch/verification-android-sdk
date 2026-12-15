package com.sinch.verification.all.auto.config

import android.app.Activity
import com.sinch.verification.core.config.VerificationMethodConfigCreator

interface AutoVerificationConfigCreator :
    VerificationMethodConfigCreator<AutoVerificationConfigCreator, AutoVerificationConfig> {
    @Deprecated("For security purposes configure your application hash directly on the Sinch web portal.")
    fun appHash(appHash: String?): AutoVerificationConfigCreator

    /**
     * Assigns the activity used for UI driven sub-methods: the seamless v2 digital credential picker
     * and the Google Play services Incoming Call Retriever consent screen of flashcall (the latter
     * requires an `androidx.activity.ComponentActivity`). The activity is held weakly.
     * @param activity Activity hosting the verification UI.
     * @return Instance of builder with assigned activity.
     */
    fun activity(activity: Activity): AutoVerificationConfigCreator

    /**
     * Enables or disables the Google Play services Incoming Call Retriever API for the flashcall
     * sub-method (enabled by default). In the auto flow the consent screen is shown after the
     * initiation, only if the backend returned flashcall details.
     * @param enabled False to never use the API (no consent screen is shown).
     * @return Instance of builder with assigned flag.
     */
    fun incomingCallRetrieverEnabled(enabled: Boolean): AutoVerificationConfigCreator
}
