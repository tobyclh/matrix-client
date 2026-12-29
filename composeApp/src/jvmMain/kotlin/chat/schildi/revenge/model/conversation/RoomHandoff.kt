package chat.schildi.revenge.model.conversation

import chat.schildi.matrixsdk.ScTimelineFilterSettings
import chat.schildi.revenge.UiState
import chat.schildi.revenge.preferences.RevengePrefs
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Start the requested room while navigation resolves unread threads and constructs the destination.
// A rendezvous transfers ownership once. Abandoned taps and redirects close the undelivered handle.
internal class RoomHandoff private constructor(
    private val client: MatrixClient,
    private val key: ConversationKey,
    private val filters: ScTimelineFilterSettings,
) {
    private val result = Channel<JoinedRoom?>(onUndeliveredElement = { it?.close() })

    companion object {
        private val pending = AtomicReference<RoomHandoff?>()

        fun start(session: SessionId, room: RoomId) {
            val client = UiState.currentClientFor(session) ?: return
            val key = ConversationKey(session, room, null)
            ConversationSnapshots.forClient(client)?.request(room)
            if (idleRooms.contains(key)) return
            val filters = buildScTimelineFilterSettings { RevengePrefs.getCachedOrDefaultValue(it) }
            val request = RoomHandoff(client, key, filters)
            pending.getAndSet(request)?.result?.cancel()
            client.sessionCoroutineScope.launch(Dispatchers.IO) {
                try {
                    val joined = client.getJoinedRoom(room, filters)
                    withTimeoutOrNull(1500) { request.result.send(joined) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Normal destination lookup handles failure and room preview fallback.
                }
            }.invokeOnCompletion {
                pending.compareAndSet(request, null)
                request.result.close()
            }
        }

        suspend fun claim(client: MatrixClient, key: ConversationKey, filters: ScTimelineFilterSettings): JoinedRoom? {
            val request = pending.get() ?: return null
            if (request.client !== client || request.key != key || request.filters != filters) return null
            if (!pending.compareAndSet(request, null)) return null
            return request.result.receiveCatching().getOrNull()
        }
    }
}
