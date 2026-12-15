package com.sinch.verification.flashcall.config

import androidx.activity.ComponentActivity
import com.sinch.verification.core.config.VerificationMethodConfigCreator

interface FlashCallVerificationConfigCreator :
    VerificationMethodConfigCreator<FlashCallVerificationConfigCreator, FlashCallVerificationConfig> {

    /**
     * Assigns the activity used to show the Google Play services Incoming Call Retriever consent
     * screen. Needs an `androidx.activity.ComponentActivity` (for example `AppCompatActivity`); the
     * activity is held weakly.
     * @param activity Activity hosting the verification UI.
     * @return Instance of builder with assigned activity.
     */
    fun activity(activity: ComponentActivity): FlashCallVerificationConfigCreator

    /**
     * Enables or disables the Google Play services Incoming Call Retriever API (enabled by default).
     * @param enabled False to never use the API (no consent screen is shown).
     * @return Instance of builder with assigned flag.
     */
    fun incomingCallRetrieverEnabled(enabled: Boolean): FlashCallVerificationConfigCreator
}
