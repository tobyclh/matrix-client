package chat.schildi.revenge.model

import chat.schildi.matrixsdk.ImagePackSource
import chat.schildi.matrixsdk.ImagePackStateEventContent
import chat.schildi.matrixsdk.ImagePackWithSource
import chat.schildi.revenge.UiState
import co.touchlab.kermit.Logger
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import chat.schildi.revenge.model.spaces.RevengeSpaceListDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class ImagePackProvider(
    private val sessionId: SessionId,
    private val roomId: RoomId?,
    private val scope: CoroutineScope,
) {
    private val log = Logger.withTag("ImagePackProvider/$sessionId/$roomId")
    val client = UiState.selectClient(sessionId, scope)
    private val json = Json { ignoreUnknownKeys = true }

    // A room with ambiguous parents keeps unlisted bridge reactions local.
    val reactionScope = RevengeSpaceListDataSource.parentsByChild.map { parents ->
        roomId?.let { parents[ScopedRoomKey(sessionId, it)]?.singleOrNull() ?: it }?.value
    }.distinctUntilChanged()

    private val roomIds = if (roomId == null) flowOf(emptyList()) else {
        RevengeSpaceListDataSource.parentsByChild.map { parents ->
            packRoomIds(ScopedRoomKey(sessionId, roomId), parents)
        }.distinctUntilChanged()
    }

    val imagePacks = combine(
        client,
        roomIds
    ) { a, b -> a to b }.flatMapLatest { (client, roomIds) ->
        client?.getImagePackFlow(roomIds) ?: flowOf(null)
    }.map { rawPacks ->
        rawPacks?.mapNotNull { rawPack ->
            try {
                val state = json.decodeFromString<ImagePackStateEventContent>(rawPack.raw)
                state.content?.let { pack ->
                    ImagePackWithSource(
                        pack = pack,
                        source = ImagePackSource(RoomId(rawPack.roomId), state.stateKey)
                    )
                }
            } catch (e: Exception) {
                log.e("Failed to deserialize image pack", e)
                null
            }
        }
    }.flowOn(Dispatchers.Default)
}

internal fun packRoomIds(room: ScopedRoomKey, parents: Map<ScopedRoomKey, Set<RoomId>>): List<RoomId> {
    val seen = linkedSetOf(room.roomId)
    val pending = ArrayDeque<RoomId>()
    pending.add(room.roomId)
    while (pending.isNotEmpty()) {
        val key = ScopedRoomKey(room.sessionId, pending.removeFirst())
        for (parent in parents[key].orEmpty()) {
            if (seen.add(parent)) pending.add(parent)
        }
    }
    return seen.toList()
}
