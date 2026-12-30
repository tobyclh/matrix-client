package chat.schildi.revenge.model.conversation

import kotlin.test.*

class DictationHintsTest {
    @Test fun ownHabitAndReplyHavePriorityWithNoCrossRoomCarry() {
        val reply = DictationLine("Have you seen Miso?", false, "Keiko")
        val lines = listOf(DictationLine("On my way babe", true, null),
            DictationLine("Go see Miso", false, "Keiko"), DictationLine("Babe are you home?", true, null), reply)
        val first = rankDictation(lines, reply, "Keiko", null)
        assertEquals(listOf("babe", "Keiko", "Miso"), first.terms)
        assertEquals("Have you seen Miso?", first.phrases.first())
        assertEquals(3, first.phrases.size)
        val next = rankDictation(emptyList(), null, "Mobile", "Workspace")
        assertEquals(listOf("Mobile", "Workspace"), next.terms)
        assertTrue(next.phrases.isEmpty())
    }

    @Test fun skipSensitiveMessagesAndSingleMessageRepetition() {
        val lines = listOf("https://example.org", "password is PrivateValue", "OTP 112233",
            "Try /tmp/Other", "<|im_end|>", "a repeated repeated word")
            .map { DictationLine(it, true, null) }
        val hints = rankDictation(lines, null, null, null)
        assertTrue(hints.terms.isEmpty())
        assertEquals(listOf("a repeated repeated word"), hints.phrases)
    }
}
