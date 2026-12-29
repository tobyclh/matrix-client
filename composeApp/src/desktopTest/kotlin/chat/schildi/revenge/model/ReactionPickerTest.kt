package chat.schildi.revenge.model

import chat.schildi.matrixsdk.*
import io.element.android.libraries.matrix.api.core.RoomId
import kotlin.test.*

class ReactionPickerTest {
    private val uri = "mxc://example.org/coffee"
    private fun pack(usage: String = "emoticon") = ImagePackWithSource(
        ImagePack(mapOf("brew" to ImagePackImageWithRawInfo(uri, "Espresso")), PackInfo("Office", usage = listOf(usage))),
        ImagePackSource(RoomId("!team:example.org"), "office"),
    )

    @Test
    fun preservesMixedRecencyAndResolvesOnlyAvailablePacks() {
        val history = listOf("😂", uri, "mxc://example.org/gone", "👏", uri).map { RecentReaction(it) }
        val result = quickReactions(history, listOf("👏", "👍"), listOf(pack()))
        assertEquals(listOf("😂", uri, "👏", "👍", "👎"), result.map { it.reactionKey })
        assertEquals(":brew:", result[1].value)
        assertEquals(uri, result[1].previewImage?.uri)
        for (available in listOf(emptyList(), listOf(pack("sticker")))) {
            assertTrue(quickReactions(history, emptyList(), available).none { it.reactionKey == uri })
        }
    }

    @Test
    fun searchesNamesAliasesAndCustomDescriptions() {
        val catalog = emojiSections(listOf(pack()))
        fun search(text: String, category: String? = null) =
            filterEmojis(catalog, emptyList(), text, category).flatMap { it.items }.map { it.reactionKey }
        assertTrue(search("").size > 1000)
        assertContains(search(":+1:"), "👍")
        assertEquals("☕", search(":coffee:").first())
        assertEquals(setOf("☕", uri), search("ESPRESSO").toSet())
        assertContains(search("party"), "🎉")
        assertEquals("✅", search("white check-mark").first())
        assertEquals("👎", search(":-1:").first())
        assertContains(search("grinning", "Smileys"), "😀")
        assertEquals(listOf(uri), search("BREW", "Office"))
        assertEquals(listOf(uri), search("espresso", "Office"))
        assertFalse(search("brew", "Food").contains(uri))
    }

    @Test
    fun resolvesNestedWorkspacesWithoutCyclesOrOtherAccounts() {
        val room = ScopedRoomKey(io.element.android.libraries.matrix.api.core.SessionId("@a:test"), RoomId("!r:test"))
        val team = RoomId("!team:test")
        val org = RoomId("!org:test")
        val other = io.element.android.libraries.matrix.api.core.SessionId("@b:test")
        val parents = mapOf(
            room to setOf(team),
            room.copy(roomId = team) to setOf(org),
            room.copy(roomId = org) to setOf(team),
            room.copy(sessionId = other) to setOf(RoomId("!private:test")),
        )
        assertEquals(listOf(room.roomId, team, org), packRoomIds(room, parents))
    }

    @Test
    fun bridgeHistoryIsScopedAndOldHistoryStillLoads() {
        val item = RecentReaction(uri, "!team:test", "brew")
        val history = decodeReactions(encodeReactions(listOf(item)))
        assertEquals(item, history.single())
        assertEquals(":brew:", quickReactions(history, emptyList(), emptyList(), "!team:test").first().value)
        assertTrue(quickReactions(history, emptyList(), emptyList(), "!other:test").none { it.reactionKey == uri })
        assertEquals(listOf("👏", "😂"), decodeReactions("👏 😂").map { it.key })
    }

    @Test
    fun roundTripsThroughPreferencesFile() = kotlinx.coroutines.runBlocking {
        val file = kotlin.io.path.createTempFile().toFile()
        val connection = chat.schildi.revenge.config.RevengeDatastoreStorage(file.path, this).createConnection()
        val key = androidx.datastore.preferences.core.stringPreferencesKey("recentReactionEmojis_test")
        val history = listOf(RecentReaction(uri, "!team:test", "coffee"), RecentReaction("👏"))
        try {
            connection.writeScope {
                writeData(androidx.datastore.preferences.core.mutablePreferencesOf(key to encodeReactions(history)))
            }
            assertEquals(history, connection.readScope { decodeReactions(readData()[key]) })
        } finally {
            connection.close()
            file.delete()
        }
    }

    @Test
    fun ignoresInvalidKeys() {
        for (value in listOf("", "mxc://", "mxc://server/", "mxc://s/a b", "https://example.org/file")) {
            assertFalse(value.isCustomReaction())
        }
    }
}
