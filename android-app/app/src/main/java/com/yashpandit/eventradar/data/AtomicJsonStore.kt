package com.yashpandit.eventradar.data

import androidx.core.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Safe atomic file writes using AndroidX AtomicFile with per-file locks so concurrent writers never collide. */
object AtomicJsonStore {
    private val locks = ConcurrentHashMap<String, Any>()

    private fun lockFor(file: File): Any = locks.computeIfAbsent(file.absolutePath) { Any() }

    fun readText(file: File): String? = synchronized(lockFor(file)) {
        runCatching {
            val af = AtomicFile(file)
            if (!file.exists()) return@synchronized null
            af.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
    }

    fun writeText(file: File, content: String): Boolean = synchronized(lockFor(file)) {
        val af = AtomicFile(file)
        var fos: FileOutputStream? = null
        try {
            file.parentFile?.mkdirs()
            fos = af.startWrite()
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            af.finishWrite(fos)
            true
        } catch (_: Exception) {
            if (fos != null) af.failWrite(fos)
            false
        }
    }

    fun delete(file: File) {
        synchronized(lockFor(file)) {
            runCatching { AtomicFile(file).delete() }
        }
    }
}
