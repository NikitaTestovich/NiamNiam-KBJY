package com.niamniam.kbjy.privacy

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TemporaryFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = 1_800_000_000_000L
    private val day = TimeUnit.DAYS.toMillis(1)
    private val report = "shared-reports/share-52/NiamNiam-2026-01-01--2026-01-31.xlsx"
    private val photo = "camera/capture.jpg"
    private val apk = "updates/update-528.apk"
    private fun files() = TemporaryFiles(folder.root, now = { now })
    private fun fixture(path: String, age: Long = day + 100) = File(folder.root, path).apply {
        parentFile!!.mkdirs()
        writeText("12345")
        assertTrue(setLastModified(now - age))
    }

    @Test fun abandonedSecondPhotoIsCleanedOnlyAfterRelease() {
        val candidate = fixture("camera/candidate.jpg")
        TemporaryFiles.whileWriting(candidate) {
            assertEquals(0L, files().clear().bytesFreed)
            assertTrue(candidate.exists())
        }
        assertEquals(5L, files().clear().bytesFreed)
        assertFalse(candidate.exists())
    }

    @Test fun cleanupSkipsActiveAndUnrelatedFiles() {
        val active = listOf(photo, apk, report).map { fixture(it) }
        val unused = fixture("updates/update-99.apk")
        val kept = listOf("camera/my.jpg", "updates/other.apk", "shared-reports/share-52/other.xlsx",
            "diary.db", "profile.xml", "tessdata/rus.traineddata", "NiamNiam-2026-01-01--2026-01-31.xlsx")
            .map { fixture(it) }
        active.forEach(TemporaryFiles::acquire)
        try {
            val result = files().clear()
            assertEquals(5L, result.bytesFreed)
            assertEquals(3, result.skipped)
            assertEquals(0, result.errors)
            assertFalse(unused.exists())
            assertTrue(active.all { it.exists() })
            assertEquals(0L, files().clear().bytesFreed)
        } finally { active.forEach(TemporaryFiles::release) }
        assertEquals(15L, files().clear().bytesFreed)
        assertTrue(kept.all { it.readText() == "12345" })
        assertTrue(files().inspect().all { it.bytes == 0L })
    }

    @Test fun sharingWindowAndCategorySelectionSurviveRestart() {
        val fresh = fixture(report, day - 500)
        val installer = fixture(apk, 0)
        val camera = fixture(photo)
        val result = files().clear(setOf(CacheKind.CAMERA))
        assertEquals(5L, result.bytesFreed)
        assertFalse(camera.exists())
        assertEquals(2, files().clear().skipped)
        assertTrue(fresh.exists() && installer.exists())
        assertEquals(10L, TemporaryFiles(folder.root, now = { now + day + 100 }).clear().bytesFreed)
        assertFalse(fresh.parentFile!!.exists())
    }

    @Test fun partialFailureIsReportedAndCancellationPropagates() {
        fixture(apk)
        fixture(photo)
        val files = TemporaryFiles(folder.root, now = { now }, delete = {
            if (it.name.endsWith(".apk")) throw IOException("busy")
            it.delete()
        })
        val result = files.clear()
        assertEquals(1, result.errors)
        assertEquals(5L, result.bytesFreed)
        assertEquals(5L, files.inspect().sumOf { it.bytes })
        assertThrows(CancellationException::class.java) {
            TemporaryFiles(folder.root, now = { now }, delete = { throw CancellationException() }).clear()
        }
    }

    @Test fun recentOrUndatedFilesAreNotReclaimed() {
        fixture(photo, 1)
        fixture(apk, -1000)
        assertEquals(0L, files().clear().bytesFreed)
        assertEquals(2, files().clear().skipped)
        assertEquals(0L, files().clear(emptySet()).bytesFreed)
    }
}
