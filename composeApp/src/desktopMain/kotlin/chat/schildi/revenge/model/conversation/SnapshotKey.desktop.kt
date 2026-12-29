package chat.schildi.revenge.model.conversation

import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

internal actual fun snapshotKey(directory: File): SecretKey {
    val key = File(directory, "snapshot.key")
    if (!key.exists()) {
        val temp = Files.createTempFile(directory.toPath(), "snapshot", ".key").toFile()
        try {
            temp.writeBytes(ByteArray(32).also { SecureRandom().nextBytes(it) })
            Files.move(temp.toPath(), key.toPath())
        } finally {
            temp.delete()
        }
    }
    return SecretKeySpec(key.readBytes().also { require(it.size == 32) }, "AES")
}
