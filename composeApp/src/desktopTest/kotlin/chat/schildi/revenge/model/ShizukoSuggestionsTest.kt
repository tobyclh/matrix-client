package chat.schildi.revenge.model

import kotlin.test.*

class ShizukoSuggestionsTest {
    @Test fun onlyInDirectBotChat() {
        val owner = "@owner:example.org"
        val chat = setOf(owner, "@shizuko:example.org")
        assertTrue(isShizukoChat(owner, chat))
        assertFalse(isShizukoChat(owner, chat + "@other:example.org"))
        assertFalse(isShizukoChat(owner, setOf(owner, "@shizuko:elsewhere.org")))
    }

    @Test fun commandsOnlyAtStart() {
        val panels = shizukoCommands("/pa", 0).single()
        assertEquals("/panels", panels.value)
        assertEquals("!panels", panels.insertion)
        assertTrue(shizukoCommands("/", 3).isEmpty())
        assertTrue(shizukoCommands("/pr", 0).single().shouldAppendSpace)
        assertNull(panels.buildDraftEntity)
    }

    @Test fun filtersProjectAndThread() {
        val rows = parseShizukoIndex("""{"threads":[{"project":"Atlas","thread":"overview"},{"project":"studio","thread":"port rigs"}]}""")
        val item = shizukoThreads("@at", rows).single()
        assertEquals("@overview", item.insertAfter("check "))
        assertEquals("@overview --", item.insertAfter("!prompt "))
        assertEquals("studio", shizukoThreads("@PORT", rows).single().detail)
        assertEquals(2, shizukoThreads("@", rows).size)
        assertTrue(parseShizukoIndex("invalid").isEmpty())
        assertTrue(parseShizukoIndex("""{"threads":[{"project":"Atlas","thread":"one\ntwo"}]}""").isEmpty())
    }

    @Test fun duplicateThreadsRequireSpecificTargets() {
        val rows = listOf(ShizukoThread("One","build"), ShizukoThread("Two","build"))
        assertEquals(listOf("@One/build", "@Two/build"), shizukoThreads("@b", rows).map { it.insertion })
        assertTrue(shizukoThreads("@b", rows + rows).isEmpty())
    }
}
