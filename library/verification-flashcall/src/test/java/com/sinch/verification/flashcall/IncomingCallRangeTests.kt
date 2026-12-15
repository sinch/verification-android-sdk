package com.sinch.verification.flashcall

import com.sinch.verification.flashcall.initialization.FlashCallInitializationDetails
import com.sinch.verification.flashcall.verification.interceptor.retriever.IncomingCallRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlinx.serialization.json.Json
import org.junit.Test

class IncomingCallRangeTests {

    @Test
    fun testValidRangeIsCreatedAndPlusIsRemoved() {
        assertEquals(
            IncomingCallRange("46", "70123", "0000", "9999"),
            IncomingCallRange.createOrNull("+46", "70123", "0000", "9999")
        )
    }

    @Test
    fun testPrefixIsOptional() {
        assertEquals(
            IncomingCallRange("1", "", "000000", "888888"),
            IncomingCallRange.createOrNull("1", null, "000000", "888888")
        )
    }

    @Test
    fun testSingleNumberRangeIsValid() {
        assertEquals(
            IncomingCallRange("48", "500", "123456", "123456"),
            IncomingCallRange.createOrNull("48", "500", "123456", "123456")
        )
    }

    @Test
    fun testMissingFieldsGiveNoRange() {
        assertNull(IncomingCallRange.createOrNull(null, "70123", "0000", "9999"))
        assertNull(IncomingCallRange.createOrNull("46", "70123", null, "9999"))
        assertNull(IncomingCallRange.createOrNull("46", "70123", "0000", null))
    }

    @Test
    fun testInvalidFieldsGiveNoRange() {
        assertNull(IncomingCallRange.createOrNull("4a", "70123", "0000", "9999"))
        assertNull(IncomingCallRange.createOrNull("4646", "70123", "0000", "9999"))
        assertNull(IncomingCallRange.createOrNull("46", "70-123", "0000", "9999"))
        assertNull(IncomingCallRange.createOrNull("46", "70123", "000", "9999"))
        assertNull(IncomingCallRange.createOrNull("46", "70123", "9999", "0000"))
        assertNull(IncomingCallRange.createOrNull("46", "70123", "", ""))
    }

    @Test
    fun testInitializationDetailsExposeRange() {
        val details = FlashCallInitializationDetails(
            cliFilter = CliTemplates.template1,
            interceptionTimeoutApi = 10,
            reportTimeoutApi = 10,
            denyCallAfter = 0,
            countryCode = "+46",
            prefix = "70123",
            startRange = "0000",
            endRange = "9999"
        )
        assertEquals(IncomingCallRange("46", "70123", "0000", "9999"), details.incomingCallRange)
    }

    @Test
    fun testBackendResponseFieldsAreDeserialized() {
        val json = """{"cliFilter":"(.*)6097(.*)","countryCode":"1","cliPrefix":"6097",
            "cliStartRange":"000000","cliEndRange":"999999","interceptionTimeout":45,
            "reportTimeout":45,"denyCallAfter":0,"callId":"abc"}"""
        val details = Json { ignoreUnknownKeys = true }
            .decodeFromString(FlashCallInitializationDetails.serializer(), json)
        assertEquals(IncomingCallRange("1", "6097", "000000", "999999"), details.incomingCallRange)
    }
}
