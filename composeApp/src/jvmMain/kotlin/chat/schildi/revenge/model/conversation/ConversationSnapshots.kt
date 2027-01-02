package chat.schildi.revenge.model.conversation

import chat.schildi.matrixsdk.ScTimelineFilterSettings
import chat.schildi.revenge.model.RevengeRoomListDataSource
import com.beeper.android.messageformat.MatrixBodyParseResult
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.paths.SessionPaths
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable
internal data class SnapshotReaction(val key: String, val code: String?, val count: Int, val own: Boolean)

@Serializable
internal data class SnapshotRow(
    val id: String, val sender: String, val name: String?, val ambiguous: Boolean, val avatar: String?,
    val profileId: String?, val profileName: String?, val profileAvatar: String?,
    val own: Boolean, val time: Long, val edited: Boolean, val body: String, val html: Boolean,
    val mention: Boolean, val notice: Boolean, val emote: Boolean, val reactions: List<SnapshotReaction>,
)

@Serializable
internal data class Snapshot(
    val room: String, val version: String, val saved: Long, val rows: List<SnapshotRow>,
) {
    fun valid(expected: String, now: Long) = version == expected && now - saved in 0 until 24 * 60 * 60 * 1000L
    fun prepare(previous: List<PreparedRow> = emptyList()): List<PreparedRow> {
        val cache = ParsedBodies()
        cache.seed(previous)
        cache.beginBatch()
        return rows.map { PreparedRow(it, cache.parse(it.body, it.html, it.mention)) }
    }
}

internal data class PreparedRow(val row: SnapshotRow, val text: MatrixBodyParseResult)

// Use stable fields across processes. SDK object hash codes may include enum identity.
internal fun snapshotVersion(
    key: ConversationKey,
    settings: ScTimelineFilterSettings,
    newest: SnapshotRow? = null,
): String? {
    if (key.thread != null) return null
    val summary = RevengeRoomListDataSource.cachedRoom(key.session, key.room)?.summary ?: return null
    if (summary.info.currentUserMembership != CurrentUserMembership.JOINED) return null
    val latest = summary.latestEvent as? LatestEventValue.Remote ?: return null
    val message = latest.content as? MessageContent ?: return null
    val type = message.type as? TextLikeMessageType ?: return null
    // The room list and timeline update independently. Never label old rows with a newer version.
    if (newest != null && (newest.time != latest.timestamp || newest.sender != latest.senderId.value ||
            newest.body != (type.formatted?.takeIf { it.format == MessageFormat.HTML }?.body ?: type.body))) return null
    val fingerprint = listOf(latest.timestamp, latest.senderId.value, type.body, type.formatted?.body,
        message.isEdited, settings.showHiddenEvents, settings.showRedactions, settings.preferHideThreadedEvents,
        settings.showMembershipEventsInPublicRooms).joinToString("") { "${it.toString().length}:$it" }
    return java.util.Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray()))
}

internal fun snapshotRows(items: List<MatrixTimelineItem>, session: SessionId): List<SnapshotRow> = buildList {
    var remaining = 96 * 1024
    for (item in items.asReversed().take(50)) {
        val e = (item as? MatrixTimelineItem.Event)?.event ?: continue
        val message = e.content as? MessageContent ?: continue
        val type = message.type as? TextLikeMessageType ?: continue
        if (!e.isRemote || e.forwarder != null || e.redactionSendState != null || e.editSendState != null) continue
        val id = e.eventId?.value ?: continue
        val html = type.formatted?.takeIf { it.format == MessageFormat.HTML }?.body
        if (html != null && (html.contains("data-mx-spoiler", true) || html.contains("<details", true))) continue
        if (html == null && "||" in type.body) continue // Never cache a possible Markdown spoiler in the startup snapshot.
        val body = html ?: type.body
        if (body.isBlank() || body.length > 16 * 1024 || id.length > 255) continue
        remaining -= body.length
        if (remaining < 0) break
        if (!runCatching { e.messageShieldProvider(false) == null }.getOrDefault(false)) continue
        val profile = e.senderProfile as? ProfileDetails.Ready
        val override = message.perMessageProfile
        val reactions = e.reactions.take(12).filter { it.key.length <= 512 }.map {
            SnapshotReaction(it.key, it.shortcode?.take(128), it.senders.size, it.senders.any { s -> s.senderId == session })
        }
        add(SnapshotRow(id, e.sender.value, profile?.displayName?.take(256), profile?.displayNameAmbiguous == true,
            profile?.avatarUrl?.take(512), override?.id?.take(256), override?.displayName?.take(256),
            override?.avatarUrl?.take(512), e.isOwn, e.timestamp, message.isEdited, body, html != null,
            message.isRoomMention ?: true, type is NoticeMessageType, type is EmoteMessageType, reactions))
        if (size == 12) break
    }
}

internal object ConversationSnapshots {
    private val accounts = mutableMapOf<SessionId, Account>()

    @Synchronized fun retain(clients: Map<SessionId, MatrixClient>) {
        accounts.entries.removeAll { (id, value) -> clients[id] !== value.client }
        clients.forEach { (id, client) -> accounts.getOrPut(id) { Account(client) } }
    }

    @Synchronized fun forClient(client: MatrixClient) = accounts[client.sessionId]?.takeIf { it.client === client }

    class Account(val client: MatrixClient) {
        private val disk = SnapshotDisk(client.sessionPaths, client.sessionId.value)
        private val scope = client.sessionCoroutineScope
        private val entries = LinkedHashMap<String, Pair<Snapshot, List<PreparedRow>>>(16, 0.75f, true)
        val changes = MutableStateFlow(0L)

        init {
            scope.launch(Dispatchers.IO) {
                val files = runCatching { disk.latest() }.getOrNull() ?: return@launch
                for (file in files.asReversed()) {
                    ensureActive()
                    restore(null) { disk.readFile(file) }
                }
            }
        }

        private fun restore(room: String?, read: () -> ByteArray?) {
            runCatching {
                val bytes = synchronized(SessionPaths.snapshotLock) {
                    if (!scope.isActive) return
                    read()
                } ?: return
                val snapshot = Json.decodeFromString<Snapshot>(bytes.decodeToString())
                if (room != null && room != snapshot.room) return
                if (!snapshot.valid(snapshot.version, System.currentTimeMillis())) return
                remember(snapshot)
            }
        }

        fun request(room: RoomId) {
            if (synchronized(entries) { entries.containsKey(room.value) }) return
            scope.launch(Dispatchers.IO) { restore(room.value) { disk.read(room.value) } }
        }

        private fun remember(snapshot: Snapshot) {
            val previous = synchronized(entries) { entries[snapshot.room] }
            if (previous != null && previous.first.saved >= snapshot.saved) return
            val prepared = snapshot.prepare(previous?.second.orEmpty())
            synchronized(entries) {
                val old = entries[snapshot.room]?.first
                if (old != null && old.saved >= snapshot.saved) return
                entries[snapshot.room] = snapshot to prepared
                while (entries.size > 16) entries.remove(entries.keys.first())
            }
            changes.update { it + 1 }
        }

        fun get(room: RoomId, version: String): List<PreparedRow>? = synchronized(entries) {
            entries[room.value]?.takeIf { it.first.valid(version, System.currentTimeMillis()) }?.second
        }

        fun save(room: RoomId, version: String?, rows: List<SnapshotRow>) {
            val snapshot = if (version == null || rows.isEmpty()) null else Snapshot(room.value, version, System.currentTimeMillis(), rows)
            if (snapshot == null) {
                synchronized(entries) { entries.remove(room.value) }
                changes.update { it + 1 }
            } else {
                // Typing and receipt updates usually leave the cached rows unchanged.
                val previous = synchronized(entries) { entries[room.value]?.first }
                if (previous != null && previous.version == snapshot.version &&
                    snapshot.saved - previous.saved in 0..300_000 && previous.rows == rows) return
                remember(snapshot)
            }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val data = snapshot?.let { Json.encodeToString(it).toByteArray() }
                    synchronized(SessionPaths.snapshotLock) {
                        if (!scope.isActive || forClient(client) !== this@Account) return@launch
                        if (synchronized(entries) { entries[room.value]?.first !== snapshot }) return@launch
                        if (data == null) disk.remove(room.value) else disk.write(room.value, data)
                    }
                }
            }
        }
    }
}
