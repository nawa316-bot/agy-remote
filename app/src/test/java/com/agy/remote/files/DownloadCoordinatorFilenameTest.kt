package com.agy.remote.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCoordinatorFilenameTest {

    @Test
    fun dotOnlyCandidatesUseFallback() {
        assertEquals("download", DownloadCoordinator.sanitizeFilename(null, "https://antigravity.google.com/"))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=.", "https://antigravity.google.com/"))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=..", "https://antigravity.google.com/"))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=...", "https://antigravity.google.com/"))
    }

    @Test
    fun normalFilenameAndExtensionArePreserved() {
        assertEquals("report.pdf", DownloadCoordinator.sanitizeFilename("attachment; filename=report.pdf", null))
        assertEquals("report (1).pdf", DownloadCoordinator.sanitizeFilename("attachment; filename=\"report (1).pdf\"", null))
    }

    @Test
    fun pathTraversalPrefixesAreRemoved() {
        assertEquals("passwd", DownloadCoordinator.sanitizeFilename("attachment; filename=../../etc/passwd", null))
        assertEquals("secret.txt", DownloadCoordinator.sanitizeFilename("attachment; filename=C:\\temp\\secret.txt", null))
    }

    @Test
    fun filenameLengthIsBounded() {
        // CI fix proj-ea77bbf4: literal Char 'a' has no repeat(Int); must use String "a".
        val result = DownloadCoordinator.sanitizeFilename("attachment; filename=${"a".repeat(300)}.txt", null)
        assertTrue(result.length <= DownloadCoordinator.MAX_FILENAME_LENGTH)
        assertTrue(result.endsWith(".txt"))
    }
}
