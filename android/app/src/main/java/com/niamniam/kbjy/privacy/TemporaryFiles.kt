package com.niamniam.kbjy.privacy

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit

internal enum class CacheKind(val directory: String) {
    CAMERA("camera"), REPORTS("shared-reports"), UPDATES("updates")
}

internal data class CacheUsage(
    val kind: CacheKind, val bytes: Long, val availableFiles: Int, val skipped: Int, val errors: Int,
)

internal data class CleanupResult(val bytesFreed: Long, val skipped: Int, val errors: Int)

/** All scans run on a worker thread. Only paths created by this app are candidates. */
internal class TemporaryFiles(
    private val cacheDir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val delete: (File) -> Boolean = File::delete,
) {
    companion object {
        private val day = TimeUnit.DAYS.toMillis(1)
        private val reportDirectory = Regex("share-[0-9]+")
        private val report = Regex("NiamNiam-[0-9]{4}-[0-9]{2}-[0-9]{2}--[0-9]{4}-[0-9]{2}-[0-9]{2}[.]xlsx")
        private val update = Regex("update--?[0-9]+[.]apk")
        private val active = mutableSetOf<File>()

        fun acquire(file: File): Boolean = synchronized(active) { active.add(file) }
        fun release(file: File) { synchronized(active) { active.remove(file) } }

        fun <T> whileWriting(file: File, write: () -> T): T {
            check(acquire(file))
            return try { write() } finally { release(file) }
        }
    }

    fun inspect(): List<CacheUsage> = CacheKind.entries.map { scan(it, clearing = false) }

    fun clear(categories: Set<CacheKind> = CacheKind.entries.toSet()): CleanupResult {
        val results = categories.map { scan(it, clearing = true) }
        return CleanupResult(results.sumOf { it.bytes }, results.sumOf { it.skipped }, results.sumOf { it.errors })
    }

    private fun scan(kind: CacheKind, clearing: Boolean): CacheUsage {
        val cutoff = now() - day
        var bytes = 0L
        var available = 0
        var skipped = 0
        var errors = 0

        fun attempt(action: () -> Unit) {
            try { action() }
            catch (_: NoSuchFileException) { /* Already removed or never created. */ }
            catch (_: IOException) { errors++ }
            catch (_: SecurityException) { errors++ }
        }

        fun visit(file: File) = attempt {
            synchronized(active) {
                val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                if (!attrs.isRegularFile) return@synchronized
                val modified = attrs.lastModifiedTime().toMillis()
                val protected = file in active || modified <= 0L || modified >= cutoff
                if (protected) skipped++ else available++
                if (!clearing) bytes += attrs.size()
                else if (!protected) {
                    if (delete(file)) bytes += attrs.size() else errors++
                }
            }
        }

        fun children(directory: File, action: (File) -> Unit) = attempt {
            val attrs = Files.readAttributes(directory.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            if (attrs.isDirectory) {
                val children = directory.listFiles() ?: throw IOException("Cannot list cache directory")
                children.forEach(action)
            }
        }

        if (!Files.isSymbolicLink(cacheDir.toPath())) {
            children(File(cacheDir, kind.directory)) { file ->
                when (kind) {
                    CacheKind.CAMERA -> if (file.name == "capture.jpg" || file.name == "candidate.jpg") visit(file)
                    CacheKind.UPDATES -> if (update.matches(file.name)) visit(file)
                    CacheKind.REPORTS -> if (reportDirectory.matches(file.name)) {
                        children(file) { if (report.matches(it.name)) visit(it) }
                        if (clearing && Files.isDirectory(file.toPath(), NOFOLLOW_LINKS) && file.list()?.isEmpty() == true) {
                            file.delete() // Never recurse into an unknown file or a link.
                        }
                    }
                }
            }
        }
        return CacheUsage(kind, bytes, available, skipped, errors)
    }
}
