package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.*
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.json.Json
import kotlin.test.*

class ConversationSnapshotsTest {
    private val user = UserId("@me:example.org")
    private val html = "<b>Hi</b>"
    private fun item(n: Int, formatted: String = html, remote: Boolean = true): MatrixTimelineItem.Event {
        val content = MessageContent(
            "Hi", null, false, null, TextMessageType("Hi", FormattedBody(MessageFormat.HTML, formatted)),
        )
        return MatrixTimelineItem.Event(UniqueId("item$n"), EventTimelineItem(
            eventId = EventId("\$event$n"), transactionId = null, isEditable = false, canBeRepliedTo = true,
            isOwn = false, isRemote = remote, localSendState = null, editSendState = null, redactionSendState = null,
            redactionReason = null, reactions = persistentListOf(
                EventReaction("mxc://example.org/a", "party", persistentListOf(ReactionSender(user, 1L))),
            ),
            receipts = persistentListOf(), sender = UserId("@sender:example.org"),
            senderProfile = ProfileDetails.Ready("Sender", false, "mxc://example.org/b", null),
            timestamp = n.toLong(), content = content, origin = null,
            timelineItemDebugInfoProvider = { error("No SDK debug handles in snapshots") },
            messageShieldProvider = { null }, sendHandleProvider = { error("No send handles") },
            forwarder = null, forwarderProfile = null,
        ))
    }

    @Test fun snapshotsAreBoundedAndDoNotExposeHiddenOrUnsentText() {
        val items = (1..18).map { item(it) } + listOf(
            item(19, "<SPAN DATA-MX-SPOILER>secret</SPAN>"), item(20, "<details>secret</details>"),
            item(21, remote = false), item(22, "x".repeat(17000)),
        )
        val rows = snapshotRows(items, user)
        assertEquals(12, rows.size)
        assertEquals(18L, rows.first().time)
        assertEquals("mxc://example.org/b", rows.first().avatar)
        assertEquals(SnapshotReaction("mxc://example.org/a", "party", 1, true), rows.first().reactions.single())
    }

    @Test fun snapshotSurvivesSerializationAndSeedsTheLiveParser() {
        val source = Snapshot("!room:example.org", "version", 100L, snapshotRows(listOf(item(1)), user))
        val snapshot = Json.decodeFromString<Snapshot>(Json.encodeToString(source))
        assertEquals(source, snapshot)
        assertTrue(snapshot.valid("version", 101))
        assertFalse(snapshot.valid("changed", 101))
        assertFalse(snapshot.valid("version", 99))
        assertFalse(snapshot.valid("version", 100L + 86_400_000L))
        val prepared = snapshot.prepare()
        val changed = snapshot.copy(rows = snapshot.rows.map { it.copy(reactions = emptyList()) })
        assertSame(prepared.single().text, changed.prepare(prepared).single().text)
        val parser = ParsedBodies()
        parser.seed(prepared)
        parser.beginBatch()
        assertSame(prepared.single().text, parser.parse(html, true, true))
        assertNotSame(prepared.single().text, parser.parse("edited", true, true))
    }
}
