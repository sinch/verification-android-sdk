package com.sinch.verification.flashcall

import androidx.activity.ComponentActivity
import android.os.Build
import com.sinch.verification.core.config.general.GlobalConfig
import com.sinch.verification.flashcall.config.FlashCallVerificationConfig
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class FlashCallVerificationConfigTests {

    private val globalConfig = mockk<GlobalConfig>(relaxed = true) {
        every { retrofit } returns mockk {
            every { create(FlashCallVerificationService::class.java) } returns mockk()
        }
    }

    @Test
    fun testIncomingCallRetrieverEnabledByDefault() {
        val config = FlashCallVerificationConfig.Builder.instance
            .globalConfig(globalConfig)
            .number(Constants.phone)
            .build()
        assertTrue(config.incomingCallRetrieverEnabled)
        assertNull(config.activityContext)
    }

    @Test
    fun testIncomingCallRetrieverCanBeDisabled() {
        val config = FlashCallVerificationConfig.Builder.instance
            .globalConfig(globalConfig)
            .number(Constants.phone)
            .incomingCallRetrieverEnabled(false)
            .build()
        assertFalse(config.incomingCallRetrieverEnabled)
    }

    @Test
    fun testActivityIsAssigned() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val config = FlashCallVerificationConfig.Builder.instance
            .globalConfig(globalConfig)
            .number(Constants.phone)
            .activity(activity)
            .build()
        assertSame(activity, config.activityContext)
    }
}
