package com.sangeeta.careersync.app

import com.sangeeta.careersync.app.data.resume.exportFilename
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeExportFilenameTest {
    @Test
    fun filenameIsSafeAndIdentifiesSelectedVersion() {
        assertEquals("Product Engineer-v2.pdf", exportFilename("Product Engineer.PDF", 2))
        assertEquals("role-v3.pdf", exportFilename("../role\\", 3))
        assertEquals("Resume-v1.pdf", exportFilename("...", 1))
        assertEquals(60, exportFilename("a".repeat(100), 5).substringBefore("-v5").length)
    }
}
