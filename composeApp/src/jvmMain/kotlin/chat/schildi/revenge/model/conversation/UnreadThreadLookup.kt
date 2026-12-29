package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// Overlap the local SDK check with navigation. Never infer thread status from room unread counts.
internal class UnreadThreadLookup private constructor(
    private val client: MatrixClient,
    private val result: Deferred<Result<ThreadId?>>,
) {
    private val started = TimeSource.Monotonic.markNow()

    fun forClient(current: MatrixClient?) =
        result.takeIf { client === current && !it.isCancelled && started.elapsedNow() < 1.seconds }

    companion object {
        fun start(client: MatrixClient, room: RoomId) = UnreadThreadLookup(
            client,
            client.sessionCoroutineScope.async(Dispatchers.Default) { client.latestUnreadThread(room) },
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun Deferred<Result<ThreadId?>>.confirmedMainTimeline(): Boolean {
    if (!isCompleted || isCancelled) return false
    val result = getCompleted()
    return result.isSuccess && result.getOrNull() == null
}
