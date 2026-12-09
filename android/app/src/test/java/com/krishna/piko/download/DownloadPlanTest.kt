package com.krishna.piko.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadPlanTest {
    @Test
    fun parsesContentRange() {
        assertEquals(ByteRange(480, 999), parseContentRange("bytes 480-999/1100"))
        assertEquals(ByteRange(0, 10), parseContentRange("bytes 0-10/*"))
        assertNull(parseContentRange(null))
        assertNull(parseContentRange("bytes */100"))
    }

    @Test
    fun appendsOnlyWhenTheRangeContinuesTheFile() {
        val fileBytes = 1_000L
        assertEquals(WriteMode.FROM_START, chooseWrite(200, 0, null, fileBytes))
        assertEquals(WriteMode.APPEND, chooseWrite(206, 400, ByteRange(400, 999), fileBytes))
        assertEquals(WriteMode.FROM_START, chooseWrite(200, 400, null, fileBytes))
        assertEquals(WriteMode.FROM_START, chooseWrite(206, 400, ByteRange(0, 999), fileBytes))
        assertEquals(WriteMode.RESTART, chooseWrite(206, 400, ByteRange(0, 100), fileBytes))
        assertEquals(WriteMode.RESTART, chooseWrite(206, 400, null, fileBytes))
        assertEquals(WriteMode.RESTART, chooseWrite(206, 400, ByteRange(100, 999), fileBytes))
    }
}
