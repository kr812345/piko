package com.krishna.piko.loop

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolArgumentsTest {
    @Test
    fun parsesUnquotedPhoneWithSpaces() {
        val args = ToolArguments.parse("""{"who": +91 98765 43210}""")
        assertEquals("+919876543210", args.getString("who"))
    }

    @Test
    fun normalizesQuotedPhone() {
        val args = ToolArguments.parse("""{"who": "+91 98765 43210"}""")
        assertEquals("+919876543210", args.getString("who"))
    }
}