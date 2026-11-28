package com.example

import com.example.data.firebase.PhoneHashUtil
import com.example.data.model.CallDirection
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.ChatRoom
import com.example.data.model.MessageStatus
import com.example.data.model.MessageType
import com.example.data.model.UserProfile
import com.example.localization.AppLanguage
import com.example.localization.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun normalizePhoneNumber_handlesBangladeshAndInternationalFormats() {
        assertEquals("+8801712345678", PhoneHashUtil.normalizePhoneNumber("01712-345 678"))
        assertEquals("+8801712345678", PhoneHashUtil.normalizePhoneNumber("8801712345678"))
        assertEquals("+8801712345678", PhoneHashUtil.normalizePhoneNumber("+880 1712 345678"))
        assertEquals("+14155551212", PhoneHashUtil.normalizePhoneNumber("001 (415) 555-1212"))
        assertEquals("+447911123456", PhoneHashUtil.normalizePhoneNumber("+44 7911 123456"))
        assertEquals("", PhoneHashUtil.normalizePhoneNumber("   "))
    }

    @Test
    fun sha256Hex_isDeterministicAndPrivacyPreserving() {
        val phone = "+8801712345678"
        val hashA = PhoneHashUtil.sha256Hex(phone)
        val hashB = PhoneHashUtil.sha256Hex(PhoneHashUtil.normalizePhoneNumber("01712 345678"))
        val otherHash = PhoneHashUtil.sha256Hex("+8801712999999")

        assertEquals(64, hashA.length)
        assertTrue(hashA.matches(Regex("^[a-f0-9]{64}$")))
        assertEquals(hashA, hashB)
        assertNotEquals(hashA, otherHash)
        assertFalse(hashA.contains("1712"))
    }

    @Test
    fun userHandleAndDirectChatId_areDeterministicAndOrderIndependent() {
        val handle = PhoneHashUtil.generateUserHandle("uid_alice_001")
        assertTrue(handle.matches(Regex("^MT-\\d{6}$")))
        assertEquals(handle, PhoneHashUtil.generateUserHandle("uid_alice_001"))
        assertEquals(handle.lowercase(), PhoneHashUtil.sanitizeHandleKey("  $handle  "))

        val chatAB = PhoneHashUtil.directChatId("uid_alpha", "uid_beta")
        val chatBA = PhoneHashUtil.directChatId("uid_beta", "uid_alpha")
        assertEquals(chatAB, chatBA)
        assertEquals("dm_uid_alpha_uid_beta", chatAB)
    }

    @Test
    fun domainEnumsAndModels_parseSafelyAndDefaultPhoneUnverified() {
        assertEquals(CallStatus.RINGING, CallStatus.fromRaw("RINGING"))
        assertEquals(CallStatus.CALL_FAILED, CallStatus.fromRaw("UNKNOWN_STATE"))
        assertEquals(CallType.VIDEO, CallType.fromRaw("VIDEO"))
        assertEquals(CallType.AUDIO, CallType.fromRaw(null))
        assertEquals(CallDirection.MISSED, CallDirection.fromRaw("MISSED"))
        assertEquals(MessageType.VOICE, MessageType.fromRaw("VOICE"))
        assertEquals(MessageStatus.READ, MessageStatus.fromRaw("READ"))

        val defaultProfile = UserProfile()
        assertFalse(defaultProfile.phoneVerified)

        val directRoom = ChatRoom(
            id = "dm_a_b",
            chatType = "direct",
            memberUids = listOf("a", "b"),
            memberNames = mapOf("a" to "Alice", "b" to "Bob")
        )
        assertEquals("Bob", directRoom.titleFor("a"))
        assertEquals("b", directRoom.peerUidFor("a"))

        val groupRoom = ChatRoom(
            id = "grp_1",
            chatType = "group",
            groupName = "Family Group",
            memberUids = listOf("a", "b", "c")
        )
        assertEquals("Family Group", groupRoom.titleFor("a"))
        assertNull(groupRoom.peerUidFor("a"))
    }

    @Test
    fun localization_preservesEnglishAppNameAndBrandOwnerAcrossLanguages() {
        val en = stringsFor(AppLanguage.EN)
        val bn = stringsFor(AppLanguage.BN)
        val bengaliRegex = Regex("[\\u0980-\\u09FF]")

        assertEquals("MAMUN TALK", en.appName)
        assertEquals("MAMUN TALK", bn.appName)
        assertFalse(bengaliRegex.containsMatchIn(en.appName))
        assertFalse(bengaliRegex.containsMatchIn(bn.appName))
        assertEquals("MAMUN RANA", en.brandOwner)
        assertEquals("MAMUN RANA", bn.brandOwner)
        assertTrue(bengaliRegex.containsMatchIn(bn.welcomeTitle))
    }
}
