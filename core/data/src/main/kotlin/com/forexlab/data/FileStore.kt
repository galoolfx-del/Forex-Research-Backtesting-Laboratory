package com.forexlab.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

/** Atomic writes confined to one root directory. Call from an IO dispatcher. */
class FileStore(root: File) {
    private val root = root.canonicalFile

    fun resolve(path: String): File = File(root, path).canonicalFile.also {
        require(it.path.startsWith(root.path + File.separator)) { "Path escapes storage root" }
    }

    fun read(path: String): ByteArray = resolve(path).readBytes()
    fun delete(path: String): Boolean = resolve(path).delete()

    /** Removes temp files left by a killed process. The age limit protects writes in progress. */
    fun cleanTemp(olderThanMs: Long = 3_600_000) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        root.walk().filter { it.isFile && it.name.startsWith("write") && it.extension == "tmp" &&
            it.lastModified() < cutoff }.forEach { it.delete() }
    }

    fun write(path: String, bytes: ByteArray) {
        val target = resolve(path)
        val dir = requireNotNull(target.parentFile).apply { mkdirs() }
        val temp = File.createTempFile("write", ".tmp", dir)
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            Files.move(temp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}
