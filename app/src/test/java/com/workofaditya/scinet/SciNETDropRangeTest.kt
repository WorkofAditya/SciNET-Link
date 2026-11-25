package com.workofaditya.scinet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SciNETDropRangeTest {
    @Test
    fun fullDownloadUsesTheEntireFile() {
        val range = SciNETDropManager.parseRange(null, 100)!!

        assertEquals(0L, range.start)
        assertEquals(99L, range.end)
        assertEquals(100L, range.length)
        assertFalse(range.partial)
    }

    @Test
    fun parsesClosedAndOpenEndedRanges() {
        val closed = SciNETDropManager.parseRange("bytes=10-19", 100)!!
        assertEquals(10L, closed.start)
        assertEquals(19L, closed.end)
        assertEquals(10L, closed.length)
        assertTrue(closed.partial)

        val openEnded = SciNETDropManager.parseRange("bytes=50-", 100)!!
        assertEquals(50L, openEnded.start)
        assertEquals(99L, openEnded.end)
        assertEquals(50L, openEnded.length)
    }

    @Test
    fun parsesSuffixRanges() {
        val range = SciNETDropManager.parseRange("bytes=-10", 100)!!

        assertEquals(90L, range.start)
        assertEquals(99L, range.end)
        assertEquals(10L, range.length)
    }

    @Test
    fun rejectsInvalidAndMultipleRanges() {
        assertNull(SciNETDropManager.parseRange("bytes=100-", 100))
        assertNull(SciNETDropManager.parseRange("bytes=20-10", 100))
        assertNull(SciNETDropManager.parseRange("bytes=0-10,20-30", 100))
        assertNull(SciNETDropManager.parseRange("bytes=-0", 100))
    }

    @Test
    fun supportsEmptyFilesWithoutARangeHeader() {
        val range = SciNETDropManager.parseRange(null, 0)!!

        assertEquals(0L, range.length)
        assertFalse(range.partial)
        assertNull(SciNETDropManager.parseRange("bytes=0-", 0))
    }
}
