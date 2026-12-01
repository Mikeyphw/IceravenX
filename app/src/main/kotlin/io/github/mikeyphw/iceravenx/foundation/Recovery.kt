package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption

/** Per-feature incomplete activation tracking. It is not browser crash attribution. */
data class RecoveryState(val epoch: Long, val failures: Int = 0, val pending: Boolean = false) {
    init { require(epoch >= 0 && failures in 0..2) }
    val quarantined: Boolean get() = failures >= 2
    fun begin(newEpoch: Long): RecoveryState {
        require(newEpoch >= epoch)
        val prior = if (newEpoch > epoch) RecoveryState(newEpoch) else this
        val n = (prior.failures + if (prior.pending) 1 else 0).coerceAtMost(2)
        return RecoveryState(newEpoch, n, n < 2)
    }
    fun installed() = copy(pending = false)
    fun complete() = copy(failures = 0, pending = false)
    fun failed() = copy(failures = (failures + 1).coerceAtMost(2), pending = false)
    fun encode() = "1|$epoch|$failures|${if (pending) 1 else 0}"
    companion object {
        fun decode(raw: String): RecoveryState {
            require(raw.length <= 64)
            val p = raw.split('|'); require(p.size == 4 && p[0] == "1" && p[3] in setOf("0", "1"))
            return RecoveryState(p[1].toLong(), p[2].toInt(), p[3] == "1")
        }
    }
}
interface RecoveryStore { fun read(feature: Feature): RecoveryState?; fun write(feature: Feature, state: RecoveryState) }
class FileRecoveryStore(private val dir: File) : RecoveryStore {
    private fun path(feature: Feature) = dir.toPath().resolve(feature.name + ".state")
    private fun checkDir() {
        if (!dir.exists()) Files.createDirectory(dir.toPath())
        require(Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS) && !Files.isSymbolicLink(dir.toPath()))
    }
    @Synchronized override fun read(feature: Feature): RecoveryState? {
        checkDir(); val p = path(feature)
        if (!Files.exists(p, NOFOLLOW_LINKS)) return null
        require(Files.isRegularFile(p, NOFOLLOW_LINKS) && Files.size(p) <= 64)
        return RecoveryState.decode(Files.readAllBytes(p).toString(Charsets.UTF_8))
    }
    @Synchronized override fun write(feature: Feature, state: RecoveryState) {
        checkDir(); val p = path(feature)
        require(!Files.isSymbolicLink(p))
        val tmp = Files.createTempFile(dir.toPath(), ".recovery-", ".tmp")
        try {
            java.nio.channels.FileChannel.open(tmp, StandardOpenOption.WRITE).use { c ->
                val b = java.nio.ByteBuffer.wrap(state.encode().toByteArray(Charsets.UTF_8)); while (b.hasRemaining()) c.write(b); c.force(true)
            }
            Files.move(tmp, p, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }
}
