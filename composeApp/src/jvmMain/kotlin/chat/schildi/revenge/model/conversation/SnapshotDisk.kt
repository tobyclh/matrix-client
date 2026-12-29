package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.paths.SessionPaths
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal expect fun snapshotKey(directory: File): SecretKey

// Called on IO only. A corrupt record, missing key or full disk is just a cache miss.
internal class SnapshotDisk(
    private val paths: SessionPaths,
    private val owner: String,
    private val budget: Long = 100L * 1024 * 1024,
    private val key: () -> SecretKey = { snapshotKey(paths.fileDirectory) },
) {
    private val directory = paths.snapshotDirectory
    private val secret by lazy(key)
    private val maxRecord = 512 * 1024
    private fun name(room: String) = MessageDigest.getInstance("SHA-256")
        .digest(room.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun aad(name: String) = "v1/$owner/$name".toByteArray()

    fun read(room: String) = readFile(File(directory, name(room)))
    fun latest() = directory.listFiles().orEmpty().filter { it.name.length == 64 }
        .sortedByDescending { it.lastModified() }.take(8)

    fun readFile(file: File): ByteArray? {
        if (file.length() !in 29L..maxRecord.toLong()) return null
        val bytes = file.readBytes()
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, bytes, 0, 12))
            updateAAD(aad(file.name))
            doFinal(bytes, 12, bytes.size - 12)
        }
    }

    fun remove(room: String) { File(directory, name(room)).delete() }

    fun write(room: String, bytes: ByteArray) {
        val target = File(directory, name(room))
        if (bytes.size + 28 > minOf(budget, maxRecord.toLong())) {
            target.delete()
            return
        }
        val encrypted = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, secret)
            check(iv.size == 12)
            updateAAD(aad(target.name))
            iv + doFinal(bytes)
        }
        if (!directory.isDirectory) check(directory.mkdir())
        val tmp = File.createTempFile("snapshot-", ".tmp", directory)
        try {
            tmp.writeBytes(encrypted)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
        var used = target.length()
        for (file in directory.listFiles().orEmpty().filter { it != target }.sortedByDescending { it.lastModified() }) {
            used += file.length()
            if (used > budget || file.name.endsWith(".tmp")) file.delete()
        }
    }
}
