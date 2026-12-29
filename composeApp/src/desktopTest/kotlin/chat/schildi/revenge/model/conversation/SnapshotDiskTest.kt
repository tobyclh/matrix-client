package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.paths.SessionPaths
import java.nio.file.Files
import javax.crypto.AEADBadTagException
import kotlin.test.*

class SnapshotDiskTest {
    private val root = Files.createTempDirectory("snapshot-test").toFile()
    private val paths = SessionPaths(root.resolve("data").apply { mkdir() }, root.resolve("cache").apply { mkdir() })

    @AfterTest fun cleanup() { root.deleteRecursively() }

    @Test fun persistsAndAuthenticatesSessionAndRoom() {
        val disk = SnapshotDisk(paths, "account1")
        val text = "a private message"
        disk.write("room1", text.toByteArray())
        val file = disk.latest().single()
        assertFalse(file.name.contains("room1"))
        assertFalse(file.readText().contains(text))
        assertEquals(text, SnapshotDisk(paths, "account1").read("room1")?.decodeToString())
        assertFailsWith<AEADBadTagException> { SnapshotDisk(paths, "account2").read("room1") }
        disk.write("room2", text.toByteArray())
        file.copyTo(disk.latest().first { it != file }, overwrite = true)
        assertFailsWith<AEADBadTagException> { disk.read("room2") }
        file.writeBytes(file.readBytes().also { it[15] = (it[15].toInt() xor 1).toByte() })
        assertFailsWith<AEADBadTagException> { disk.read("room1") }
        paths.clearSnapshots()
        assertNull(disk.read("room1"))
        assertFalse(paths.fileDirectory.resolve("snapshot.key").exists())
    }

    @Test fun boundsEntriesAndHandlesMissingCache() {
        val disk = SnapshotDisk(paths, "account", budget = 100)
        disk.write("one", ByteArray(40))
        disk.write("two", ByteArray(40))
        assertNull(disk.read("one"))
        assertEquals(40, disk.read("two")?.size)
        disk.write("two", ByteArray(101))
        assertNull(disk.read("two"))
        paths.snapshotDirectory.deleteRecursively()
        assertTrue(disk.latest().isEmpty())
    }
}
