package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.JoinedRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class RoomLease(val room: BaseRoom, private val release: () -> Unit = room::close) : AutoCloseable {
    override fun close() = release()
}

// Ownership moves from one screen to the pool and back. Never lend a handle to two screens.
// A timeout, session cancellation and checkout race for the same entry under the lock.
internal class IdleRooms<K, V : AutoCloseable>(private val capacity: Int = 2, private val ttlMs: Long = 15_000) {
    private class Entry<V>(val owner: Any, val version: Any, val room: V, val timer: Job)
    private val rooms = linkedMapOf<K, Entry<V>>()

    fun put(key: K, owner: Any, version: Any, room: V, scope: CoroutineScope) {
        val timer = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { delay(ttlMs) }
        val entry = Entry(owner, version, room, timer)
        val evicted = synchronized(rooms) {
            val prior = rooms.remove(key)
            rooms[key] = entry
            prior ?: if (rooms.size > capacity) rooms.remove(rooms.keys.first()) else null
        }
        timer.invokeOnCompletion {
            if (synchronized(rooms) { rooms.remove(key, entry) }) room.close()
        }
        timer.start()
        evicted?.dispose()
    }

    fun contains(key: K) = synchronized(rooms) { key in rooms }

    fun take(key: K, owner: Any, version: Any): V? {
        val entry = synchronized(rooms) { rooms.remove(key) } ?: return null
        val valid = entry.owner === owner && entry.version == version && entry.timer.isActive
        entry.timer.cancel()
        if (valid) return entry.room
        entry.room.close()
        return null
    }

    fun discardIf(predicate: (K, Any) -> Boolean) {
        val removed = synchronized(rooms) {
            rooms.filter { (key, entry) -> predicate(key, entry.owner) }.also {
                rooms.keys.removeAll(it.keys)
            }
        }
        removed.values.forEach { it.dispose() }
    }

    private fun Entry<V>.dispose() {
        timer.cancel()
        room.close()
    }
}

internal val idleRooms = IdleRooms<ConversationKey, JoinedRoom>(capacity = 8, ttlMs = 60_000)
