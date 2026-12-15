package com.sinch.verification.all

import android.os.Build
import com.sinch.verification.core.VerificationInitData
import com.sinch.verification.core.config.general.GlobalConfig
import com.sinch.verification.core.internal.VerificationMethodType
import com.sinch.verification.all.auto.AutoVerificationService
import com.sinch.verification.flashcall.FlashCallVerificationService
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class BasicVerificationMethodBuilderTests {

    private val globalConfig = mockk<GlobalConfig>(relaxed = true) {
        every { retrofit } returns mockk {
            every { create(FlashCallVerificationService::class.java) } returns mockk()
            every { create(AutoVerificationService::class.java) } returns mockk()
        }
    }

    @Test
    fun testIncomingCallRetrieverEnabledByDefault() {
        assertTrue(parameters(VerificationMethodType.FLASHCALL).incomingCallRetrieverEnabled)
    }

    @Test
    fun testFlashcallAndAutoCreatedWithRetrieverDisabled() {
        listOf(VerificationMethodType.FLASHCALL, VerificationMethodType.AUTO).forEach { method ->
            val parameters = parameters(method, retrieverEnabled = false)
            assertFalse(parameters.incomingCallRetrieverEnabled)
            assertNotNull(BasicVerificationMethodBuilder.createVerification(parameters))
        }
    }

    private fun parameters(method: VerificationMethodType, retrieverEnabled: Boolean = true) =
        CommonVerificationInitializationParameters(
            globalConfig = globalConfig,
            verificationInitData = VerificationInitData(
                usedMethod = method,
                number = "+48123456789",
                custom = "",
                reference = "",
                honourEarlyReject = true,
                acceptedLanguages = emptyList()
            ),
            incomingCallRetrieverEnabled = retrieverEnabled
        )
}
